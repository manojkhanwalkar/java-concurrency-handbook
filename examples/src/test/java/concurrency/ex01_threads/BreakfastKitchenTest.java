package concurrency.ex01_threads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import concurrency.ex01_threads.BreakfastKitchen.Breakfast;
import concurrency.ex01_threads.BreakfastKitchen.Cook;
import concurrency.ex01_threads.BreakfastKitchen.Dish;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class BreakfastKitchenTest {

  private static final Duration WAIT = Duration.ofSeconds(5);

  private static final List<Dish> MENU =
      List.of(
          new Dish("coffee", Duration.ofSeconds(1)),
          new Dish("eggs", Duration.ofSeconds(1)),
          new Dish("toast", Duration.ofSeconds(1)));

  private static final Cook SLEEP = dish -> Thread.sleep(dish.time());

  @Test
  void parallelTakesAboutAsLongAsTheSlowestDish() throws Exception {
    Breakfast breakfast = new BreakfastKitchen(MENU, SLEEP, WAIT).makeInParallel();

    long millis = breakfast.elapsed().toMillis();
    // One second each: together about one second, one after another three.
    assertTrue(millis >= 1000 && millis < 2500, "took " + millis);
    assertEquals(List.of("coffee", "eggs", "toast"), breakfast.ready());
    assertEquals(Map.of(), breakfast.failures());
  }

  @Test
  void parallelCooksAreAllAtWorkAtOnceOnNamedThreads() throws Exception {
    // The barrier opens only if three threads are inside cook() at the same time.
    CyclicBarrier everyone = new CyclicBarrier(3);
    Set<String> names = ConcurrentHashMap.newKeySet();
    Cook meet =
        dish -> {
          names.add(Thread.currentThread().getName());
          try {
            everyone.await(5, TimeUnit.SECONDS);
          } catch (BrokenBarrierException | TimeoutException e) {
            throw new IllegalStateException("cooks never met", e);
          }
        };

    Breakfast breakfast = new BreakfastKitchen(MENU, meet, WAIT).makeInParallel();

    assertEquals(Map.of(), breakfast.failures());
    assertEquals(Set.of("cook-coffee", "cook-eggs", "cook-toast"), names);
  }

  @Test
  void sequentialRunsOnTheCallerAndTakesTheSum() throws Exception {
    Set<Thread> threads = ConcurrentHashMap.newKeySet();
    List<Dish> quick =
        List.of(new Dish("tea", Duration.ofMillis(100)), new Dish("jam", Duration.ofMillis(100)));
    Cook cook =
        dish -> {
          threads.add(Thread.currentThread());
          Thread.sleep(dish.time());
        };

    Breakfast breakfast = new BreakfastKitchen(quick, cook, WAIT).makeSequentially();

    assertEquals(Set.of(Thread.currentThread()), threads);
    assertTrue(breakfast.elapsed().toMillis() >= 200, breakfast.elapsed().toString());
    assertEquals(List.of("tea", "jam"), breakfast.ready());
  }

  @Test
  void exceptionReachesTheHandlerAndTheOtherCooksCarryOn() throws Exception {
    CountDownLatch eggsFailed = new CountDownLatch(1);
    Cook cook =
        dish -> {
          if (dish.name().equals("eggs")) {
            eggsFailed.countDown();
            throw new IllegalStateException("no eggs left");
          }
          // The others are still working when the eggs fail.
          assertTrue(eggsFailed.await(5, TimeUnit.SECONDS));
        };

    Breakfast breakfast = new BreakfastKitchen(MENU, cook, WAIT).makeInParallel();

    assertEquals(List.of("coffee", "toast"), breakfast.ready());
    assertEquals(Set.of("eggs"), breakfast.failures().keySet());
    assertEquals("no eggs left", breakfast.failures().get("eggs").getMessage());
  }

  @Test
  void cookThatThrowsInterruptedIsListedUnderFailures() throws Exception {
    Cook givesUp =
        dish -> {
          if (dish.name().equals("eggs")) {
            throw new InterruptedException("gave up");
          }
        };

    Breakfast breakfast = new BreakfastKitchen(MENU, givesUp, WAIT).makeInParallel();

    assertEquals(List.of("coffee", "toast"), breakfast.ready());
    assertEquals(Set.of("eggs"), breakfast.failures().keySet());
  }

  // Each join waits less than the limit, but the two waits add up to more than it.
  @Test
  void timeLimitIsSharedByAllTheCooks() {
    List<Dish> staggered =
        List.of(
            new Dish("first", Duration.ofMillis(700)), new Dish("second", Duration.ofMillis(1400)));
    BreakfastKitchen kitchen = new BreakfastKitchen(staggered, SLEEP, Duration.ofSeconds(1));

    IllegalStateException late = assertThrows(IllegalStateException.class, kitchen::makeInParallel);

    assertTrue(late.getMessage().startsWith("cook-second still working"), late.getMessage());
  }

  @Test
  void slowCookIsInterruptedAtTheTimeLimit() throws Exception {
    AtomicReference<Thread> cookThread = new AtomicReference<>();
    Cook stuck =
        dish -> {
          cookThread.set(Thread.currentThread());
          Thread.sleep(Duration.ofSeconds(60));
        };
    BreakfastKitchen kitchen =
        new BreakfastKitchen(List.of(MENU.get(0)), stuck, Duration.ofMillis(200));

    IllegalStateException late = assertThrows(IllegalStateException.class, kitchen::makeInParallel);

    assertTrue(late.getMessage().startsWith("cook-coffee still working"), late.getMessage());
    assertFalse(cookThread.get().isAlive());
  }

  @Test
  void interruptingTheCallerStopsTheCooks() throws Exception {
    CountDownLatch cooking = new CountDownLatch(3);
    AtomicReference<Throwable> seen = new AtomicReference<>();
    Set<Thread> cooks = ConcurrentHashMap.newKeySet();
    Cook stuck =
        dish -> {
          cooks.add(Thread.currentThread());
          cooking.countDown();
          Thread.sleep(Duration.ofSeconds(60));
        };
    Thread caller =
        Thread.ofPlatform()
            .name("interrupted-caller")
            .daemon()
            .start(() -> {
              try {
                new BreakfastKitchen(MENU, stuck, Duration.ofSeconds(30)).makeInParallel();
              } catch (Throwable t) {
                seen.set(t);
              }
            });

    assertTrue(cooking.await(5, TimeUnit.SECONDS));
    caller.interrupt();

    assertTrue(caller.join(WAIT), "the caller did not return");
    assertTrue(seen.get() instanceof InterruptedException, String.valueOf(seen.get()));
    assertTrue(cooks.stream().noneMatch(Thread::isAlive));
  }

  @Test
  void interruptDuringCleanupIsKeptForTheCaller() throws Exception {
    // A cook that ignores the request keeps the caller waiting in the cleanup join.
    CountDownLatch release = new CountDownLatch(1);
    AtomicBoolean ignored = new AtomicBoolean();
    AtomicBoolean flagKept = new AtomicBoolean();
    Cook deaf =
        dish -> {
          while (release.getCount() > 0) {
            try {
              assertTrue(release.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
              ignored.set(true);
            }
          }
        };
    Thread caller =
        Thread.ofPlatform()
            .name("cleanup-caller")
            .daemon()
            .start(() -> {
              try {
                new BreakfastKitchen(List.of(MENU.get(0)), deaf, Duration.ofMillis(50))
                    .makeInParallel();
              } catch (IllegalStateException e) {
                flagKept.set(Thread.currentThread().isInterrupted());
              } catch (InterruptedException e) {
                // Not expected: flagKept stays false and the assertion below fails.
              }
            });

    try {
      // The cook has been told to stop, so the caller is now in, or entering, the cleanup join.
      Await.until(ignored::get, WAIT);
      caller.interrupt();
      assertTrue(caller.join(WAIT), "the caller did not return");
      assertTrue(flagKept.get());
    } finally {
      release.countDown();
    }
  }

  @Test
  void dishwasherIsDaemonAndStopsWhenAsked() throws Exception {
    Thread dishwasher = BreakfastKitchen.startDishwasher(Duration.ofSeconds(60));

    assertTrue(dishwasher.isDaemon());
    assertEquals("dishwasher", dishwasher.getName());
    assertFalse(dishwasher.join(Duration.ofMillis(50)));
    dishwasher.interrupt();
    assertTrue(dishwasher.join(WAIT));
  }

  @Test
  void dishwasherFinishesWhenSomebodyWaits() throws Exception {
    assertTrue(BreakfastKitchen.startDishwasher(Duration.ofMillis(10)).join(WAIT));
  }

  @Test
  void standardKitchenServesThreeDishes() throws Exception {
    assertEquals(
        List.of("coffee", "eggs", "toast"), BreakfastKitchen.standard().makeInParallel().ready());
  }
}
