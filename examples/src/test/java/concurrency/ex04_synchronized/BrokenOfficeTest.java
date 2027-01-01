package concurrency.ex04_synchronized;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

// The pause forces the interleaving, so these outcomes are certain, not a matter of luck.
@Timeout(30)
class BrokenOfficeTest {

  @Test
  void unlockedOfficeSellsTheLastTicketTwice() throws InterruptedException {
    Pause pause = new Pause();
    RacyTicketOffice office = new RacyTicketOffice(1, pause);
    AtomicInteger handedOut = new AtomicInteger();
    Runnable sale =
        () -> {
          if (office.sell()) {
            handedOut.incrementAndGet();
          }
        };
    Thread first = Pause.start(sale);
    try {
      pause.awaitReached();
      Pause.finish(Pause.start(sale));
    } finally {
      pause.release();
    }
    Pause.finish(first);

    assertEquals(2, handedOut.get());
    assertEquals(0, office.remaining());
  }

  @Test
  void twoLocksLetRefundRunDuringSaleAndLoseIt() throws InterruptedException {
    Pause pause = new Pause();
    AtomicInteger sales = new AtomicInteger();
    // The first sale runs through, to make a ticket that can be refunded.
    TwoLockOffice office =
        new TwoLockOffice(
            10,
            () -> {
              if (sales.incrementAndGet() > 1) {
                pause.run();
              }
            });
    office.sell();
    Thread seller = Pause.start(office::sell);
    try {
      pause.awaitReached();
      Thread refunder = Pause.start(office::refund);
      assertEquals(Thread.State.TERMINATED, Pause.settle(refunder), "refund had to wait");
    } finally {
      pause.release();
    }
    Pause.finish(seller);

    assertEquals(8, office.remaining(), "the refunded ticket should be lost");
    assertEquals(1, office.sold());
  }

  @Test
  void brokenOfficesAreRightWithOneTill() {
    for (TicketOffice office : new TicketOffice[] {new RacyTicketOffice(1), new TwoLockOffice(1)}) {
      assertFalse(office.refund());
      assertTrue(office.sell());
      assertFalse(office.sell());
      assertEquals(1, office.sold());
      assertTrue(office.refund());
      assertEquals(1, office.remaining());
      assertEquals(0, office.sold());
    }
  }
}
