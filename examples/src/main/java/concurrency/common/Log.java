package concurrency.common;

import java.util.Locale;

/**
 * Prints one line per event, so that you can see how threads interleave.
 *
 * <p>Each line holds the milliseconds since this class was first used, the name of the thread that
 * logged it and a mark when that thread is virtual. Any thread may call it. See "Common code" in
 * {@code SPEC.md}.
 */
public final class Log {

  // Read by every logging thread. Written once, while the class is initialised, which the JVM
  // makes visible to all threads.
  private static final long START_NANOS = System.nanoTime();

  private Log() {}

  /**
   * Prints {@code message} with the elapsed time and the current thread. It may block briefly while
   * another thread is printing; it ignores interruption and leaves the interrupt flag as it was.
   */
  public static void line(String message) {
    // nanoTime() only means something as a difference, and never jumps when the clock is changed.
    long elapsed = (System.nanoTime() - START_NANOS) / 1_000_000;
    Thread thread = Thread.currentThread();

    // Virtual threads have no name unless one is given, so fall back to the thread's id.
    String name = thread.getName().isEmpty() ? "#" + thread.threadId() : thread.getName();
    String mark = thread.isVirtual() ? " (virtual)" : "";

    // One println call per event: PrintStream locks itself, so lines never mix mid-way.
    System.out.println(
        String.format(Locale.ROOT, "%6d ms [%s%s] %s", elapsed, name, mark, message));
  }
}
