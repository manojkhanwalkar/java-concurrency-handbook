package concurrency.ex05_waitnotify;

import concurrency.common.Check;
import concurrency.common.Log;
import concurrency.common.Simulate;
import concurrency.common.Together;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs the kitchen of example 5 twice: first with slow waiters, so that cooks wait at a full hatch,
 * then with slow cooks, so that waiters wait at an empty one. Guide: {@code
 * docs/ex05_waitnotify.md}.
 */
public final class Demo {

  private static final int CAPACITY = 4;
  // Plates per service: more than the hatch holds, so that the fast side must wait.
  private static final int PLATES = 8;
  private static final int STAFF = 2;
  private static final long SLOW_MILLIS = 40;

  private Demo() {}

  /** Runs the demo. It takes under a second or so and exits with code 1 if a claim fails. */
  public static void main(String[] args) throws Exception {
    run(new Check()).finish();
  }

  // Apart from main, so that a test can run the demo without a path to System.exit.
  static Check run(Check check) throws Exception {
    service(check, "cook");
    service(check, "waiter");
    return check;
  }

  // Blocks the slow side until the fast side has had to wait, for at most the given time.
  static void awaitOtherSide(CountDownLatch fastSideWaits, long millis)
      throws InterruptedException {
    if (!fastSideWaits.await(millis, TimeUnit.MILLISECONDS)) {
      throw new IllegalStateException("nobody had to wait");
    }
  }

  // One service in which the side called fast ("cook" or "waiter") has to wait for the other.
  private static void service(Check check, String fast) throws Exception {
    // Opened by the first fast thread that has to wait. The slow side starts only then, so the wait
    // happens in every run, however the threads are scheduled.
    CountDownLatch fastSideWaits = new CountDownLatch(1);
    KitchenHatch<String> hatch =
        new KitchenHatch<>(
            CAPACITY,
            event -> {
              Log.line(event);
              if (event.contains("waits") && Thread.currentThread().getName().startsWith(fast)) {
                fastSideWaits.countDown();
              }
            });

    Log.line("--- slow " + (fast.equals("cook") ? "waiters" : "cooks") + " ---");
    // A set that is safe to add to from several threads; it shows plates served exactly once.
    var served = ConcurrentHashMap.<String>newKeySet();
    AtomicInteger takes = new AtomicInteger();

    // Threads 0 and 1 cook, threads 2 and 3 wait on tables. Together releases them at once and
    // waits for all of them, for at most 10 seconds.
    Together.run(
        2 * STAFF,
        index -> {
          boolean cooks = index < STAFF;
          String role = cooks ? "cook" : "waiter";
          int number = index % STAFF + 1;
          Thread.currentThread().setName(role + "-" + number);
          boolean slow = !role.equals(fast);
          if (slow) {
            awaitOtherSide(fastSideWaits, 5_000);
          }

          for (int i = 0; i < PLATES / STAFF; i++) {
            if (slow) {
              // Cooking or serving takes time; the other side catches up and has to wait.
              Simulate.io(SLOW_MILLIS);
            }
            if (cooks) {
              // May block until a waiter frees a place.
              hatch.put("plate " + number + "." + (i + 1));
            } else {
              // May block until a cook puts a plate down.
              served.add(hatch.take());
              takes.incrementAndGet();
            }
          }
        });

    check.that(
        "all " + PLATES + " plates were served once",
        served.size() == PLATES && takes.get() == PLATES && hatch.size() == 0);
    check.that("the fast side had to wait", fastSideWaits.getCount() == 0);
  }
}
