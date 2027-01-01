package concurrency.ex01_threads;

import concurrency.common.Log;
import concurrency.common.Simulate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prepares a breakfast, first one dish after another and then all dishes at once.
 *
 * <p>The problem: coffee, eggs and toast mostly consist of waiting, and one worker waits for them
 * in turn. The idea: give each dish its own thread, start them all, then join them all, which means
 * waiting until each has ended. One caller thread uses the kitchen; in the parallel version it
 * starts one {@code cook-<dish>} thread per dish. Guide: {@code docs/ex01_threads.md}.
 */
public final class BreakfastKitchen {

  // How long to wait for a cancelled cook to stop before giving up on it.
  private static final Duration STOP_GRACE = Duration.ofSeconds(1);

  /** One thing to prepare and how long it takes. */
  public record Dish(String name, Duration time) {}

  /** The work of preparing one dish. */
  @FunctionalInterface
  public interface Cook {
    /** Prepares {@code dish}; may block, and stops with an exception when interrupted. */
    void cook(Dish dish) throws InterruptedException;
  }

  /**
   * What came out of the kitchen: the dishes that are ready in menu order, the errors of the dishes
   * that failed by dish name, and the time it all took.
   */
  public record Breakfast(List<String> ready, Map<String, Throwable> failures, Duration elapsed) {}

  private final List<Dish> menu;
  private final Cook cook;
  private final Duration limit;

  /** Creates a kitchen that waits at most {@code limit} for its parallel cooks. */
  public BreakfastKitchen(List<Dish> menu, Cook cook, Duration limit) {
    this.menu = List.copyOf(menu);
    this.cook = cook;
    this.limit = limit;
  }

  /**
   * Creates the usual kitchen: coffee 300 ms, eggs 500 ms and toast 200 ms of simulated waiting.
   */
  public static BreakfastKitchen standard() {
    return new BreakfastKitchen(
        List.of(
            new Dish("coffee", Duration.ofMillis(300)),
            new Dish("eggs", Duration.ofMillis(500)),
            new Dish("toast", Duration.ofMillis(200))),
        dish -> Simulate.io(dish.time().toMillis()),
        Duration.ofSeconds(5));
  }

  /**
   * Prepares every dish on the calling thread, one after another. It blocks for the sum of the dish
   * times; the time limit does not apply. An exception from one dish ends the whole breakfast.
   *
   * @throws InterruptedException if the calling thread is interrupted while cooking
   */
  public Breakfast makeSequentially() throws InterruptedException {
    long start = System.nanoTime();
    List<String> ready = new ArrayList<>();
    for (Dish dish : menu) {
      // Nothing else happens until this dish is done: the next one cannot even begin.
      ready.add(prepare(dish));
    }
    return new Breakfast(List.copyOf(ready), Map.of(), since(start));
  }

  /**
   * Prepares every dish on its own thread and blocks until all threads have ended, for at most the
   * time limit plus one second per cook that has to be stopped. A dish whose thread threw is listed
   * under {@code failures}; the other dishes carry on.
   *
   * @throws InterruptedException if the calling thread is interrupted while waiting; the cooks are
   *     then interrupted too
   * @throws IllegalStateException if a cook is still working at the time limit
   */
  public Breakfast makeInParallel() throws InterruptedException {
    long start = System.nanoTime();

    // One slot per dish. Guarded by: each slot is written by one cook only, and read by the caller
    // only after it has joined that cook.
    String[] plates = new String[menu.size()];
    // Guarded by: the concurrent map, because two cooks may fail at the same moment.
    Map<String, Throwable> failures = new ConcurrentHashMap<>();
    List<Thread> cooks = new ArrayList<>();

    try {
      for (int i = 0; i < menu.size(); i++) {
        Dish dish = menu.get(i);
        int slot = i;
        // start() creates a new thread that runs the lambda while we go on to the next dish. The
        // name shows up in logs and thread dumps.
        Thread thread =
            Thread.ofPlatform()
                .name("cook-" + dish.name())
                // An exception that leaves a thread does not reach the caller. Without a handler
                // it is only printed; with one we can record it. It runs on the failing thread,
                // before that thread ends, so join() returns after the failure is recorded.
                .uncaughtExceptionHandler((failed, error) -> {
                  Log.line("failed: " + error.getMessage());
                  failures.put(dish.name(), error);
                })
                .start(() -> {
                  try {
                    plates[slot] = prepare(dish);
                  } catch (InterruptedException e) {
                    // A cook may give up like this on its own, so record it as a failure too.
                    failures.put(dish.name(), e);
                    // run() cannot throw this, so put the flag back and end the thread.
                    Thread.currentThread().interrupt();
                  }
                });
        cooks.add(thread);
      }
      joinAll(cooks);
    } finally {
      // On every way out, every cook is asked to stop: interrupting a finished thread does nothing.
      // A cook that ignores the request is still running after the grace time, and because it is
      // not a daemon it also keeps the JVM running.
      stop(cooks);
    }

    List<String> ready = new ArrayList<>();
    for (String plate : plates) {
      // Safe to read: join() returned for the writer, so we see what it wrote.
      if (plate != null) {
        ready.add(plate);
      }
    }
    return new Breakfast(List.copyOf(ready), Map.copyOf(failures), since(start));
  }

  /**
   * Starts a daemon thread that washes the dishes for {@code time}, and returns it without waiting.
   * The JVM does not wait for daemon threads: if the program ends first, the washing is cut off.
   * Interrupting the thread ends it early.
   */
  public static Thread startDishwasher(Duration time) {
    return Thread.ofPlatform()
        .name("dishwasher")
        // daemon(true) means: do not keep the program alive for this thread.
        .daemon(true)
        .start(() -> {
          try {
            Simulate.io(time.toMillis());
            Log.line("dishes are clean");
          } catch (InterruptedException e) {
            // Asked to stop; keep the flag and let the thread end.
            Thread.currentThread().interrupt();
          }
        });
  }

  // Blocks for the dish time, on whichever thread calls it.
  private String prepare(Dish dish) throws InterruptedException {
    Log.line("start " + dish.name());
    cook.cook(dish);
    Log.line(dish.name() + " is ready");
    return dish.name();
  }

  private void joinAll(List<Thread> cooks) throws InterruptedException {
    long deadline = System.nanoTime() + limit.toNanos();
    for (Thread thread : cooks) {
      // join() blocks until the thread ends. The limit is shared, so each join gets what is left.
      if (!thread.join(Duration.ofNanos(deadline - System.nanoTime()))) {
        throw new IllegalStateException(
            thread.getName() + " still working after " + limit.toMillis() + " ms");
      }
    }
  }

  private static void stop(List<Thread> cooks) {
    // Ask all of them first, so that they stop side by side.
    cooks.forEach(Thread::interrupt);
    try {
      for (Thread thread : cooks) {
        // A cook that ignores the request must not hang the caller, so this join has a limit.
        thread.join(STOP_GRACE);
      }
    } catch (InterruptedException e) {
      // Interrupted while cleaning up: stop waiting and keep the request for the caller.
      Thread.currentThread().interrupt();
    }
  }

  private static Duration since(long startNanos) {
    return Duration.ofNanos(System.nanoTime() - startNanos);
  }
}
