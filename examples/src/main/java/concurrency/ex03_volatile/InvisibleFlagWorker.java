package concurrency.ex03_volatile;

import java.time.Duration;

/**
 * Broken: a background worker told to stop through a plain field, which it may never notice.
 *
 * <p>The problem: nothing tells the compiler that another thread changes the flag, so a compiled
 * loop may read it once and never again. One thread, usually the main thread, calls {@link #start},
 * {@link #requestStop} and {@link #awaitStop}; the worker's own thread runs the loop. Because a
 * stuck loop cannot be stopped from outside, the worker gives up by itself after its lifetime.
 * Guide: {@code docs/ex03_volatile.md}.
 */
public final class InvisibleFlagWorker {

  // Written by the caller, read by the worker. Guarded by: nothing.
  // BUG: not volatile, so the worker has no reason to read it more than once.
  private boolean stopRequested;

  // Written by the worker, read by the caller after join(). Guarded by: the thread's end.
  private long spins;
  // Written by the worker, read by the caller after join(). Guarded by: the thread's end.
  private boolean gaveUp;

  private final long lifetimeNanos;
  private final Thread thread;

  /**
   * Creates a worker that is not yet running.
   *
   * @param lifetime how long the worker runs at most if it never sees the stop request
   */
  public InvisibleFlagWorker(Duration lifetime) {
    this.lifetimeNanos = lifetime.toNanos();
    // Daemon: a thread that will not stop must not keep the program alive.
    this.thread = Thread.ofPlatform().name("invisible-flag").daemon().unstarted(this::work);
  }

  /** Starts the worker thread and returns at once. Call it only once. */
  public void start() {
    // Everything written before start() is visible to the new thread.
    thread.start();
  }

  /** Asks the worker to stop. It does not block, and the worker may not notice. */
  public void requestStop() {
    // BUG: a plain write. Nothing promises that the running worker will ever see it.
    stopRequested = true;
  }

  /**
   * Blocks until the worker has ended, for at most {@code timeout}.
   *
   * @return true if the worker has ended
   * @throws InterruptedException if the calling thread is interrupted while waiting
   */
  public boolean awaitStop(Duration timeout) throws InterruptedException {
    // join() with a limit: a stuck worker must not hang the caller.
    return thread.join(timeout);
  }

  /**
   * Returns true if the worker ended because its lifetime ran out, not because it saw the flag.
   * Call it only after {@link #awaitStop} has returned true.
   */
  public boolean gaveUp() {
    return gaveUp;
  }

  /** Returns how often the loop ran. Call it only after {@link #awaitStop} has returned true. */
  public long spins() {
    return spins;
  }

  // Lets tests see that the thread is a daemon and how much processor time it has used.
  Thread thread() {
    return thread;
  }

  // The worker never blocks and ignores interruption: checking the interrupt flag reads a value
  // with
  // volatile rules, which could make the bug disappear.
  private void work() {
    long start = System.nanoTime();
    // A local variable: only this thread can see it, so counting costs almost nothing.
    long count = 0;
    // BUG: the compiler may read stopRequested once and loop on that old value.
    while (!stopRequested) {
      count++;
      // About once in a million turns, look at the clock, so that a stuck worker ends by itself.
      if ((count & 0xFFFFF) == 0 && System.nanoTime() - start >= lifetimeNanos) {
        gaveUp = true;
        break;
      }
    }
    // Published to the caller by the end of this thread, which join() waits for.
    spins = count;
  }
}
