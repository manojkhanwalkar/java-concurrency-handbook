package concurrency.ex02_interrupt;

import concurrency.common.Log;
import concurrency.common.Simulate;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Writes a long report in chunks, and stops when asked to.
 *
 * <p>The problem: a user cancels a report that is half done. The idea: cancelling means
 * interrupting the thread that does the work, and the job co-operates, both while it sleeps and
 * while it computes, and removes its half-written file. One thread runs the job; any other thread
 * may interrupt it and read {@link #outcome()}. Use each job once, and run only one job per report
 * path at a time, because jobs for the same path share one partial file. Guide: {@code
 * docs/ex02_interrupt.md}.
 */
public final class ReportJob implements Runnable {

  /** What one chunk is doing. */
  public enum Phase {
    /** Waiting for the data, as for a slow database. */
    FETCHING,
    /** Using a core to add up the figures. */
    COMPUTING
  }

  /** How the job ended. */
  public enum Outcome {
    /** Not ended yet. */
    NOT_FINISHED,
    /** The report file is complete. */
    DONE,
    /** Interrupted; the partial file is removed, if the file system allows it. */
    CANCELLED,
    /**
     * A file operation failed, or the job threw an unchecked exception; the partial file is
     * removed, if the file system allows it.
     */
    FAILED
  }

  private final Path report;
  private final int chunks;
  private final Duration fetch;
  private final Duration compute;
  private final Consumer<Phase> onPhase;

  // Guarded by: volatile. Written by the job's thread only, read by any thread.
  private volatile Outcome outcome = Outcome.NOT_FINISHED;

  /**
   * Creates a job that writes {@code report} in {@code chunks} chunks, each of which waits for
   * {@code fetch} and then computes for {@code compute}. {@code onPhase} is told, on the job's
   * thread, what is about to happen.
   */
  public ReportJob(
      Path report, int chunks, Duration fetch, Duration compute, Consumer<Phase> onPhase) {
    this.report = report;
    this.chunks = chunks;
    this.fetch = fetch;
    this.compute = compute;
    this.onPhase = onPhase;
  }

  /** Returns where the report is built before it is complete. */
  public Path partialFile() {
    return report.resolveSibling(report.getFileName() + ".part");
  }

  /** Returns how the job ended, without waiting. */
  public Outcome outcome() {
    return outcome;
  }

  /**
   * Writes the report on the calling thread and returns its path. It blocks for the whole job. The
   * job notices an interrupt while it fetches or computes; it then stops, removes the partial file
   * and throws. An interrupt that arrives after the last chunk is computed is too late: the report
   * is completed and the interrupt flag stays set. If the partial file cannot be removed, that
   * failure is attached to the thrown exception as a suppressed exception.
   *
   * @throws InterruptedException if interrupted; the interrupt flag is then clear
   * @throws IOException if the file cannot be written
   */
  public Path generate() throws InterruptedException, IOException {
    Path partial = partialFile();
    try {
      Files.writeString(partial, "report\n");
      for (int chunk = 1; chunk <= chunks; chunk++) {
        // A blocking call such as this sleep notices an interrupt for us: it throws
        // InterruptedException, and it clears the flag as it does so.
        onPhase.accept(Phase.FETCHING);
        Simulate.io(fetch.toMillis());

        // A calculation does not block, so nothing throws. It has to look for itself.
        onPhase.accept(Phase.COMPUTING);
        long total = compute(chunk);

        Files.writeString(
            partial, "chunk " + chunk + ": " + total + "\n", StandardOpenOption.APPEND);
        Log.line("chunk " + chunk + " of " + chunks + " written");
      }
      // Readers see the report only when it is complete.
      Files.move(partial, report, StandardCopyOption.REPLACE_EXISTING);
      return report;
    } catch (Throwable failure) {
      // Clean up when anything goes wrong, cancellation included. A failed delete is attached to
      // the first exception, so that it cannot take its place.
      try {
        Files.deleteIfExists(partial);
      } catch (IOException cleanup) {
        failure.addSuppressed(cleanup);
      }
      throw failure;
    }
  }

  /**
   * Runs {@link #generate()} and records the outcome. {@code run} cannot throw a checked exception,
   * so after a cancellation it sets the interrupt flag again for whoever owns the thread.
   */
  @Override
  public void run() {
    try {
      generate();
      outcome = Outcome.DONE;
    } catch (InterruptedException e) {
      outcome = Outcome.CANCELLED;
      boolean removed = e.getSuppressed().length == 0;
      Log.line("cancelled: partial file " + (removed ? "removed" : "could not be removed"));
      // FIX: the exception cleared the flag; restore it, so that the request is not lost.
      Thread.currentThread().interrupt();
    } catch (IOException e) {
      outcome = Outcome.FAILED;
      Log.line("failed: " + e);
    } catch (RuntimeException | Error e) {
      // A bug or a bad argument: record it, and let the thread report the exception.
      outcome = Outcome.FAILED;
      throw e;
    }
  }

  // Keeps a core busy for the compute time, and returns a figure that depends on the chunk.
  private long compute(int chunk) throws InterruptedException {
    long budget = compute.toNanos();
    long start = System.nanoTime();
    long total = chunk;
    // do-while: look at the flag at least once, even when there is no time to spend.
    do {
      // Look at the flag often. interrupted() also clears it, as a blocking call would, and we
      // pass the request on by throwing.
      if (Thread.interrupted()) {
        throw new InterruptedException("cancelled while computing");
      }
      total = total * 31 + chunk;
    } while (System.nanoTime() - start < budget);
    return total;
  }
}
