package concurrency.ex03_volatile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class FlagWorkerTest {

  private static final Duration LIMIT = Duration.ofSeconds(10);

  // Enough processor time for the JVM to have compiled the worker's loop.
  private static final long WARM_NANOS = Duration.ofMillis(300).toNanos();

  // Also ends when the worker is gone: a dead thread reports no processor time, and on a busy
  // machine the broken worker can reach its lifetime before it has had enough of it.
  private static void awaitWarm(Thread worker) throws InterruptedException {
    Await.until(
        () ->
            !worker.isAlive()
                || ManagementFactory.getThreadMXBean().getThreadCpuTime(worker.threadId())
                    >= WARM_NANOS,
        LIMIT);
  }

  @Test
  void volatileWorkerStopsAfterItsLoopIsCompiled() throws InterruptedException {
    VolatileFlagWorker worker = new VolatileFlagWorker();
    worker.start();
    try {
      awaitWarm(worker.thread());
    } finally {
      worker.requestStop();
    }

    assertTrue(worker.awaitStop(Duration.ofSeconds(5)), "volatile worker never saw the flag");
    assertTrue(worker.spins() > 0, "the loop should have run");
  }

  @Test
  void volatileWorkerRunsUntilAsked() throws InterruptedException {
    VolatileFlagWorker worker = new VolatileFlagWorker();
    worker.start();
    try {
      assertFalse(worker.awaitStop(Duration.ofMillis(100)), "stopped without being asked");
    } finally {
      worker.requestStop();
    }

    assertTrue(worker.awaitStop(LIMIT), "volatile worker never saw the flag");
  }

  // Whether the running loop sees a plain write is up to the JVM, so this asserts only that the
  // worker is gone in the end, by either route.
  @Test
  void brokenWorkerAlwaysEndsInTheEnd() throws InterruptedException {
    InvisibleFlagWorker worker = new InvisibleFlagWorker(Duration.ofSeconds(1));
    worker.start();
    awaitWarm(worker.thread());

    worker.requestStop();

    assertTrue(worker.awaitStop(LIMIT), "broken worker was left running");
  }

  @Test
  void brokenWorkerGivesUpWhenNobodyAsksItToStop() throws InterruptedException {
    InvisibleFlagWorker worker = new InvisibleFlagWorker(Duration.ofMillis(200));
    worker.start();

    assertTrue(worker.awaitStop(LIMIT), "broken worker ignored its lifetime");
    assertTrue(worker.gaveUp(), "ended without giving up");
    assertTrue(worker.spins() > 0, "the loop should have run");
  }

  // start() makes earlier writes visible to the new thread, so this outcome is certain.
  @Test
  void brokenWorkerSeesFlagSetBeforeItStarts() throws InterruptedException {
    InvisibleFlagWorker worker = new InvisibleFlagWorker(LIMIT);
    worker.requestStop();
    worker.start();

    assertTrue(worker.awaitStop(LIMIT), "broken worker did not end");
    assertFalse(worker.gaveUp(), "should have stopped because of the flag");
    assertEquals(0, worker.spins());
  }

  @Test
  void workersCannotKeepTheProgramAlive() {
    assertTrue(new VolatileFlagWorker().thread().isDaemon());
    assertTrue(new InvisibleFlagWorker(LIMIT).thread().isDaemon());
  }
}
