package concurrency.ex02_interrupt;

import concurrency.common.Log;
import concurrency.common.Simulate;
import java.time.Duration;

/**
 * BROKEN ON PURPOSE: a job that cannot be cancelled. Compare it with {@link ReportJob}.
 *
 * <p>It makes both usual mistakes: it swallows the interrupt, and it offers a plain flag that it
 * looks at only between chunks, which cannot wake it from a sleep. It always ends, because the
 * number of chunks is fixed. One thread runs it; any other may interrupt it or call {@link
 * #requestStop()}. Guide: {@code docs/ex02_interrupt.md}.
 */
public final class StubbornJob implements Runnable {

  private final int chunks;
  private final Duration fetch;

  // Guarded by: volatile. Written by the cancelling thread, read by the job's thread.
  private volatile boolean stopRequested;
  // Guarded by: volatile. Written by the job's thread only.
  private volatile int chunksDone;

  /** Creates a job of {@code chunks} chunks, each of which sleeps for {@code fetch}. */
  public StubbornJob(int chunks, Duration fetch) {
    this.chunks = chunks;
    this.fetch = fetch;
  }

  /** Sets the flag. It does not wait, and it does not wake a sleeping job. */
  public void requestStop() {
    // BUG: nobody reads this while the job sleeps. Interrupting the thread would wake it.
    stopRequested = true;
  }

  /** Returns how many chunks are done, without waiting. */
  public int chunksDone() {
    return chunksDone;
  }

  /** Does the chunks, sleeping in each one; an interrupt does not stop it. */
  @Override
  public void run() {
    for (int chunk = 1; chunk <= chunks && !stopRequested; chunk++) {
      try {
        Simulate.io(fetch.toMillis());
      } catch (InterruptedException e) {
        // BUG: the request is thrown away. sleep() has already cleared the flag, so after this
        // block nothing in the program knows that anyone asked us to stop.
      }
      chunksDone = chunk;
      Log.line("stubborn chunk " + chunk + " of " + chunks + " done");
    }
  }
}
