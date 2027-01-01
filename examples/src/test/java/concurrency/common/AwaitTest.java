package concurrency.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class AwaitTest {

  @Test
  void returnsAtOnceWhenTheConditionHolds() throws InterruptedException {
    AtomicInteger looks = new AtomicInteger();

    Await.until(() -> looks.incrementAndGet() > 0, Duration.ZERO);

    assertEquals(1, looks.get());
  }

  @Test
  void keepsLookingUntilTheConditionHolds() throws InterruptedException {
    AtomicInteger looks = new AtomicInteger();

    Await.until(() -> looks.incrementAndGet() == 5, Duration.ofSeconds(5));

    assertEquals(5, looks.get());
  }

  @Test
  void failsWithClearMessageAfterTheTimeout() {
    long start = System.nanoTime();

    AssertionError error =
        assertThrows(AssertionError.class, () -> Await.until(() -> false, Duration.ofMillis(20)));

    assertEquals("condition still false after 20 ms", error.getMessage());
    // Only the order of magnitude: a slow machine may overshoot, but not by a hundred times.
    assertTrue(System.nanoTime() - start < Duration.ofSeconds(2).toNanos());
  }

  @Test
  void stopsWhenInterrupted() {
    Thread.currentThread().interrupt();

    assertThrows(InterruptedException.class, () -> Await.until(() -> false, Duration.ofSeconds(5)));
  }
}
