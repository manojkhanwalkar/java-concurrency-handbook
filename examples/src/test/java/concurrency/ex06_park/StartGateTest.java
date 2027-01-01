package concurrency.ex06_park;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class StartGateTest {

  private static final Duration WAIT = Duration.ofSeconds(5);
  private static final int ROUNDS = 3_000;
  private static final int RUNNERS = 4;

  // What await did: "passed" or "interrupted", and the flag afterwards.
  private static Thread runner(StartGate gate, AtomicReference<String> result) {
    return Thread.ofPlatform()
        .name("runner")
        .daemon()
        .start(() -> {
          try {
            gate.await();
            result.set("passed, flag " + Thread.currentThread().isInterrupted());
          } catch (InterruptedException e) {
            result.set("interrupted, flag " + Thread.currentThread().isInterrupted());
          }
        });
  }

  @Test
  void waitersStayUntilTheGateOpens() throws Exception {
    StartGate gate = new StartGate();
    List<Thread> runners = new ArrayList<>();
    List<AtomicReference<String>> results = new ArrayList<>();
    for (int i = 0; i < RUNNERS; i++) {
      results.add(new AtomicReference<>());
      runners.add(runner(gate, results.get(i)));
    }
    Await.until(() -> runners.stream().allMatch(t -> t.getState() == Thread.State.WAITING), WAIT);
    assertEquals(RUNNERS, gate.waiting());
    // The gate is what a thread dump shows each runner to be waiting for.
    assertTrue(runners.stream().allMatch(t -> LockSupport.getBlocker(t) == gate));

    gate.open();

    for (int i = 0; i < RUNNERS; i++) {
      assertTrue(runners.get(i).join(WAIT), "a runner was left waiting");
      assertEquals("passed, flag false", results.get(i).get());
    }
    assertEquals(0, gate.waiting());
  }

  // The gate opens after the runner has checked the flag and before it parks. The runner is
  // already registered, so open() gives it a permit and the park returns at once.
  @Test
  void openingBetweenTheCheckAndTheParkIsNotLost() throws Exception {
    AtomicReference<StartGate> gate = new AtomicReference<>();
    gate.set(
        new StartGate(() -> {
          Thread opener = Thread.ofPlatform().daemon().start(() -> gate.get().open());
          try {
            assertTrue(opener.join(WAIT));
          } catch (InterruptedException e) {
            throw new AssertionError(e);
          }
        }));
    AtomicReference<String> result = new AtomicReference<>();

    Thread runner = runner(gate.get(), result);

    assertTrue(runner.join(WAIT), "the wake-up was lost");
    assertEquals("passed, flag false", result.get());
  }

  // An unpark that is not from open() wakes the runner, which must check and park again.
  @Test
  void strayUnparkDoesNotLetRunnersThrough() throws Exception {
    AtomicInteger parks = new AtomicInteger();
    StartGate gate = new StartGate(parks::incrementAndGet);
    AtomicReference<String> result = new AtomicReference<>();
    Thread runner = runner(gate, result);
    Await.until(() -> parks.get() >= 1 && runner.getState() == Thread.State.WAITING, WAIT);
    int before = parks.get();

    LockSupport.unpark(runner);

    Await.until(() -> parks.get() > before || !runner.isAlive(), WAIT);
    assertTrue(runner.isAlive(), "the runner went through a closed gate");
    assertEquals(1, gate.waiting());
    gate.open();
    assertTrue(runner.join(WAIT));
  }

  @Test
  void interruptedWaiterThrowsAndLeavesTheQueue() throws Exception {
    StartGate gate = new StartGate();
    AtomicReference<String> result = new AtomicReference<>();
    Thread runner = runner(gate, result);
    Await.until(() -> runner.getState() == Thread.State.WAITING, WAIT);

    runner.interrupt();

    assertTrue(runner.join(WAIT), "the interrupt was ignored");
    assertEquals("interrupted, flag false", result.get());
    assertEquals(0, gate.waiting());
  }

  @Test
  void openGateLetsInterruptedRunnersThroughWithTheFlagStillSet() throws Exception {
    StartGate gate = new StartGate();
    gate.open();
    Thread.currentThread().interrupt();

    gate.await();

    // interrupted() also clears the flag, so that it does not leak into the next test.
    assertTrue(Thread.interrupted(), "the flag was cleared");
    assertEquals(0, gate.waiting());
  }

  // Runner and opener are released together, so the opening lands at different points of await.
  @Test
  void racingAwaitAgainstOpenNeverLeavesRunnersWaiting() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      StartGate gate = new StartGate();
      CountDownLatch running = new CountDownLatch(1);
      Thread runner =
          Thread.ofPlatform()
              .name("racer")
              .daemon()
              .start(() -> {
                running.countDown();
                try {
                  gate.await();
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
              });
      assertTrue(running.await(5, TimeUnit.SECONDS));

      gate.open();

      int number = round;
      assertTrue(runner.join(WAIT), () -> "runner left waiting in round " + number);
      assertFalse(gate.waiting() > 0, () -> "still registered after round " + number);
    }
  }
}
