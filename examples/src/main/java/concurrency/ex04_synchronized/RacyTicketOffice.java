package concurrency.ex04_synchronized;

/**
 * Broken: an office with no lock, so tills can sell the same ticket twice.
 *
 * <p>The problem: selling is a read, a check and a write, and another till can act between them.
 * Any number of till threads call it. Nothing in it blocks or can hang. Guide: {@code
 * docs/ex04_synchronized.md}.
 */
public final class RacyTicketOffice implements TicketOffice {

  // Read and written by every till. Guarded by: nothing.
  // BUG: nothing stops two tills from using these two counts at the same time.
  private int remaining;
  // Guarded by: nothing.
  private int sold;

  // Runs between reading the count and writing it. Normally does nothing.
  private final Runnable pause;

  /** Creates an office with {@code stock} tickets to sell. */
  public RacyTicketOffice(int stock) {
    this(stock, () -> {});
  }

  // The demo and the tests pass a pause to widen, or to force, the gap between check and write.
  RacyTicketOffice(int stock, Runnable pause) {
    this.remaining = stock;
    this.pause = pause;
  }

  /** Sells one ticket without any lock. It does not block. */
  @Override
  public boolean sell() {
    // BUG: another till may read this same number before we write the new one.
    int left = remaining;
    if (left <= 0) {
      return false;
    }
    // Other tills are free to run here. They pass the same check.
    pause.run();
    // BUG: written from the old number, so a sale made in the meantime is forgotten.
    remaining = left - 1;
    // BUG: sold++ is also a read, an add and a write, so one of two updates can be lost.
    sold++;
    return true;
  }

  /** Takes one ticket back without any lock. It does not block. */
  @Override
  public boolean refund() {
    if (sold <= 0) {
      return false;
    }
    // BUG: the same unprotected read, add and write as in sell().
    sold--;
    remaining++;
    return true;
  }

  /** Returns the tickets left, possibly an old value. It does not block. */
  @Override
  public int remaining() {
    return remaining;
  }

  /** Returns the tickets sold, possibly an old value. It does not block. */
  @Override
  public int sold() {
    return sold;
  }
}
