package concurrency.common;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/**
 * Waits until something has become true, instead of sleeping and hoping.
 *
 * <p>Use it only when no latch or future can report the event, for example to see that a thread has
 * blocked. The calling thread polls; the condition must be safe to read from it. See "Common code"
 * in {@code SPEC.md}.
 */
public final class Await {

  // Short enough that tests stay fast, long enough not to keep a core busy.
  private static final Duration PAUSE = Duration.ofMillis(1);

  private Await() {}

  /**
   * Blocks until {@code condition} is true, for at most about {@code timeout}.
   *
   * @throws AssertionError if the condition is still false when the time is up
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  public static void until(BooleanSupplier condition, Duration timeout)
      throws InterruptedException {
    long budget = timeout.toNanos();
    long start = System.nanoTime();
    // Test first, so that a condition that already holds costs nothing.
    while (!condition.getAsBoolean()) {
      if (System.nanoTime() - start >= budget) {
        throw new AssertionError("condition still false after " + timeout.toMillis() + " ms");
      }
      // Pause between looks; this also makes the wait respond to interruption.
      Thread.sleep(PAUSE);
    }
  }
}
