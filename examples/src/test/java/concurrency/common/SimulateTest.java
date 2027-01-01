package concurrency.common;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;

@Timeout(10)
class SimulateTest {

  @Test
  void ioTakesAtLeastTheRequestedTime() throws InterruptedException {
    long start = System.nanoTime();
    Simulate.io(30);

    assertTrue(System.nanoTime() - start >= Duration.ofMillis(30).toNanos());
  }

  @Test
  void cpuTakesAtLeastTheRequestedTime() throws InterruptedException {
    long start = System.nanoTime();
    Simulate.cpu(30);

    assertTrue(System.nanoTime() - start >= Duration.ofMillis(30).toNanos());
  }

  @Test
  void ioStopsWhenInterrupted() {
    assertStopsWhenInterrupted(() -> Simulate.io(60_000));
  }

  @Test
  void cpuStopsWhenInterrupted() {
    assertStopsWhenInterrupted(() -> Simulate.cpu(60_000));
  }

  @Test
  void cpuStopsWhenInterruptedByAnotherThread() throws InterruptedException {
    CountDownLatch running = new CountDownLatch(1);
    AtomicBoolean stopped = new AtomicBoolean();
    Thread worker =
        Thread.ofPlatform()
            .name("cpu-worker")
            .start(() -> {
              running.countDown();
              try {
                Simulate.cpu(60_000);
              } catch (InterruptedException e) {
                stopped.set(true);
              }
            });
    assertTrue(running.await(5, TimeUnit.SECONDS));

    worker.interrupt();

    assertTrue(worker.join(Duration.ofSeconds(5)));
    assertTrue(stopped.get());
  }

  @Test
  void zeroTimeIsAccepted() {
    assertDoesNotThrow(() -> Simulate.io(0));
    assertDoesNotThrow(() -> Simulate.cpu(0));
  }

  @Test
  void negativeTimesAreRejected() {
    assertThrows(IllegalArgumentException.class, () -> Simulate.io(-1));
    assertThrows(IllegalArgumentException.class, () -> Simulate.cpu(-1));
  }

  // The flag is set before the call, so the result does not depend on timing.
  private static void assertStopsWhenInterrupted(Executable work) {
    Thread.currentThread().interrupt();

    assertThrows(InterruptedException.class, work);
    // The exception consumed the request, as Thread.sleep does.
    assertFalse(Thread.currentThread().isInterrupted());
  }
}
