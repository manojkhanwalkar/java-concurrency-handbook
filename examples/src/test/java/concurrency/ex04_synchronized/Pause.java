package concurrency.ex04_synchronized;

import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** A pause that holds the first sale half done until the test releases it. */
final class Pause implements Runnable {

  private final CountDownLatch reached = new CountDownLatch(1);
  private final CountDownLatch release = new CountDownLatch(1);
  private final AtomicBoolean armed = new AtomicBoolean(true);

  @Override
  public void run() {
    if (armed.getAndSet(false)) {
      reached.countDown();
      await(release);
    }
  }

  void awaitReached() {
    await(reached);
  }

  void release() {
    release.countDown();
  }

  private static void await(CountDownLatch latch) {
    try {
      assertTrue(latch.await(10, TimeUnit.SECONDS), "the sale never got there");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }

  static Thread start(Runnable body) {
    Thread thread = Thread.ofPlatform().daemon().unstarted(body);
    thread.start();
    return thread;
  }

  /** Waits until the thread is stuck at a lock or has finished, and returns which. */
  static Thread.State settle(Thread thread) throws InterruptedException {
    Await.until(
        () -> thread.getState() == Thread.State.BLOCKED || !thread.isAlive(),
        Duration.ofSeconds(10));
    return thread.getState();
  }

  static void finish(Thread thread) throws InterruptedException {
    assertTrue(thread.join(Duration.ofSeconds(10)), "thread still running");
  }
}
