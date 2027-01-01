package concurrency.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class TogetherTest {

  // Long enough for the threads to reach their task on a stalled machine.
  private static final Duration ARRIVAL_TIMEOUT = Duration.ofSeconds(2);

  @Test
  void runsEveryIndexOnceWithAllThreadsAliveAtTheSameTime() throws Exception {
    int threads = 8;
    // The barrier opens only if all eight tasks are running at once.
    CyclicBarrier allHere = new CyclicBarrier(threads);
    AtomicIntegerArray runs = new AtomicIntegerArray(threads);
    List<String> names = new CopyOnWriteArrayList<>();

    Together.run(
        threads,
        index -> {
          allHere.await(5, TimeUnit.SECONDS);
          runs.incrementAndGet(index);
          names.add(Thread.currentThread().getName());
        });

    for (int i = 0; i < threads; i++) {
      assertEquals(1, runs.get(i));
      assertTrue(names.contains("together-" + i), names.toString());
    }
  }

  @Test
  void releasesNoTaskBeforeEveryThreadHasStarted() throws Exception {
    int threads = 32;
    AtomicInteger fewestSeen = new AtomicInteger(Integer.MAX_VALUE);
    CyclicBarrier allCounted = new CyclicBarrier(threads);

    // Each task counts the workers that exist as soon as it is released.
    Together.run(
        threads,
        index -> {
          long alive =
              Thread.getAllStackTraces().keySet().stream()
                  .filter(thread -> thread.getName().startsWith("together-"))
                  .count();
          fewestSeen.accumulateAndGet((int) alive, Math::min);
          // Nobody may finish before the others have counted, or they would count too few.
          allCounted.await(5, TimeUnit.SECONDS);
        });

    assertTrue(fewestSeen.get() >= threads, "a task ran early: " + fewestSeen.get());
  }

  @Test
  void releasesNoTaskUntilTheLastThreadArrives() throws Exception {
    CountDownLatch taskStarted = new CountDownLatch(1);
    AtomicBoolean early = new AtomicBoolean();
    // Thread 1 is held back before it arrives, and watches for a task that starts without it.
    ThreadFactory factory =
        holdingBack(1, () -> early.set(await(taskStarted, Duration.ofMillis(300))), Thread::new);

    Together.run(2, Duration.ofSeconds(5), factory, index -> taskStarted.countDown());

    assertFalse(early.get(), "a task ran before the last thread arrived");
  }

  @Test
  void opensNoGateWhenThreadNeverArrives() {
    CountDownLatch never = new CountDownLatch(1);
    CountDownLatch taskStarted = new CountDownLatch(1);
    AtomicBoolean ran = new AtomicBoolean();
    // Thread 0 never arrives. It is also the first to be interrupted, and holds the caller there
    // for
    // a moment, so that thread 1 would have time to run its task if the gate had been opened.
    ThreadFactory factory =
        holdingBack(
            0,
            () -> await(never, Duration.ofSeconds(10)),
            body ->
                new Thread(body) {
                  @Override
                  public void interrupt() {
                    ran.set(await(taskStarted, Duration.ofMillis(300)));
                    super.interrupt();
                  }
                });

    assertThrows(
        TimeoutException.class,
        () -> Together.run(2, Duration.ofMillis(500), factory, index -> taskStarted.countDown()));

    assertFalse(ran.get(), "a task ran although one thread never arrived");
  }

  @Test
  void usesOneDeadlineForArrivingAndWorking() {
    CountDownLatch never = new CountDownLatch(1);
    // Arriving takes 1.5 s of the 2 s, so the work has only 0.5 s left.
    ThreadFactory factory =
        holdingBack(0, () -> await(never, Duration.ofMillis(1500)), Thread::new);
    long start = System.nanoTime();

    assertThrows(
        TimeoutException.class,
        () -> Together.run(1, Duration.ofSeconds(2), factory, index -> never.await()));

    // A second full timeout for the work would take 3.5 s.
    assertTrue(System.nanoTime() - start < Duration.ofSeconds(3).toNanos());
  }

  @Test
  void rethrowsTheExceptionOfTask() {
    IOException boom = new IOException("boom");

    Exception thrown =
        assertThrows(
            IOException.class,
            () ->
                Together.run(
                    4,
                    index -> {
                      if (index == 2) {
                        throw boom;
                      }
                    }));

    assertSame(boom, thrown);
  }

  @Test
  void rethrowsErrors() {
    AssertionError boom = new AssertionError("boom");

    AssertionError thrown =
        assertThrows(
            AssertionError.class,
            () ->
                Together.run(
                    1,
                    index -> {
                      throw boom;
                    }));

    assertSame(boom, thrown);
  }

  @Test
  void keepsTheFirstOfTwoFailures() {
    AtomicReference<Thread> first = new AtomicReference<>();
    CountDownLatch published = new CountDownLatch(1);

    Exception thrown =
        assertThrows(
            IOException.class,
            () ->
                Together.run(
                    2,
                    index -> {
                      if (index == 0) {
                        first.set(Thread.currentThread());
                        published.countDown();
                        throw new IOException("first");
                      }
                      // Fail only after the first thread has ended, so the order is certain.
                      assertTrue(published.await(5, TimeUnit.SECONDS));
                      assertTrue(first.get().join(Duration.ofSeconds(5)));
                      throw new IllegalStateException("second");
                    }));

    assertEquals("first", thrown.getMessage());
  }

  @Test
  void timesOutAndStopsTheWorkers() {
    CountDownLatch never = new CountDownLatch(1);
    List<Thread> workers = new CopyOnWriteArrayList<>();

    assertThrows(
        TimeoutException.class,
        () ->
            Together.run(
                3,
                ARRIVAL_TIMEOUT,
                index -> {
                  workers.add(Thread.currentThread());
                  never.await();
                }));

    assertEquals(3, workers.size());
    assertArrayEquals(
        new boolean[] {false, false, false},
        new boolean[] {
          workers.get(0).isAlive(), workers.get(1).isAlive(), workers.get(2).isAlive()
        });
  }

  @Test
  void reportsTheFailureThatLeftOthersWaiting() {
    CountDownLatch never = new CountDownLatch(1);

    IOException thrown =
        assertThrows(
            IOException.class,
            () ->
                Together.run(
                    2,
                    ARRIVAL_TIMEOUT,
                    index -> {
                      if (index == 0) {
                        throw new IOException("cause");
                      }
                      never.await();
                    }));

    assertEquals("cause", thrown.getMessage());
    assertEquals(TimeoutException.class, thrown.getSuppressed()[0].getClass());
  }

  @Test
  void returnsEvenWhenTaskIgnoresInterruption() {
    AtomicBoolean release = new AtomicBoolean();
    AtomicReference<Thread> stubborn = new AtomicReference<>();

    try {
      assertThrows(
          TimeoutException.class,
          () ->
              Together.run(
                  1,
                  ARRIVAL_TIMEOUT,
                  index -> {
                    stubborn.set(Thread.currentThread());
                    while (!release.get()) {
                      Thread.onSpinWait();
                    }
                  }));
      assertTrue(stubborn.get().isAlive());
      assertTrue(stubborn.get().isDaemon());
    } finally {
      // Let the thread go, so that the test leaves nothing running.
      release.set(true);
    }
  }

  @Test
  void passesOnInterruptionOfTheCaller() {
    CountDownLatch never = new CountDownLatch(1);
    Thread.currentThread().interrupt();

    assertThrows(InterruptedException.class, () -> Together.run(2, index -> never.await()));

    assertFalse(Thread.currentThread().isInterrupted());
  }

  @Test
  void keepsTheInterruptFlagIfInterruptedWhileCleaningUp() {
    AtomicBoolean release = new AtomicBoolean();
    Thread caller = Thread.currentThread();

    try {
      // The worker ignores the first interrupt, then interrupts the caller, which by then is
      // waiting for it to stop.
      assertThrows(
          TimeoutException.class,
          () ->
              Together.run(
                  1,
                  ARRIVAL_TIMEOUT,
                  index -> {
                    while (!Thread.currentThread().isInterrupted()) {
                      Thread.onSpinWait();
                    }
                    caller.interrupt();
                    while (!release.get()) {
                      Thread.onSpinWait();
                    }
                  }));
      // interrupted() reads and clears the flag, so later tests are not affected.
      assertTrue(Thread.interrupted());
    } finally {
      release.set(true);
    }
  }

  @Test
  void needsAtLeastOneThread() {
    assertThrows(IllegalArgumentException.class, () -> Together.run(0, index -> {}));
  }

  // Makes daemon threads; thread number `held` (from 0) runs `before` before it does its work.
  private static ThreadFactory holdingBack(
      int held, Runnable before, Function<Runnable, Thread> newThread) {
    AtomicInteger made = new AtomicInteger();
    return body -> {
      boolean hold = made.getAndIncrement() == held;
      Thread thread =
          newThread.apply(
              hold
                  ? () -> {
                    before.run();
                    body.run();
                  }
                  : body);
      thread.setDaemon(true);
      return thread;
    };
  }

  // True if the latch opened in time. An interrupt ends the wait and stays requested.
  private static boolean await(CountDownLatch latch, Duration limit) {
    try {
      return latch.await(limit.toNanos(), TimeUnit.NANOSECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
