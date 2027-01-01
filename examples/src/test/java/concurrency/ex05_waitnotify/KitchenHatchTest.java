package concurrency.ex05_waitnotify;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import concurrency.common.Together;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class KitchenHatchTest {

  private static final Duration LIMIT = Duration.ofSeconds(10);

  /** A thread running one call on the hatch, with whatever it threw. */
  private static final class Worker {
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final Thread thread;

    interface Call {
      void run() throws Exception;
    }

    Worker(Call call) {
      thread =
          Thread.ofPlatform()
              .daemon()
              .unstarted(() -> {
                try {
                  call.run();
                } catch (Throwable t) {
                  failure.set(t);
                }
              });
      thread.start();
    }

    void awaitWaiting() throws InterruptedException {
      Await.until(() -> thread.getState() == Thread.State.WAITING, LIMIT);
    }

    // True once the thread has ended, or has woken and gone back to waiting.
    boolean endedOrWaitedAgain() {
      var info = ManagementFactory.getThreadMXBean().getThreadInfo(thread.threadId());
      return info == null || info.getWaitedCount() >= 2;
    }

    void finish() throws InterruptedException {
      assertTrue(thread.join(LIMIT), "thread still running");
    }
  }

  @Test
  void fourCooksAndFourWaitersMove80000PlatesWithTheRightTotal() {
    KitchenHatch<Integer> hatch = new KitchenHatch<>(4);
    AtomicLong total = new AtomicLong();
    AtomicInteger taken = new AtomicInteger();

    assertDoesNotThrow(() ->
        Together.run(
            8,
            index -> {
              for (int i = 0; i < 20_000; i++) {
                if (index < 4) {
                  hatch.put(index * 20_000 + i);
                } else {
                  total.addAndGet(hatch.take());
                  taken.incrementAndGet();
                }
              }
            }));

    assertEquals(80_000, taken.get());
    assertEquals(79_999L * 80_000 / 2, total.get());
    assertEquals(0, hatch.size());
  }

  @Test
  void platesComeOutInTheOrderTheyWentIn() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(3);
    hatch.put("soup");
    hatch.put("fish");
    hatch.put("cake");

    assertEquals("soup", hatch.take());
    assertEquals("fish", hatch.take());
    assertEquals("cake", hatch.take());
  }

  // Both cooks are woken by one take. Only one finds room; the other must check again and wait.
  @Test
  void onePlaceFreedWakesBothCooksAndOnlyOnePuts() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(2);
    hatch.put("one");
    hatch.put("two");
    List<Worker> cooks = new ArrayList<>();
    cooks.add(new Worker(() -> hatch.put("three")));
    cooks.add(new Worker(() -> hatch.put("four")));
    try {
      for (Worker cook : cooks) {
        cook.awaitWaiting();
      }

      hatch.take();
      Await.until(() -> cooks.stream().allMatch(Worker::endedOrWaitedAgain), LIMIT);

      assertEquals(2, hatch.size(), "the hatch holds more than its capacity");
      assertEquals(1, cooks.stream().filter(c -> c.thread.isAlive()).count());
      hatch.take();
      for (Worker cook : cooks) {
        cook.finish();
      }
    } finally {
      cooks.forEach(c -> c.thread.interrupt());
    }
  }

  // Both waiters are woken by one put. Only one finds a plate; the other must check again and wait.
  @Test
  void onePlatePutWakesBothWaitersAndOnlyOneTakes() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(2);
    List<Worker> waiters = new ArrayList<>();
    waiters.add(new Worker(hatch::take));
    waiters.add(new Worker(hatch::take));
    try {
      for (Worker waiter : waiters) {
        waiter.awaitWaiting();
      }

      hatch.put("soup");
      Await.until(() -> waiters.stream().allMatch(Worker::endedOrWaitedAgain), LIMIT);

      for (Worker waiter : waiters) {
        assertEquals(null, waiter.failure.get());
      }
      assertEquals(1, waiters.stream().filter(w -> w.thread.isAlive()).count());
      hatch.put("fish");
      for (Worker waiter : waiters) {
        waiter.finish();
      }
    } finally {
      waiters.forEach(w -> w.thread.interrupt());
    }
  }

  // Cooks and a waiter wait on the same lock at once. With notify() instead of notifyAll() in both
  // put() and take(), HotSpot wakes the other cook, who goes back to sleep, and the waiter sleeps
  // for
  // ever. Which thread notify() wakes is not promised, so only the passing side of this test is
  // certain.
  @Test
  void sleepingWaiterIsWokenWhileCookStillWaits() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(1);
    hatch.put("x");
    List<Worker> staff = new ArrayList<>();
    staff.add(new Worker(() -> hatch.put("y")));
    staff.add(new Worker(() -> hatch.put("z")));
    try {
      for (Worker cook : staff) {
        cook.awaitWaiting();
      }
      // Holding the lock across both calls lets this waiter go to sleep before any woken cook runs.
      staff.add(
          new Worker(() -> {
            synchronized (hatch) {
              hatch.take();
              hatch.take();
            }
          }));

      for (Worker worker : staff) {
        worker.finish();
      }
      assertEquals(1, hatch.size());
    } finally {
      staff.forEach(w -> w.thread.interrupt());
    }
  }

  // The mirror image: waiters and a cook wait together, and the cook has to be woken.
  @Test
  void sleepingCookIsWokenWhileWaiterStillWaits() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(1);
    List<Worker> staff = new ArrayList<>();
    staff.add(new Worker(hatch::take));
    staff.add(new Worker(hatch::take));
    try {
      for (Worker waiter : staff) {
        waiter.awaitWaiting();
      }
      // The second put finds the hatch full and waits before any woken waiter can run.
      staff.add(
          new Worker(() -> {
            synchronized (hatch) {
              hatch.put("soup");
              hatch.put("fish");
            }
          }));

      for (Worker worker : staff) {
        worker.finish();
      }
      assertEquals(0, hatch.size());
    } finally {
      staff.forEach(w -> w.thread.interrupt());
    }
  }

  @Test
  void interruptedWaiterLeavesCleanly() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(1);
    AtomicReference<Boolean> flagAfter = new AtomicReference<>();
    Worker waiter =
        new Worker(() -> {
          try {
            hatch.take();
          } finally {
            flagAfter.set(Thread.currentThread().isInterrupted());
          }
        });
    waiter.awaitWaiting();

    waiter.thread.interrupt();
    waiter.finish();

    assertInstanceOf(InterruptedException.class, waiter.failure.get());
    assertEquals(false, flagAfter.get(), "the flag is clear after InterruptedException");
    // The lock was given back and the hatch still works.
    hatch.put("soup");
    assertEquals("soup", hatch.take());
  }

  @Test
  void interruptedCookLeavesWithoutAddingThePlate() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(1);
    hatch.put("soup");
    Worker cook = new Worker(() -> hatch.put("fish"));
    cook.awaitWaiting();

    cook.thread.interrupt();
    cook.finish();

    assertInstanceOf(InterruptedException.class, cook.failure.get());
    assertEquals(1, hatch.size());
    assertEquals("soup", hatch.take());
    assertEquals(0, hatch.size());
  }

  @Test
  void sizeWaitsForTheLock() throws InterruptedException {
    KitchenHatch<String> hatch = new KitchenHatch<>(1);
    Worker reader;
    Thread.State state;
    synchronized (hatch) {
      reader = new Worker(hatch::size);
      Worker started = reader;
      Await.until(
          () -> started.thread.getState() == Thread.State.BLOCKED || !started.thread.isAlive(),
          LIMIT);
      state = reader.thread.getState();
    }
    reader.finish();

    assertEquals(Thread.State.BLOCKED, state);
  }

  // The guide's "wait without the lock" mistake; notify() and notifyAll() need the lock too.
  @Test
  void waitAndNotifyWithoutTheLockThrow() {
    Object hatch = new Object();

    assertThrows(IllegalMonitorStateException.class, hatch::wait);
    assertThrows(IllegalMonitorStateException.class, hatch::notify);
    assertThrows(IllegalMonitorStateException.class, hatch::notifyAll);
  }

  @Test
  void rejectsNoRoomAndNoPlate() {
    assertThrows(IllegalArgumentException.class, () -> new KitchenHatch<String>(0));
    assertThrows(NullPointerException.class, () -> new KitchenHatch<String>(1).put(null));
  }
}
