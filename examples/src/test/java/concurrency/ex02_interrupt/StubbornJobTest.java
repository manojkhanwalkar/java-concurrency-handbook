package concurrency.ex02_interrupt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class StubbornJobTest {

  private static final Duration WAIT = Duration.ofSeconds(5);

  @Test
  void swallowsTheInterruptAndDoesEveryChunk() throws Exception {
    StubbornJob job = new StubbornJob(3, Duration.ofMillis(200));
    AtomicBoolean flagAfterRun = new AtomicBoolean(true);
    Thread worker =
        Thread.ofPlatform()
            .name("stubborn")
            .daemon()
            .start(() -> {
              job.run();
              flagAfterRun.set(Thread.currentThread().isInterrupted());
            });
    Await.until(() -> worker.getState() == Thread.State.TIMED_WAITING, WAIT);

    worker.interrupt();

    assertTrue(worker.join(WAIT));
    assertEquals(3, job.chunksDone());
    assertFalse(flagAfterRun.get(), "the request should be lost");
  }

  @Test
  void plainFlagDoesNotWakeTheSleeper() throws Exception {
    StubbornJob job = new StubbornJob(3, Duration.ofSeconds(1));
    Thread worker = Thread.ofPlatform().name("stubborn-flag").daemon().start(job);
    Await.until(() -> worker.getState() == Thread.State.TIMED_WAITING, WAIT);

    job.requestStop();

    // It sleeps on, although it was asked to stop.
    assertFalse(worker.join(Duration.ofMillis(300)));
    // Only when the sleep ends does it look at the flag, and then it stops early.
    assertTrue(worker.join(WAIT));
    assertEquals(1, job.chunksDone());
  }
}
