package concurrency.ex06_park;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;

/**
 * A gate that runners wait at until the starter opens it. It opens once and stays open.
 *
 * <p>The problem: many threads must stand still until one event happens. The idea: each waiting
 * thread writes its name in a queue and parks; the opener sets a flag and unparks everyone in the
 * queue. Runner threads call {@link #await}; any thread, usually the starter, calls {@link #open}.
 * It is a teaching version; real code uses a {@code CountDownLatch}. Guide: {@code
 * docs/ex06_park.md}.
 */
public final class StartGate {

  // Written by the opener, read by every waiter. Guarded by: volatile.
  private volatile boolean open;

  // The parked, or about to park, threads. Guarded by: the queue itself, which is thread-safe.
  private final Queue<Thread> waiters = new ConcurrentLinkedQueue<>();

  // Runs on the waiting thread just before each park. Only tests set it, to act at that instant.
  private final Runnable beforePark;

  /** Creates a closed gate. */
  public StartGate() {
    this(() -> {});
  }

  /** Creates a closed gate that runs {@code beforePark} just before each park; for tests. */
  StartGate(Runnable beforePark) {
    this.beforePark = beforePark;
  }

  /**
   * Blocks until the gate is open, without a time limit. If the gate is already open it returns at
   * once, even if the thread is interrupted, and leaves the interrupt flag as it was.
   *
   * @throws InterruptedException if the thread is interrupted while the gate is closed; the
   *     interrupt flag is then clear
   */
  public void await() throws InterruptedException {
    Thread me = Thread.currentThread();
    // Register BEFORE checking. The opener sets the flag and then reads the queue, so either we see
    // the flag or the opener sees us. The other order could lose the wake-up.
    waiters.add(me);
    try {
      // A loop, not an if: park may return for no reason, or for somebody else's unpark.
      while (!open) {
        // park does not throw when interrupted, it just returns. We have to look ourselves.
        // interrupted() also clears the flag, which the exception then carries instead.
        if (Thread.interrupted()) {
          throw new InterruptedException("interrupted at the start gate");
        }
        beforePark.run();
        // Sleep until unparked or interrupted. An unpark that came first is remembered, so this
        // then returns at once. "this" shows up in thread dumps as what we are waiting for.
        LockSupport.park(this);
      }
    } finally {
      // Take our name off on every way out, or the gate would keep a reference to us.
      waiters.remove(me);
    }
  }

  /** Opens the gate for good and wakes every waiting runner. It does not block. */
  public void open() {
    // Change the state first, then wake. A woken thread checks the flag, so it must be set by then.
    open = true;
    // A thread that registers after this point sees the flag and never parks.
    for (Thread waiter : waiters) {
      LockSupport.unpark(waiter);
    }
  }

  /** Returns how many threads are registered at the gate, without blocking; for tests and demo. */
  int waiting() {
    return waiters.size();
  }
}
