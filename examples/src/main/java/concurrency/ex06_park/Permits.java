package concurrency.ex06_park;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;

/**
 * Measures what {@code park} does after {@code unpark}, to show how the permit behaves.
 *
 * <p>The problem: a wake-up can be sent before the sleeper is asleep. The idea: {@code unpark}
 * gives the thread a permit, and the next {@code park} spends it. There is at most one permit,
 * however many times {@code unpark} is called. Everything runs on the calling thread. Guide: {@code
 * docs/ex06_park.md}.
 */
public final class Permits {

  // How often to measure again if the second park returned early for no reason.
  private static final int ATTEMPTS = 3;

  /**
   * How long two parks in a row took.
   *
   * @param first the time the first park took
   * @param second the time the second park took
   */
  public record Parks(Duration first, Duration second) {}

  private Permits() {}

  /**
   * Unparks the calling thread {@code unparks} times and then parks it twice, each park for at most
   * {@code limit}. It blocks for up to twice the limit per attempt. Because park may return early
   * for no reason, it measures up to three times until the second park has waited half the limit.
   *
   * @throws InterruptedException if the thread is interrupted; park would return at once for ever
   */
  public static Parks afterUnparks(int unparks, Duration limit) throws InterruptedException {
    Parks parks = measure(unparks, limit);
    for (int i = 1; i < ATTEMPTS && parks.second().compareTo(limit.dividedBy(2)) < 0; i++) {
      parks = measure(unparks, limit);
    }
    return parks;
  }

  private static Parks measure(int unparks, Duration limit) throws InterruptedException {
    // Spend a permit that may be left over, so that we start from none. It waits 1 ns at most.
    LockSupport.parkNanos(1);
    // Nobody is parked yet: the permit is stored. A second unpark finds one there and adds nothing.
    for (int i = 0; i < unparks; i++) {
      LockSupport.unpark(Thread.currentThread());
    }
    // The first park spends the stored permit, if there is one.
    Duration first = timedPark(limit);
    // The second finds none, so it waits for the whole limit.
    Duration second = timedPark(limit);
    return new Parks(first, second);
  }

  private static Duration timedPark(Duration limit) throws InterruptedException {
    long start = System.nanoTime();
    // Sleep until unparked, interrupted or out of time. It never says which.
    LockSupport.parkNanos(limit.toNanos());
    Duration taken = Duration.ofNanos(System.nanoTime() - start);
    // An interrupt also ends a park. Report it, so that it is not read as a permit.
    if (Thread.interrupted()) {
      throw new InterruptedException("interrupted while measuring a park");
    }
    return taken;
  }
}
