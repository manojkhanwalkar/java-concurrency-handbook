package concurrency.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class TogetherTest {

  private static final Duration SHORT = Duration.ofMillis(200);

  @Test
  void runsEveryIndexOnceWithAllThreadsAliveAtTheSameTime() throws Exception {
    int threads = 8;
    // The barrier opens only if all eight tasks are running at once.
    CyclicBarrier allHere = new CyclicBarrier(threads);
    AtomicIntegerArray runs = new AtomicIntegerArray(threads);
    List<String> names = new CopyOnWriteArrayList<>();

    Together.run(
        threads,
        index -> {
          allHere.await(5, TimeUnit.SECONDS);
          runs.incrementAndGet(index);
          names.add(Thread.currentThread().getName());
        });

    for (int i = 0; i < threads; i++) {
      assertEquals(1, runs.get(i));
      assertTrue(names.contains("together-" + i), names.toString());
    }
  }

  @Test
  void releasesNoTaskBeforeEveryThreadHasStarted() throws Exception {
    int threads = 32;
    AtomicInteger fewestSeen = new AtomicInteger(Integer.MAX_VALUE);
    CyclicBarrier allCounted = new CyclicBarrier(threads);

    // Each task counts the workers that exist as soon as it is released.
    Together.run(
        threads,
        index -> {
          long alive =
              Thread.getAllStackTraces().keySet().stream()
                  .filter(thread -> thread.getName().startsWith("together-"))
                  .count();
          fewestSeen.accumulateAndGet((int) alive, Math::min);
          // Nobody may finish before the others have counted, or they would count too few.
          allCounted.await(5, TimeUnit.SECONDS);
        });

    assertTrue(fewestSeen.get() >= threads, "a task ran early: " + fewestSeen.get());
  }

  @Test
  void rethrowsTheExceptionOfTask() {
    IOException boom = new IOException("boom");

    Exception thrown =
        assertThrows(
            IOException.class,
            () ->
                Together.run(
                    4,
                    index -> {
                      if (index == 2) {
                        throw boom;
                      }
                    }));

    assertSame(boom, thrown);
  }

  @Test
  void rethrowsErrors() {
    AssertionError boom = new AssertionError("boom");

    AssertionError thrown =
        assertThrows(
            AssertionError.class,
            () ->
                Together.run(
                    1,
                    index -> {
                      throw boom;
                    }));

    assertSame(boom, thrown);
  }

  @Test
  void keepsTheFirstOfTwoFailures() {
    AtomicReference<Thread> first = new AtomicReference<>();
    CountDownLatch published = new CountDownLatch(1);

    Exception thrown =
        assertThrows(
            IOException.class,
            () ->
                Together.run(
                    2,
                    index -> {
                      if (index == 0) {
                        first.set(Thread.currentThread());
                        published.countDown();
                        throw new IOException("first");
                      }
                      // Fail only after the first thread has ended, so the order is certain.
                      assertTrue(published.await(5, TimeUnit.SECONDS));
                      assertTrue(first.get().join(Duration.ofSeconds(5)));
                      throw new IllegalStateException("second");
                    }));

    assertEquals("first", thrown.getMessage());
  }

  @Test
  void timesOutAndStopsTheWorkers() {
    CountDownLatch never = new CountDownLatch(1);
    List<Thread> workers = new CopyOnWriteArrayList<>();

    assertThrows(
        TimeoutException.class,
        () ->
            Together.run(
                3,
                SHORT,
                index -> {
                  workers.add(Thread.currentThread());
                  never.await();
                }));

    assertEquals(3, workers.size());
    assertArrayEquals(
        new boolean[] {false, false, false},
        new boolean[] {
          workers.get(0).isAlive(), workers.get(1).isAlive(), workers.get(2).isAlive()
        });
  }

  @Test
  void reportsTheFailureThatLeftOthersWaiting() {
    CountDownLatch never = new CountDownLatch(1);

    IOException thrown =
        assertThrows(
            IOException.class,
            () ->
                Together.run(
                    2,
                    SHORT,
                    index -> {
                      if (index == 0) {
                        throw new IOException("cause");
                      }
                      never.await();
                    }));

    assertEquals("cause", thrown.getMessage());
    assertEquals(TimeoutException.class, thrown.getSuppressed()[0].getClass());
  }

  @Test
  void returnsEvenWhenTaskIgnoresInterruption() {
    AtomicBoolean release = new AtomicBoolean();
    AtomicReference<Thread> stubborn = new AtomicReference<>();

    try {
      assertThrows(
          TimeoutException.class,
          () ->
              Together.run(
                  1,
                  SHORT,
                  index -> {
                    stubborn.set(Thread.currentThread());
                    while (!release.get()) {
                      Thread.onSpinWait();
                    }
                  }));
      assertTrue(stubborn.get().isAlive());
      assertTrue(stubborn.get().isDaemon());
    } finally {
      // Let the thread go, so that the test leaves nothing running.
      release.set(true);
    }
  }

  @Test
  void passesOnInterruptionOfTheCaller() {
    CountDownLatch never = new CountDownLatch(1);
    Thread.currentThread().interrupt();

    assertThrows(InterruptedException.class, () -> Together.run(2, index -> never.await()));

    assertFalse(Thread.currentThread().isInterrupted());
  }

  @Test
  void keepsTheInterruptFlagIfInterruptedWhileCleaningUp() {
    AtomicBoolean release = new AtomicBoolean();
    Thread caller = Thread.currentThread();

    try {
      // The worker ignores the first interrupt, then interrupts the caller, which by then is
      // waiting for it to stop.
      assertThrows(
          TimeoutException.class,
          () ->
              Together.run(
                  1,
                  SHORT,
                  index -> {
                    while (!Thread.currentThread().isInterrupted()) {
                      Thread.onSpinWait();
                    }
                    caller.interrupt();
                    while (!release.get()) {
                      Thread.onSpinWait();
                    }
                  }));
      // interrupted() reads and clears the flag, so later tests are not affected.
      assertTrue(Thread.interrupted());
    } finally {
      release.set(true);
    }
  }

  @Test
  void needsAtLeastOneThread() {
    assertThrows(IllegalArgumentException.class, () -> Together.run(0, index -> {}));
  }
}
