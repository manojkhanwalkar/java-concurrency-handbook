package concurrency.common;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs one task on several threads that all start at the same moment.
 *
 * <p>Threads started one after another often finish one after another, which hides races. Here each
 * new thread waits at a closed gate, and the gate opens only when all of them have arrived. The
 * calling thread waits for the workers, which are platform threads named {@code together-N}. See
 * "Common code" in {@code SPEC.md}.
 */
public final class Together {

  private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

  // How long to wait for cancelled workers to stop before giving up on them.
  private static final Duration STOP_GRACE = Duration.ofSeconds(1);

  /** The work each thread does. */
  @FunctionalInterface
  public interface Task {
    /** Runs the work of thread number {@code index}, counted from 0. */
    void run(int index) throws Exception;
  }

  private Together() {}

  /** Same as {@link #run(int, Duration, Task)} with a timeout of 10 seconds. */
  public static void run(int threads, Task task) throws Exception {
    run(threads, DEFAULT_TIMEOUT, task);
  }

  /**
   * Runs {@code task} on {@code threads} threads released together and blocks until all have
   * finished, for at most {@code timeout} plus one second to stop threads that are still running.
   *
   * <p>A worker still running at the timeout is interrupted. If it ignores that, it is left behind
   * as a daemon thread, which cannot keep the JVM alive. If the calling thread is interrupted, the
   * workers are interrupted too.
   *
   * @throws Exception the first exception or error a task threw
   * @throws TimeoutException if the tasks did not finish in time and none had failed
   * @throws InterruptedException if the calling thread is interrupted while waiting
   * @throws IllegalArgumentException if {@code threads} is less than 1
   */
  public static void run(int threads, Duration timeout, Task task) throws Exception {
    // Daemon: a worker that ignores interruption must not stop the program from exiting.
    run(threads, timeout, Thread.ofPlatform().name("together-", 0).daemon().factory(), task);
  }

  // The tests pass their own factory, to hold one worker back before it arrives.
  static void run(int threads, Duration timeout, ThreadFactory factory, Task task)
      throws Exception {
    if (threads < 1) {
      throw new IllegalArgumentException("threads must be at least 1: " + threads);
    }

    // ready: each worker reports that it is running. start: the gate. done: each worker has ended.
    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(threads);
    // Written by the workers, read by the caller. Guarded by: compare-and-set, so only the first
    // failure is kept.
    AtomicReference<Throwable> firstFailure = new AtomicReference<>();
    List<Thread> workers = new ArrayList<>();

    try {
      for (int i = 0; i < threads; i++) {
        int index = i;
        Runnable body =
            () -> {
              try {
                // Tell the caller we are here, then wait at the gate for everyone else.
                ready.countDown();
                start.await();
                task.run(index);
              } catch (Throwable t) {
                // An exception would otherwise die with this thread and the caller would think
                // all went well. Keep it for the caller to rethrow.
                firstFailure.compareAndSet(null, t);
              } finally {
                // Count down even after a failure, or the caller would wait for the timeout.
                done.countDown();
              }
            };
        Thread worker = factory.newThread(body);
        worker.start();
        workers.add(worker);
      }

      long deadline = System.nanoTime() + timeout.toNanos();
      // Wait until every worker is at, or about to reach, the gate.
      boolean allReady = ready.await(timeout.toNanos(), TimeUnit.NANOSECONDS);
      // Open the gate: all waiting workers are released by this one call. If some never arrived it
      // stays shut, and stop() interrupts the waiting ones.
      if (allReady) {
        start.countDown();
      }
      // Wait for the work, but only for what is left of the time.
      boolean finished = allReady && done.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);

      // Read the failure before cancelling, so that the InterruptedException we are about to cause
      // is not mistaken for a failure of the task.
      Throwable failure = firstFailure.get();
      if (!finished) {
        TimeoutException late =
            new TimeoutException("tasks still running after " + timeout.toMillis() + " ms");
        if (failure == null) {
          throw late;
        }
        // A task that failed often leaves the others waiting for it; the failure is the cause.
        failure.addSuppressed(late);
      }
      rethrow(failure);
    } finally {
      // On every path out, ask workers that are still running to stop and wait for them.
      stop(workers);
    }
  }

  private static void rethrow(Throwable failure) throws Exception {
    if (failure instanceof Exception exception) {
      throw exception;
    }
    if (failure != null) {
      throw (Error) failure;
    }
  }

  private static void stop(List<Thread> workers) {
    // Interrupt all of them first, so that they stop side by side rather than one at a time.
    workers.forEach(Thread::interrupt);
    long deadline = System.nanoTime() + STOP_GRACE.toNanos();
    try {
      for (Thread worker : workers) {
        // join() with a limit: a worker that ignores the interrupt must not hang the caller.
        worker.join(Duration.ofNanos(deadline - System.nanoTime()));
      }
    } catch (InterruptedException e) {
      // The caller was interrupted while we cleaned up. Stop waiting and keep the request.
      Thread.currentThread().interrupt();
    }
  }
}
