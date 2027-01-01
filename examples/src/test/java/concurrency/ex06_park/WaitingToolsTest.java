package concurrency.ex06_park;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Backs the guide's table: which waiting calls give a held lock back. */
@Timeout(10)
class WaitingToolsTest {

  private static final Duration WAIT = Duration.ofSeconds(5);

  private static Thread start(Runnable body) {
    return Thread.ofPlatform().name("sleeper").daemon().start(body);
  }

  @Test
  void sleepKeepsTheLock() throws InterruptedException {
    ReentrantLock lock = new ReentrantLock();
    Thread sleeper =
        start(() -> {
          lock.lock();
          try {
            Thread.sleep(WAIT);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          } finally {
            lock.unlock();
          }
        });
    Await.until(() -> sleeper.getState() == Thread.State.TIMED_WAITING, WAIT);

    assertFalse(lock.tryLock(), "sleep gave the lock back");
    sleeper.interrupt();
    assertTrue(sleeper.join(WAIT));
  }

  @Test
  void parkKeepsTheLock() throws InterruptedException {
    ReentrantLock lock = new ReentrantLock();
    AtomicBoolean done = new AtomicBoolean();
    Thread sleeper =
        start(() -> {
          lock.lock();
          try {
            while (!done.get()) {
              LockSupport.park();
            }
          } finally {
            lock.unlock();
          }
        });
    Await.until(() -> sleeper.getState() == Thread.State.WAITING, WAIT);

    assertFalse(lock.tryLock(), "park gave the lock back");
    done.set(true);
    LockSupport.unpark(sleeper);
    assertTrue(sleeper.join(WAIT));
  }

  @Test
  void conditionAwaitGivesTheLockBack() throws InterruptedException {
    ReentrantLock lock = new ReentrantLock();
    Condition opened = lock.newCondition();
    Thread sleeper =
        start(() -> {
          lock.lock();
          try {
            // Nobody signals: the loop ends only by the interrupt below.
            while (!Thread.currentThread().isInterrupted()) {
              opened.await();
            }
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          } finally {
            lock.unlock();
          }
        });
    Await.until(() -> sleeper.getState() == Thread.State.WAITING, WAIT);

    assertTrue(lock.tryLock(5, TimeUnit.SECONDS), "await kept the lock");
    lock.unlock();
    sleeper.interrupt();
    assertTrue(sleeper.join(WAIT));
  }

  @Test
  void objectWaitGivesTheMonitorBack() throws InterruptedException {
    Object monitor = new Object();
    Thread sleeper =
        start(() -> {
          synchronized (monitor) {
            try {
              // Nobody notifies: the loop ends only by the interrupt below.
              while (!Thread.currentThread().isInterrupted()) {
                monitor.wait(WAIT.toMillis());
              }
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
        });
    Await.until(() -> sleeper.getState() == Thread.State.TIMED_WAITING, WAIT);
    AtomicBoolean entered = new AtomicBoolean();

    Thread other =
        start(() -> {
          synchronized (monitor) {
            entered.set(true);
          }
        });

    assertTrue(other.join(Duration.ofSeconds(2)) && entered.get(), "wait kept the monitor");
    sleeper.interrupt();
    assertTrue(sleeper.join(WAIT));
  }
}
