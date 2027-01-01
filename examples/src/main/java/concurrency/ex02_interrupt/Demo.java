package concurrency.ex02_interrupt;

import concurrency.common.Await;
import concurrency.common.Check;
import concurrency.common.Log;
import concurrency.ex02_interrupt.ReportJob.Phase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Tells the cancellation story on the console: the main thread is the user who cancels, and each
 * job runs on a thread of its own. Guide: {@code docs/ex02_interrupt.md}.
 */
public final class Demo {

  private static final Duration WAIT = Duration.ofSeconds(5);

  // Long enough that only a cancellation can end a phase in time.
  private static final Duration LONG = Duration.ofSeconds(5);

  private Demo() {}

  /** Runs the story; blocks for about a second and exits 1 if a claim fails. */
  public static void main(String[] args) throws IOException, InterruptedException {
    Check check = new Check();
    tellStory(check);
    check.finish();
  }

  // Works in a new temporary folder and removes it again.
  static void tellStory(Check check) throws IOException, InterruptedException {
    Path folder = Files.createTempDirectory("reports");
    Log.line("--- cancel while it sleeps ---");
    cancelDuring(Phase.FETCHING, folder.resolve("sales.txt"), check);

    Log.line("--- cancel while it computes ---");
    cancelDuring(Phase.COMPUTING, folder.resolve("stock.txt"), check);

    Log.line("--- a stubborn job ---");
    ignoreTheRequest(check);

    // Deleting fails if anything is left inside, so this also shows that the jobs cleaned up.
    Files.delete(folder);
  }

  // Proves that the job stops promptly in the given phase and removes its partial file.
  private static void cancelDuring(Phase phase, Path report, Check check)
      throws InterruptedException {
    // Opens when the job reaches the phase we want to interrupt.
    CountDownLatch reached = new CountDownLatch(1);
    boolean sleeping = phase == Phase.FETCHING;
    ReportJob job =
        new ReportJob(
            report,
            3,
            sleeping ? LONG : Duration.ZERO,
            sleeping ? Duration.ZERO : LONG,
            now -> {
              if (now == phase) {
                reached.countDown();
              }
            });
    Thread worker = Thread.ofPlatform().name("report").start(job);

    // Wait until the job is where we want it, with a limit in case it never gets there.
    check.that("the job reached " + phase, reached.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));
    if (sleeping) {
      Await.until(() -> worker.getState() == Thread.State.TIMED_WAITING, WAIT);
    }
    Log.line("user presses cancel");
    long pressed = System.nanoTime();
    // interrupt() only asks. It returns at once; the worker stops in its own time.
    worker.interrupt();
    // So wait for it, but not for ever.
    boolean ended = worker.join(WAIT);
    long millis = (System.nanoTime() - pressed) / 1_000_000;
    Log.line("the job stopped after " + millis + " ms");

    check.that("it stopped in under 1000 ms", ended && millis < 1000);
    check.that("the outcome is CANCELLED", job.outcome() == ReportJob.Outcome.CANCELLED);
    check.that("no file is left", !Files.exists(report) && !Files.exists(job.partialFile()));
  }

  // Proves that an interrupt does nothing to a job that swallows it.
  private static void ignoreTheRequest(Check check) throws InterruptedException {
    StubbornJob job = new StubbornJob(3, Duration.ofMillis(200));
    Thread worker = Thread.ofPlatform().name("stubborn").start(job);
    Await.until(() -> worker.getState() == Thread.State.TIMED_WAITING, WAIT);
    Log.line("user presses cancel");
    worker.interrupt();
    // The job is bounded, so this join ends once all chunks are done.
    boolean ended = worker.join(WAIT);
    check.that("the stubborn job did every chunk anyway", ended && job.chunksDone() == 3);
  }
}
