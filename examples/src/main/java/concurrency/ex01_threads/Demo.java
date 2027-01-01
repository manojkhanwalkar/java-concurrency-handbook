package concurrency.ex01_threads;

import concurrency.common.Await;
import concurrency.common.Check;
import concurrency.common.Log;
import concurrency.ex01_threads.BreakfastKitchen.Breakfast;
import concurrency.ex01_threads.BreakfastKitchen.Dish;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tells the breakfast story on the console, on the main thread and the threads it starts. Guide:
 * {@code docs/ex01_threads.md}.
 */
public final class Demo {

  private static final Duration WAIT = Duration.ofSeconds(5);

  private Demo() {}

  /** Runs the story; blocks for about two seconds and exits 1 if a claim fails. */
  public static void main(String[] args) throws InterruptedException {
    Check check = new Check();
    tellStory(check);
    // Every thread that records claims has ended, so the totals are complete.
    check.finish();
  }

  // Returns the dishwasher, which is still running, so that a test can stop it.
  static Thread tellStory(Check check) throws InterruptedException {
    BreakfastKitchen kitchen = BreakfastKitchen.standard();

    // Scenario 1 proves that one thread takes the sum of the times.
    Log.line("--- one after another ---");
    Breakfast slow = kitchen.makeSequentially();
    Log.line("took " + slow.elapsed().toMillis() + " ms");
    check.that("one after another takes at least 1000 ms", slow.elapsed().toMillis() >= 1000);

    // Scenario 2 proves that threads wait at the same time.
    Log.line("--- one thread per dish ---");
    Breakfast fast = kitchen.makeInParallel();
    Log.line("took " + fast.elapsed().toMillis() + " ms");
    check.that("in parallel takes less than 900 ms", fast.elapsed().toMillis() < 900);
    check.that("all three dishes are ready", fast.ready().size() == 3);

    showRunIsNotStart(check);
    showThreadStates(check);
    showFailingCook(check);
    return showDaemon(check);
  }

  // Proves that run() is an ordinary method call: the work stays on the caller's thread.
  @SuppressWarnings("DoNotCall") // Reason: calling run() is the mistake this scenario shows.
  private static void showRunIsNotStart(Check check) {
    Log.line("--- run() is not start() ---");
    // Records which thread ran the lambda. Only the main thread touches it here.
    AtomicReference<String> ranOn = new AtomicReference<>();
    Thread thread =
        Thread.ofPlatform()
            .name("never-started")
            .unstarted(() -> {
              ranOn.set(Thread.currentThread().getName());
              Log.line("frying an egg");
            });
    // BUG: run() starts no thread. It blocks the caller until the lambda returns.
    thread.run();
    check.that("run() ran on the caller", Thread.currentThread().getName().equals(ranOn.get()));
    check.that("the thread is still NEW", thread.getState() == Thread.State.NEW);
  }

  // Proves which states one thread passes through.
  private static void showThreadStates(Check check) throws InterruptedException {
    Log.line("--- thread states ---");
    // The toaster waits here until the main thread has looked at it.
    CountDownLatch bell = new CountDownLatch(1);
    Thread toaster =
        Thread.ofPlatform()
            .name("toaster")
            .unstarted(() -> {
              try {
                // A wait with a limit shows as TIMED_WAITING.
                if (!bell.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                  Log.line("nobody rang");
                }
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
            });
    List<Thread.State> seen = new ArrayList<>();
    seen.add(toaster.getState());
    toaster.start();
    // start() returns at once, so poll until the new thread has reached its wait.
    Await.until(() -> toaster.getState() == Thread.State.TIMED_WAITING, WAIT);
    seen.add(toaster.getState());
    // Release the toaster, then wait until it has ended.
    bell.countDown();
    boolean ended = toaster.join(WAIT);
    seen.add(toaster.getState());
    Log.line("toaster went through " + seen);
    check.that(
        "the states were NEW, TIMED_WAITING, TERMINATED",
        ended
            && seen.equals(
                List.of(Thread.State.NEW, Thread.State.TIMED_WAITING, Thread.State.TERMINATED)));
  }

  // Proves that one failing thread does not stop the others.
  private static void showFailingCook(Check check) throws InterruptedException {
    Log.line("--- one cook fails ---");
    BreakfastKitchen kitchen =
        new BreakfastKitchen(
            List.of(
                new Dish("coffee", Duration.ofMillis(100)),
                new Dish("eggs", Duration.ofMillis(100))),
            dish -> {
              if (dish.name().equals("eggs")) {
                throw new IllegalStateException("no eggs left");
              }
            },
            WAIT);
    Breakfast breakfast = kitchen.makeInParallel();
    check.that("the handler saw the eggs fail", breakfast.failures().containsKey("eggs"));
    check.that("the coffee was still made", breakfast.ready().equals(List.of("coffee")));
  }

  // Proves that nobody waits for a daemon thread unless the code does.
  private static Thread showDaemon(Check check) throws InterruptedException {
    Log.line("--- daemon thread ---");
    Thread dishwasher = BreakfastKitchen.startDishwasher(Duration.ofSeconds(2));
    // Wait only briefly: the washing takes far longer than this.
    boolean finished = dishwasher.join(Duration.ofMillis(50));
    check.that("the dishwasher is a daemon", dishwasher.isDaemon());
    check.that("the dishes are not done yet", !finished);
    Log.line("main ends now, and the JVM will not wait for the dishwasher");
    return dishwasher;
  }
}
