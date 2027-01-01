package concurrency.ex02_interrupt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import concurrency.ex02_interrupt.ReportJob.Outcome;
import concurrency.ex02_interrupt.ReportJob.Phase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(10)
class ReportJobTest {

  private static final Duration WAIT = Duration.ofSeconds(5);
  private static final Duration LONG = Duration.ofSeconds(60);

  @TempDir Path folder;

  @Test
  void completeReportHasEveryChunkAndNoPartialFile() throws Exception {
    Path report = folder.resolve("r.txt");
    ReportJob job = new ReportJob(report, 3, Duration.ZERO, Duration.ofMillis(5), phase -> {});

    job.run();

    assertEquals(Outcome.DONE, job.outcome());
    assertEquals(4, Files.readAllLines(report).size());
    assertFalse(Files.exists(job.partialFile()));
    assertFalse(Thread.currentThread().isInterrupted());
  }

  @Test
  void stopsPromptlyWhileSleeping() throws Exception {
    assertCancelledDuring(Phase.FETCHING, LONG, Duration.ZERO);
  }

  @Test
  void stopsPromptlyWhileComputing() throws Exception {
    assertCancelledDuring(Phase.COMPUTING, Duration.ZERO, LONG);
  }

  // The phase lasts a minute, so the job can only end in time by noticing the interrupt.
  private void assertCancelledDuring(Phase wanted, Duration fetch, Duration compute)
      throws Exception {
    CountDownLatch reached = new CountDownLatch(1);
    Path report = folder.resolve("r.txt");
    ReportJob job =
        new ReportJob(
            report,
            3,
            fetch,
            compute,
            phase -> {
              if (phase == wanted) {
                reached.countDown();
              }
            });
    AtomicBoolean flagAfterRun = new AtomicBoolean();
    Thread worker =
        Thread.ofPlatform()
            .daemon()
            .start(() -> {
              job.run();
              flagAfterRun.set(Thread.currentThread().isInterrupted());
            });
    assertTrue(reached.await(5, TimeUnit.SECONDS));
    if (wanted == Phase.FETCHING) {
      Await.until(() -> worker.getState() == Thread.State.TIMED_WAITING, WAIT);
    }
    assertTrue(Files.exists(job.partialFile()));

    worker.interrupt();

    assertTrue(worker.join(Duration.ofSeconds(2)), "the job did not stop");
    assertEquals(Outcome.CANCELLED, job.outcome());
    assertTrue(flagAfterRun.get(), "run() did not restore the interrupt flag");
    assertFalse(Files.exists(job.partialFile()));
    assertFalse(Files.exists(report));
  }

  @Test
  void generateThrowsWithTheFlagClearedAfterAnInterrupt() throws Exception {
    ReportJob job = new ReportJob(folder.resolve("r.txt"), 1, LONG, Duration.ZERO, phase -> {});
    AtomicReference<String> seen = new AtomicReference<>();
    Thread worker =
        Thread.ofPlatform()
            .daemon()
            .start(() -> {
              Thread.currentThread().interrupt();
              try {
                job.generate();
                seen.set("no exception");
              } catch (InterruptedException e) {
                seen.set("flag " + Thread.currentThread().isInterrupted());
              } catch (IOException e) {
                seen.set(e.toString());
              }
            });

    assertTrue(worker.join(WAIT));
    assertEquals("flag false", seen.get());
    assertFalse(Files.exists(job.partialFile()));
  }

  @Test
  void fileErrorIsReportedAsFailure() {
    Path report = folder.resolve("missing").resolve("r.txt");
    ReportJob job = new ReportJob(report, 1, Duration.ZERO, Duration.ZERO, phase -> {});

    job.run();

    assertEquals(Outcome.FAILED, job.outcome());
    assertThrows(IOException.class, job::generate);
  }
}
