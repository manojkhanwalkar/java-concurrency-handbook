package concurrency.ex06_park;

import concurrency.common.Await;
import concurrency.common.Check;
import concurrency.common.Log;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Runs the scenarios of example 6: the permit behind park and unpark, a park that is interrupted,
 * and runners waiting at a start gate. Guide: {@code docs/ex06_park.md}.
 */
public final class Demo {

  private static final Duration LIMIT = Duration.ofMillis(200);
  private static final Duration PATIENCE = Duration.ofSeconds(5);
  private static final int RUNNERS = 3;

  private Demo() {}

  /** Runs the demo. It takes about a second and exits with code 1 if a claim fails. */
  public static void main(String[] args) throws InterruptedException {
    Check check = new Check();
    run(check);
    check.finish();
  }

  /** Runs the three scenarios. Apart from main, so a test can run it without System.exit. */
  static void run(Check check) throws InterruptedException {
    permit(check);
    interruptedPark(check);
    startingLine(check);
  }

  /** Sends the wake-up while nobody is asleep, and shows that at most one permit is stored. */
  private static void permit(Check check) throws InterruptedException {
    Permits.Parks once = Permits.afterUnparks(1, LIMIT);
    Log.line("one unpark, then park: waited " + once.first().toMillis() + " ms");
    check.that("an early unpark is remembered", once.first().compareTo(half()) < 0);

    Permits.Parks twice = Permits.afterUnparks(2, LIMIT);
    Log.line("two unparks, then park: waited " + twice.first().toMillis() + " ms");
    Log.line("two unparks, park again: waited " + twice.second().toMillis() + " ms");
    check.that("two unparks store only one permit", twice.second().compareTo(half()) >= 0);
  }

  private static Duration half() {
    return LIMIT.dividedBy(2);
  }

  private static void interruptedPark(Check check) {
    // Interrupt ourselves first, so that the park finds the request waiting.
    Thread.currentThread().interrupt();
    long start = System.nanoTime();
    // Returns at once and throws nothing; the flag stays set.
    LockSupport.parkNanos(PATIENCE.toNanos());
    long waited = (System.nanoTime() - start) / 1_000_000;
    // interrupted() reads and clears the flag, so that the rest of the demo is not affected.
    boolean flag = Thread.interrupted();
    Log.line("park while interrupted: returned after " + waited + " ms, flag still set: " + flag);
    check.that("park returns without throwing when interrupted", flag);
  }

  /**
   * Parks runners at a closed gate, withdraws one by interrupting it, opens the gate and sends a
   * late runner through. Every wait has a limit.
   */
  private static void startingLine(Check check) throws InterruptedException {
    StartGate gate = new StartGate();
    // Written by the runners, read by the starter. Guarded by: atomic updates.
    AtomicInteger away = new AtomicInteger();
    AtomicBoolean scratched = new AtomicBoolean();
    List<Thread> runners = new ArrayList<>();
    try {
      for (int number = 1; number <= RUNNERS; number++) {
        runners.add(runner("runner-" + number, gate, away, scratched));
      }
      Thread withdrawn = runner("runner-" + (RUNNERS + 1), gate, away, scratched);
      runners.add(withdrawn);
      // Wait until every runner is parked: that is the state the gate is for.
      Await.until(
          () -> runners.stream().allMatch(t -> t.getState() == Thread.State.WAITING), PATIENCE);
      Log.line("starter: " + gate.waiting() + " runners are waiting at the gate");
      check.that("nobody starts while the gate is closed", away.get() == 0);

      // Withdraw one runner. The interrupt ends its park, and the gate turns it into an exception.
      withdrawn.interrupt();
      // join() with a limit: a runner that ignores the interrupt must not hang the demo.
      check.that("the withdrawn runner left", withdrawn.join(PATIENCE) && scratched.get());

      Log.line("starter: go!");
      // Sets the flag first, then unparks every runner still in the queue.
      gate.open();
      for (Thread t : runners) {
        t.join(PATIENCE);
      }
      check.that("all other runners started", away.get() == RUNNERS);

      // A late runner finds the gate open and never parks.
      Thread late = runner("late", gate, away, scratched);
      runners.add(late);
      check.that("a late runner passes the open gate", late.join(PATIENCE));
      check.that("nobody is left registered at the gate", gate.waiting() == 0);
    } finally {
      // On every path out, ask anyone still waiting to leave. They are daemons as well.
      runners.forEach(Thread::interrupt);
    }
  }

  /**
   * Starts a daemon thread that waits at the gate. It counts itself in {@code away} when it gets
   * through, or sets {@code scratched} if it is interrupted first.
   */
  private static Thread runner(
      String name, StartGate gate, AtomicInteger away, AtomicBoolean scratched) {
    return Thread.ofPlatform()
        .name(name)
        .daemon()
        .start(() -> {
          try {
            Log.line("at the gate");
            // Parks here until the starter opens the gate, or until interrupted.
            gate.await();
            away.incrementAndGet();
            Log.line("off!");
          } catch (InterruptedException e) {
            scratched.set(true);
            Log.line("withdrawn");
            // Keep the request for whoever owns the thread.
            Thread.currentThread().interrupt();
          }
        });
  }
}
