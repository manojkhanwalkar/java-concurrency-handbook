package concurrency.ex04_synchronized;

/**
 * An office whose every method holds the same lock, so its counts are always right.
 *
 * <p>The idea: {@code synchronized} lets one thread at a time into all the code that uses the
 * counts. A {@code synchronized} method locks the object itself. Any number of till threads call
 * it. Guide: {@code docs/ex04_synchronized.md}.
 */
public final class SafeTicketOffice implements TicketOffice {

  // Read and written by every till. Guarded by: this.
  private int remaining;
  // Guarded by: this.
  private int sold;

  // Runs between reading the count and writing it. Normally does nothing.
  private final Runnable pause;

  /** Creates an office with {@code stock} tickets to sell. */
  public SafeTicketOffice(int stock) {
    this(stock, () -> {});
  }

  // The demo and the tests pass a pause, to show that a second till still cannot get in.
  SafeTicketOffice(int stock, Runnable pause) {
    this.remaining = stock;
    this.pause = pause;
  }

  /**
   * Sells one ticket. It waits, without limit, while another thread holds the lock; interrupting a
   * waiting thread does not end that wait.
   */
  @Override
  // FIX: the check and the write happen while we hold the lock, so no other till can get between.
  public synchronized boolean sell() {
    int left = remaining;
    if (left <= 0) {
      return false;
    }
    // We still hold the lock here, so other tills wait at the door.
    pause.run();
    remaining = left - 1;
    sold++;
    return true;
    // Leaving the method releases the lock, also if an exception is thrown.
  }

  /** Takes one ticket back. It waits for the lock as {@link #sell} does. */
  @Override
  // FIX: the same lock as sell(), because both change the same two counts.
  public synchronized boolean refund() {
    if (sold <= 0) {
      return false;
    }
    sold--;
    remaining++;
    return true;
  }

  /**
   * Sells {@code tickets} together, or none at all. It waits for the lock as {@link #sell} does.
   *
   * @return true if all were sold
   * @throws IllegalArgumentException if {@code tickets} is less than 1
   */
  public synchronized boolean sellGroup(int tickets) {
    if (tickets < 1) {
      throw new IllegalArgumentException("tickets must be at least 1: " + tickets);
    }
    // remaining() and sell() lock this object too. We already hold that lock, and Java's locks are
    // reentrant: the same thread may take it again instead of waiting for itself for ever.
    if (remaining() < tickets) {
      return false;
    }
    // Still the same hold of the lock, so the stock checked above cannot have been sold since.
    for (int i = 0; i < tickets; i++) {
      sell();
    }
    return true;
  }

  /** Returns the tickets left. It waits for the lock as {@link #sell} does. */
  @Override
  // FIX: reads need the lock too, or they may see an old value.
  public synchronized int remaining() {
    return remaining;
  }

  /** Returns the tickets sold. It waits for the lock as {@link #sell} does. */
  @Override
  public synchronized int sold() {
    return sold;
  }
}
