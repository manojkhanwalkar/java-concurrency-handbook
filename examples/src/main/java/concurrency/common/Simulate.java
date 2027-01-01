package concurrency.common;

import java.time.Duration;

/**
 * Stands in for real work, so that examples never call external services.
 *
 * <p>{@link #io} behaves like waiting for a slow network call and {@link #cpu} like a calculation.
 * Any thread may call them. See "Common code" in {@code SPEC.md}.
 */
public final class Simulate {

  private Simulate() {}

  /**
   * Waits for {@code millis} milliseconds without using a core, like a slow network call.
   *
   * @throws InterruptedException if the thread is interrupted before or during the wait; the
   *     interrupt flag is then clear
   * @throws IllegalArgumentException if {@code millis} is negative
   */
  public static void io(long millis) throws InterruptedException {
    requireNotNegative(millis);
    // sleep() gives up the core, as a thread blocked on a socket does, and wakes on interrupt.
    Thread.sleep(Duration.ofMillis(millis));
  }

  /**
   * Keeps a core busy for {@code millis} milliseconds of elapsed time, like a calculation.
   *
   * @throws InterruptedException if the thread is interrupted before or during the work; the
   *     interrupt flag is then clear
   * @throws IllegalArgumentException if {@code millis} is negative
   */
  public static void cpu(long millis) throws InterruptedException {
    requireNotNegative(millis);
    long budget = Duration.ofMillis(millis).toNanos();
    long start = System.nanoTime();
    do {
      // A busy loop never blocks, so nothing interrupts it for us. We have to look at the flag
      // ourselves, or a cancelled task would run to the end. interrupted() also clears the flag,
      // which matches what sleep() does when it throws.
      if (Thread.interrupted()) {
        throw new InterruptedException("interrupted while computing");
      }
      // Compare differences, not absolute values: nanoTime() may be negative or wrap around.
    } while (System.nanoTime() - start < budget);
  }

  private static void requireNotNegative(long millis) {
    if (millis < 0) {
      throw new IllegalArgumentException("millis must not be negative: " + millis);
    }
  }
}
