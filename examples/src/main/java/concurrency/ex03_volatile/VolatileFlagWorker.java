package concurrency.ex03_volatile;

import java.time.Duration;

/**
 * A background worker told to stop through a volatile field, which it always notices.
 *
 * <p>The idea: a write to a volatile field is visible to every thread that reads the field
 * afterwards. One thread, usually the main thread, calls {@link #start}, {@link #requestStop} and
 * {@link #awaitStop}; the worker's own thread runs the loop. Guide: {@code docs/ex03_volatile.md}.
 */
public final class VolatileFlagWorker {

  // Written by the caller, read by the worker. Guarded by: volatile.
  // FIX: volatile makes the loop read the field again on every turn and see the new value.
  private volatile boolean stopRequested;

  // Written by the worker, read by the caller after join(). Guarded by: the thread's end.
  private long spins;

  private final Thread thread;

  /** Creates a worker that is not yet running. */
  public VolatileFlagWorker() {
    // Daemon: if a caller forgets requestStop(), the program can still exit.
    this.thread = Thread.ofPlatform().name("volatile-flag").daemon().unstarted(this::work);
  }

  /** Starts the worker thread and returns at once. Call it only once. */
  public void start() {
    thread.start();
  }

  /** Asks the worker to stop. It does not block. */
  public void requestStop() {
    // FIX: a volatile write, which the worker's next read of the field is bound to see.
    stopRequested = true;
  }

  /**
   * Blocks until the worker has ended, for at most {@code timeout}.
   *
   * @return true if the worker has ended
   * @throws InterruptedException if the calling thread is interrupted while waiting
   */
  public boolean awaitStop(Duration timeout) throws InterruptedException {
    // join() with a limit, so that a mistake here cannot hang the caller.
    return thread.join(timeout);
  }

  /** Returns how often the loop ran. Call it only after {@link #awaitStop} has returned true. */
  public long spins() {
    return spins;
  }

  // Lets tests see that the thread is a daemon and how much processor time it has used.
  Thread thread() {
    return thread;
  }

  // The worker never blocks and ignores interruption; requestStop() is the only way to end it.
  private void work() {
    long count = 0;
    // FIX: a volatile read on every turn.
    while (!stopRequested) {
      count++;
    }
    // Published to the caller by the end of this thread, which join() waits for.
    spins = count;
  }
}
