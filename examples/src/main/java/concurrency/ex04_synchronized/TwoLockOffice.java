package concurrency.ex04_synchronized;

/**
 * Broken: sales and refunds hold different locks, so they do not exclude each other.
 *
 * <p>The problem: a lock only stops threads that ask for the same lock. Both methods look
 * protected, yet a refund can run in the middle of a sale and be overwritten. Till threads call it.
 * Guide: {@code docs/ex04_synchronized.md}.
 */
public final class TwoLockOffice implements TicketOffice {

  // Guarded by: this in sell(), refundLock in refund(). Two locks for one count guard nothing.
  private int remaining;
  // Guarded by: the same two locks, so again not guarded.
  private int sold;

  // BUG: a second lock for data that another lock already guards.
  private final Object refundLock = new Object();

  // Runs between reading the count and writing it. Normally does nothing.
  private final Runnable pause;

  /** Creates an office with {@code stock} tickets to sell. */
  public TwoLockOffice(int stock) {
    this(stock, () -> {});
  }

  // The demo and the tests pass a pause, to put a refund in the middle of a sale.
  TwoLockOffice(int stock, Runnable pause) {
    this.remaining = stock;
    this.pause = pause;
  }

  /** Sells one ticket holding the object's lock. It waits while another sale holds that lock. */
  @Override
  public synchronized boolean sell() {
    int left = remaining;
    if (left <= 0) {
      return false;
    }
    // Other sales wait for us, but a refund does not: it asks for the other lock.
    pause.run();
    // BUG: a refund made during the pause is overwritten here.
    remaining = left - 1;
    sold++;
    return true;
  }

  /** Takes one ticket back holding {@code refundLock}. It waits while another refund holds it. */
  @Override
  public boolean refund() {
    // BUG: this should be the lock that sell() holds.
    synchronized (refundLock) {
      if (sold <= 0) {
        return false;
      }
      sold--;
      remaining++;
      return true;
    }
  }

  /** Returns the tickets left. It waits while a sale holds the object's lock. */
  @Override
  public synchronized int remaining() {
    return remaining;
  }

  /** Returns the tickets sold. It waits while a sale holds the object's lock. */
  @Override
  public synchronized int sold() {
    return sold;
  }
}
