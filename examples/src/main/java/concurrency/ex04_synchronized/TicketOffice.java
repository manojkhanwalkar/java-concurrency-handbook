package concurrency.ex04_synchronized;

/**
 * The tickets of one concert, sold and refunded by several tills at once.
 *
 * <p>Every till is a thread and all of them share one office. Whether the counts stay right depends
 * on the implementation. Guide: {@code docs/ex04_synchronized.md}.
 */
public interface TicketOffice {

  /** Sells one ticket. Returns false if the office sees none left. */
  boolean sell();

  /** Takes one ticket back. Returns false if the office sees none sold. */
  boolean refund();

  /** Returns how many tickets the office believes are left. */
  int remaining();

  /** Returns how many tickets the office believes are sold, refunds taken off. */
  int sold();
}
