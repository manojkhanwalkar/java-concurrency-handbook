package concurrency.ex05_waitnotify;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A hatch that holds a few plates between cooks, who put, and waiters, who take.
 *
 * <p>The problem: a cook must wait while the hatch is full and a waiter while it is empty, without
 * spinning. The idea: a thread that cannot go on calls {@code wait()}, which gives up the lock and
 * sleeps; whoever changes the hatch calls {@code notifyAll()}. Any number of threads may call it.
 * Real code uses a {@code BlockingQueue} (example 12). Guide: {@code docs/ex05_waitnotify.md}.
 *
 * @param <E> what goes through the hatch
 */
public final class KitchenHatch<E> {

  // Read and written by cooks and waiters. Guarded by: this.
  private final Deque<E> items = new ArrayDeque<>();
  private final int capacity;

  // Told who waits and who wakes, while the lock is held. Normally does nothing.
  private final Consumer<String> events;

  /**
   * Creates an empty hatch.
   *
   * @throws IllegalArgumentException if {@code capacity} is less than 1
   */
  public KitchenHatch(int capacity) {
    this(capacity, event -> {});
  }

  // The demo and the tests listen to the events.
  KitchenHatch(int capacity, Consumer<String> events) {
    if (capacity < 1) {
      throw new IllegalArgumentException("capacity must be at least 1: " + capacity);
    }
    this.capacity = capacity;
    this.events = events;
  }

  /**
   * Adds an item, waiting while the hatch is full. Blocks without limit; throws
   * InterruptedException if the thread is interrupted while it waits, and then the item is not
   * added.
   *
   * @throws InterruptedException if interrupted while waiting for room
   * @throws NullPointerException if {@code item} is null
   */
  public synchronized void put(E item) throws InterruptedException {
    Objects.requireNonNull(item, "item");
    // A loop, not an if. When we wake up, another cook may already have filled the place that was
    // freed, and Java also allows a thread to wake for no reason.
    while (items.size() == capacity) {
      events.accept("hatch full, waits to put " + item);
      // wait() releases the lock while we sleep. Without that, no waiter could enter take(), and we
      // would wait for ever.
      wait();
    }

    // We hold the lock again and know there is room.
    items.addLast(item);
    events.accept("puts " + item + " (" + items.size() + " in hatch), notifies all");

    // There is a plate now. Wake everyone, because cooks and waiters wait on the same lock. With
    // notify(), a wake-up could go to a cook who cannot use it, while a waiter slept on. The woken
    // threads run after we leave this method.
    notifyAll();
  }

  /**
   * Removes and returns the oldest item, waiting while the hatch is empty. Blocks without limit;
   * throws InterruptedException if the thread is interrupted while it waits.
   *
   * @throws InterruptedException if interrupted while waiting for an item
   */
  public synchronized E take() throws InterruptedException {
    // Use a loop, not an if. When we wake up, another waiter may already have taken the item, and
    // Java also allows a thread to wake for no reason.
    while (items.isEmpty()) {
      events.accept("hatch empty, waits to take");
      // wait() releases the lock while we sleep. Without that, no cook could enter put(), and we
      // would wait for ever.
      wait();
    }

    // We hold the lock again and know there is an item, so this is safe.
    E item = items.removeFirst();
    events.accept("takes " + item + " (" + items.size() + " in hatch), notifies all");

    // Space is now free. Wake everyone, for the same reason as in put(): the one thread that
    // notify() picks might be a waiter, while a cook slept on.
    notifyAll();
    return item;
  }

  /** Returns how many items are in the hatch now. It waits only for the lock. */
  public synchronized int size() {
    return items.size();
  }
}
