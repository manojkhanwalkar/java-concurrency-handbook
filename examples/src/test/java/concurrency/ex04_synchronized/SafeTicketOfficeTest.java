package concurrency.ex04_synchronized;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Together;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class SafeTicketOfficeTest {

  @Test
  void sellsExactlyTheStockOver100Rounds() throws Exception {
    for (int round = 0; round < 100; round++) {
      SafeTicketOffice office = new SafeTicketOffice(200);
      AtomicInteger handedOut = new AtomicInteger();

      Together.run(
          8,
          till -> {
            while (office.sell()) {
              handedOut.incrementAndGet();
            }
          });

      assertEquals(200, handedOut.get(), "round " + round);
      assertEquals(200, office.sold(), "round " + round);
      assertEquals(0, office.remaining(), "round " + round);
    }
  }

  @Test
  void refundsAndSalesTogetherKeepTheTotal() throws Exception {
    SafeTicketOffice office = new SafeTicketOffice(100);

    Together.run(
        8,
        till -> {
          for (int i = 0; i < 5_000; i++) {
            if (office.sell()) {
              office.refund();
            }
          }
        });

    assertEquals(100, office.remaining());
    assertEquals(0, office.sold());
  }

  @Test
  void everyMethodWaitsWhileSaleIsHalfDone() throws InterruptedException {
    List<Consumer<SafeTicketOffice>> calls =
        List.of(
            SafeTicketOffice::sell,
            SafeTicketOffice::refund,
            SafeTicketOffice::remaining,
            SafeTicketOffice::sold,
            office -> office.sellGroup(1));
    for (int i = 0; i < calls.size(); i++) {
      Consumer<SafeTicketOffice> call = calls.get(i);
      Pause pause = new Pause();
      SafeTicketOffice office = new SafeTicketOffice(5, pause);
      Thread seller = Pause.start(office::sell);
      Thread.State state;
      Thread other;
      try {
        pause.awaitReached();
        other = Pause.start(() -> call.accept(office));
        state = Pause.settle(other);
      } finally {
        pause.release();
      }
      Pause.finish(seller);
      Pause.finish(other);

      assertEquals(Thread.State.BLOCKED, state, "call " + i + " got in during a sale");
    }
  }

  // The group sale calls remaining() and sell() while it already holds the lock. Were the lock not
  // reentrant, the thread would wait for itself.
  @Test
  void groupSaleCallsOtherSynchronizedMethodsOnTheSameObject() {
    SafeTicketOffice office = new SafeTicketOffice(5);

    assertTrue(office.sellGroup(3));
    assertEquals(2, office.remaining());
    assertEquals(3, office.sold());
  }

  @Test
  void groupIsSoldWholeOrNotAtAll() {
    SafeTicketOffice office = new SafeTicketOffice(3);

    assertFalse(office.sellGroup(4));
    assertEquals(3, office.remaining());
    assertTrue(office.sellGroup(3));
    assertEquals(0, office.remaining());
    assertThrows(IllegalArgumentException.class, () -> office.sellGroup(0));
  }

  @Test
  void groupSalesAtOnceNeverSellPartOfGroup() throws Exception {
    SafeTicketOffice office = new SafeTicketOffice(1_000);
    AtomicInteger groups = new AtomicInteger();

    Together.run(
        8,
        till -> {
          while (office.sellGroup(3)) {
            groups.incrementAndGet();
          }
        });

    assertAll(
        () -> assertEquals(333, groups.get()),
        () -> assertEquals(999, office.sold()),
        () -> assertEquals(1, office.remaining()));
  }

  @Test
  void interruptingThreadThatWaitsForTheLockDoesNotEndTheWait() throws InterruptedException {
    SafeTicketOffice office = new SafeTicketOffice(5);
    Thread seller;
    Thread.State state;
    synchronized (office) {
      seller = Pause.start(office::sell);
      Pause.settle(seller);
      seller.interrupt();
      // join() with a short limit: it must run out, as the seller cannot leave the lock's door.
      assertFalse(seller.join(Duration.ofMillis(100)));
      state = seller.getState();
    }
    Pause.finish(seller);

    assertEquals(Thread.State.BLOCKED, state);
    assertEquals(4, office.remaining());
  }

  @Test
  void lockIsReleasedWhenSaleThrows() throws InterruptedException {
    AtomicBoolean fail = new AtomicBoolean(true);
    SafeTicketOffice office =
        new SafeTicketOffice(
            5,
            () -> {
              if (fail.getAndSet(false)) {
                throw new IllegalStateException("till broke");
              }
            });

    assertThrows(IllegalStateException.class, office::sell);
    // Another thread gets in, which it could not if the lock were still held.
    Pause.finish(Pause.start(office::sell));
    assertEquals(4, office.remaining());
  }

  // The guide's "do not lock on these" mistake: code that never met shares the same object.
  @Test
  void equalLiteralsAndSmallBoxedNumbersAreOneObject() {
    String first = "till";
    String second = "ti" + "ll";

    assertSame(first, second);
    assertSame(Integer.valueOf(7), Integer.valueOf(7));
  }

  @Test
  void nothingToSellOrRefund() {
    SafeTicketOffice office = new SafeTicketOffice(0);

    assertFalse(office.sell());
    assertFalse(office.refund());
    assertEquals(0, office.remaining());
    assertEquals(0, office.sold());
  }
}
