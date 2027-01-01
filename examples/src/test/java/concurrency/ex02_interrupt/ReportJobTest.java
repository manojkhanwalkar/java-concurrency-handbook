package concurrency.ex02_interrupt;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import concurrency.ex02_interrupt.ReportJob.Outcome;
import concurrency.ex02_interrupt.ReportJob.Phase;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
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
            .name("report")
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
            .name("generator")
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

  // A folder with a file in it cannot be deleted by deleteIfExists, on any file system.
  private void blockCleanup(Path partial) {
    try {
      Files.delete(partial);
      Files.createDirectory(partial);
      Files.createFile(partial.resolve("keep"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void failedCleanupDoesNotReplaceTheInterrupt() {
    Path partial = folder.resolve("r.txt.part");
    ReportJob job =
        new ReportJob(
            folder.resolve("r.txt"),
            1,
            LONG,
            Duration.ZERO,
            phase -> {
              blockCleanup(partial);
              Thread.currentThread().interrupt();
            });

    job.run();

    // interrupted() also clears the flag, so that it does not leak into the next test.
    assertTrue(Thread.interrupted(), "the interrupt request was lost");
    assertEquals(Outcome.CANCELLED, job.outcome());
  }

  @Test
  void failedCleanupIsAttachedToTheException() {
    Path partial = folder.resolve("r.txt.part");
    ReportJob job =
        new ReportJob(
            folder.resolve("r.txt"),
            1,
            LONG,
            Duration.ZERO,
            phase -> {
              blockCleanup(partial);
              Thread.currentThread().interrupt();
            });

    InterruptedException thrown = assertThrows(InterruptedException.class, job::generate);

    assertEquals(1, thrown.getSuppressed().length);
    assertTrue(thrown.getSuppressed()[0] instanceof DirectoryNotEmptyException);
  }

  @Test
  void interruptIsNoticedWhenThereIsNothingToCompute() {
    ReportJob job =
        new ReportJob(
            folder.resolve("r.txt"),
            1,
            Duration.ZERO,
            Duration.ZERO,
            phase -> {
              if (phase == Phase.COMPUTING) {
                Thread.currentThread().interrupt();
              }
            });

    assertThrows(InterruptedException.class, job::generate);
    assertFalse(Files.exists(job.partialFile()));
  }

  @Test
  void uncheckedExceptionIsRecordedAsFailureAndRethrown() {
    ReportJob job =
        new ReportJob(
            folder.resolve("r.txt"),
            1,
            Duration.ZERO,
            Duration.ZERO,
            phase -> {
              throw new IllegalStateException("broken listener");
            });

    assertThrows(IllegalStateException.class, job::run);
    assertEquals(Outcome.FAILED, job.outcome());
    assertFalse(Files.exists(job.partialFile()));
  }

  // The cancellation is reported on the console, with what happened to the partial file.
  @Test
  void cancellationLogSaysThePartialFileWasRemoved() throws Exception {
    ReportJob job =
        new ReportJob(
            folder.resolve("r.txt"),
            1,
            LONG,
            Duration.ZERO,
            phase -> Thread.currentThread().interrupt());

    String output = printedBy(job);

    assertTrue(output.contains("cancelled: partial file removed"), output);
  }

  @Test
  void cancellationLogSaysWhenThePartialFileCouldNotBeRemoved() throws Exception {
    Path partial = folder.resolve("r.txt.part");
    ReportJob job =
        new ReportJob(
            folder.resolve("r.txt"),
            1,
            LONG,
            Duration.ZERO,
            phase -> {
              blockCleanup(partial);
              Thread.currentThread().interrupt();
            });

    String output = printedBy(job);

    assertTrue(output.contains("cancelled: partial file could not be removed"), output);
  }

  // Runs the job and returns what it printed. Clears the interrupt flag that run() restores.
  private static String printedBy(ReportJob job) {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      job.run();
    } finally {
      System.setOut(original);
      Thread.interrupted();
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  // The job logs "written" after the last chunk is computed, so an interrupt sent at that line is
  // too late to stop it.
  @Test
  void interruptAfterTheLastChunkStillCompletesTheReport() throws Exception {
    Path report = folder.resolve("r.txt");
    ReportJob job = new ReportJob(report, 1, Duration.ZERO, Duration.ZERO, phase -> {});
    PrintStream original = System.out;
    System.setOut(
        new PrintStream(OutputStream.nullOutputStream()) {
          @Override
          public void println(String line) {
            if (line.contains("chunk 1 of 1 written")) {
              Thread.currentThread().interrupt();
            }
          }
        });
    boolean flag;
    try {
      assertDoesNotThrow(job::generate, "a late interrupt stopped the job");
    } finally {
      System.setOut(original);
      // interrupted() also clears the flag, so that it does not leak into the next test.
      flag = Thread.interrupted();
    }

    assertTrue(flag, "the interrupt request was lost");
    assertTrue(Files.exists(report));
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
