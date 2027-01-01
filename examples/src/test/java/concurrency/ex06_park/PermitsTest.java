package concurrency.ex06_park;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class PermitsTest {

  // Long enough to tell "at once" from "waited" by order of magnitude.
  private static final Duration LIMIT = Duration.ofMillis(500);
  private static final Duration SHORT = LIMIT.dividedBy(2);

  @Test
  void parkWithoutAnUnparkWaits() throws InterruptedException {
    Permits.Parks parks = Permits.afterUnparks(0, LIMIT);

    assertTrue(parks.first().compareTo(SHORT) > 0, parks::toString);
  }

  @Test
  void earlyUnparkMakesTheNextParkReturnAtOnce() throws InterruptedException {
    Permits.Parks parks = Permits.afterUnparks(1, LIMIT);

    assertTrue(parks.first().compareTo(SHORT) < 0, parks::toString);
    assertTrue(parks.second().compareTo(SHORT) > 0, parks::toString);
  }

  @Test
  void twoEarlyUnparksStoreOnlyOnePermit() throws InterruptedException {
    Permits.Parks parks = Permits.afterUnparks(2, LIMIT);

    assertTrue(parks.first().compareTo(SHORT) < 0, parks::toString);
    assertTrue(parks.second().compareTo(SHORT) > 0, parks::toString);
  }

  @Test
  void leftoverPermitIsSpentBeforeMeasuring() throws InterruptedException {
    LockSupport.unpark(Thread.currentThread());

    Permits.Parks parks = Permits.afterUnparks(0, LIMIT);

    assertTrue(parks.first().compareTo(SHORT) > 0, parks::toString);
  }

  @Test
  void interruptedMeasurementThrows() {
    Thread.currentThread().interrupt();

    assertThrows(InterruptedException.class, () -> Permits.afterUnparks(0, LIMIT));
    assertEquals(false, Thread.currentThread().isInterrupted());
  }

  @Test
  void parkReturnsWithoutThrowingAndKeepsTheFlag() {
    Thread.currentThread().interrupt();
    long start = System.nanoTime();

    LockSupport.parkNanos(Duration.ofSeconds(5).toNanos());

    long waited = System.nanoTime() - start;
    assertTrue(Thread.interrupted(), "park cleared the flag");
    assertTrue(waited < Duration.ofSeconds(2).toNanos(), "park ignored the interrupt");
  }
}
