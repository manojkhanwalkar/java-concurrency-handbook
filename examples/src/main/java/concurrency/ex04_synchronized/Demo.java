package concurrency.ex04_synchronized;

import concurrency.common.Check;
import concurrency.common.Log;
import concurrency.common.Together;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tells the story of example 4: two tills sell one ticket twice, eight tills rush an unlocked
 * office, a refund is lost between two locks, and one lock puts it all right. Guide: {@code
 * docs/ex04_synchronized.md}.
 */
public final class Demo {

  private static final int TILLS = 8;
  private static final int STOCK = 10_000;

  private Demo() {}

  /** Runs the demo. It takes a few seconds at most and exits with code 1 if a claim fails. */
  public static void main(String[] args) throws Exception {
    run(new Check()).finish();
  }

  // Apart from main, so that a test can run the demo without a path to System.exit.
  static Check run(Check check) throws Exception {
    lastTicketTwice(check);
    rush(check);
    lostRefund(check);
    group(check);
    return check;
  }

  // Forces the bad interleaving: neither till may write until both have passed the check.
  private static void lastTicketTwice(Check check) throws Exception {
    CyclicBarrier bothChecked = new CyclicBarrier(2);
    TicketOffice office = new RacyTicketOffice(1, () -> meet(bothChecked));
    AtomicInteger handedOut = new AtomicInteger();

    // Two tills, released at the same moment; Together waits for both, with a time limit.
    Together.run(
        2,
        till -> {
          if (office.sell()) {
            handedOut.incrementAndGet();
            Log.line("replay: till " + till + " sold the last ticket");
          }
        });

    Log.line("replay: 1 ticket in stock, " + handedOut.get() + " handed out");
    // The picture of what just happened; time runs downwards.
    System.out.println(
        """
        till 0                  till 1                  tickets left
        reads 1, passes check                           1
                                reads 1, passes check   1
        writes 0, sells                                 0
                                writes 0, sells         0   (one ticket, two buyers)
        """);
    check.that("the unlocked office sold its last ticket twice", handedOut.get() == 2);
  }

  // The real thing, unforced. The numbers change from run to run, so they are only reported.
  private static void rush(Check check) throws Exception {
    // yield() only makes the scheduler more likely to switch tills inside the gap.
    report("unlocked", new RacyTicketOffice(STOCK, Thread::yield));

    SafeTicketOffice safe = new SafeTicketOffice(STOCK, Thread::yield);
    int handedOut = report("locked", safe);
    check.that(
        "the locked office handed out exactly its stock",
        handedOut == STOCK && safe.sold() == STOCK && safe.remaining() == 0);
  }

  // Every till sells until it is refused. Returns how many tickets the tills handed out.
  private static int report(String name, TicketOffice office) throws Exception {
    AtomicInteger handedOut = new AtomicInteger();
    Together.run(
        TILLS,
        till -> {
          // At most STOCK turns each, so that even a broken count cannot keep a till busy for ever.
          for (int turn = 0; turn < STOCK && office.sell(); turn++) {
            handedOut.incrementAndGet();
          }
        });

    // Together has waited for every till, so these reads see all that the tills wrote.
    int oversold = Math.max(0, handedOut.get() - STOCK);
    int lost = handedOut.get() - office.sold();
    Log.line(
        name
            + ": stock "
            + STOCK
            + ", handed out "
            + handedOut.get()
            + ", oversold "
            + oversold
            + ", sales missing from the office's count "
            + lost);
    return handedOut.get();
  }

  // Forces a refund into the middle of a sale in the office with two locks.
  private static void lostRefund(Check check) throws Exception {
    CyclicBarrier saleHalfDone = new CyclicBarrier(2);
    CyclicBarrier refundDone = new CyclicBarrier(2);
    AtomicInteger sales = new AtomicInteger();
    TwoLockOffice office =
        new TwoLockOffice(
            10,
            () -> {
              // Only the second sale stops half way; the first one just makes a ticket to refund.
              if (sales.incrementAndGet() == 2) {
                meet(saleHalfDone);
                meet(refundDone);
              }
            });
    office.sell();

    Together.run(
        2,
        till -> {
          if (till == 0) {
            office.sell();
          } else {
            meet(saleHalfDone);
            // The sale is paused inside its lock, and the refund goes ahead all the same.
            office.refund();
            Log.line("two locks: refund done while a sale held the other lock");
            meet(refundDone);
          }
        });

    // 2 sales and 1 refund from a stock of 10 should leave 9.
    Log.line("two locks: 2 sales, 1 refund, tickets left " + office.remaining() + " (should be 9)");
    check.that("two locks lost the refunded ticket", office.remaining() == 8);
  }

  private static void group(Check check) {
    SafeTicketOffice office = new SafeTicketOffice(5);
    boolean four = office.sellGroup(4);
    boolean two = office.sellGroup(2);
    Log.line(
        "group: 4 tickets " + four + ", then 2 tickets " + two + ", left " + office.remaining());
    check.that("a group is sold whole or not at all", four && !two && office.remaining() == 1);
  }

  // Waits, for at most 5 seconds, until the other party arrives at the barrier too.
  static void meet(CyclicBarrier barrier) {
    try {
      barrier.await(5, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      // sell() cannot throw a checked exception, so keep the interrupt request and give up.
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted at the barrier", e);
    } catch (BrokenBarrierException | TimeoutException e) {
      throw new IllegalStateException("the other till never arrived", e);
    }
  }
}
