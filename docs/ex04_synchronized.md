# 4. Race conditions and `synchronized`

## What you will learn

Why counts go wrong when several threads change them, and how one lock fixes it. Read examples 1 (starting and joining threads) and 3 (visibility and `volatile`) first.

## The problem

Eight tills sell tickets for one concert. Each till looks at the number of tickets left, and if there is one, writes the number minus one. Between the look and the write, another till can look too. Both then sell the same ticket.

## The idea

A **race condition** is a result that depends on how the threads happen to take turns. The dangerous shape is read, decide, write: another thread can act in the gap.

A **lock** is something only one thread can hold at a time. Code that runs while holding it is a **critical section**. Think of one key to the ticket drawer. A till takes the key, counts, sells, and only then puts the key back.

The key protects the drawer only if every till uses the same key, for looking as well as for selling.

In Java every object can be used as a lock. A `synchronized` method holds the lock of the object it is called on, from entry until it returns or throws. The lock is **reentrant**: a thread that holds it may take it again.

## The API at a glance

| Construct | What it does | Blocks? |
| --- | --- | --- |
| `synchronized` method | Runs the method while holding the object's lock | Yes, while another thread holds it |
| `synchronized (obj) { }` | Runs the block while holding `obj`'s lock | Yes, while another thread holds it |
| leaving either | Releases the lock, also after an exception | No |
| `Thread.yield()` | A hint to let another thread run | No |

A thread waiting to enter cannot be stopped by interrupting it. Example 7 shows a lock that can.

## Code structure

| Class | What it is for |
| --- | --- |
| `TicketOffice` | The four operations: sell, refund, tickets left, tickets sold |
| `RacyTicketOffice` | Broken: no lock at all |
| `SafeTicketOffice` | Fixed: every method holds the same lock; also sells groups |
| `TwoLockOffice` | Broken: sales and refunds use different locks |
| `Demo` | Shows each office |

## Code walkthrough

The unlocked sale reads, checks, and writes later:

```java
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
```

The `pause` does nothing in normal use. The demo and the tests pass one in, to widen the gap or to force two tills through it.

The fix is one word on the method:

```java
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
```

The reading methods are `synchronized` too:

```java
  // FIX: reads need the lock too, or they may see an old value.
  public synchronized int remaining() {
    return remaining;
  }
```

A group must be checked and sold without letting go of the lock in between:

```java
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
```

`sellGroup` holds the lock and calls `remaining()` and `sell()`, which ask for it again. That works because the lock is reentrant.

In `TwoLockOffice`, `sell()` is a `synchronized` method but the refund asks for another object:

```java
    // BUG: this should be the lock that sell() holds.
    synchronized (refundLock) {
```

## Picture it

Two tills, one ticket:

```mermaid
sequenceDiagram
    participant A as till 0
    participant O as office (remaining)
    participant B as till 1
    A->>O: read remaining (1)
    B->>O: read remaining (1)
    Note over A,B: both pass the check
    A->>O: write 0, sell
    B->>O: write 0, sell
    Note over A,B: one ticket, two buyers
```

## Run it

```bash
./mvnw -q verify
java -cp examples/target/classes concurrency.ex04_synchronized.Demo
```

Output from one run on Temurin 25.0.5.1, 64-bit x86, 8 cores:

```text
     1 ms [together-1] replay: till 1 sold the last ticket
     0 ms [together-0] replay: till 0 sold the last ticket
    41 ms [main] replay: 1 ticket in stock, 2 handed out
till 0                  till 1                  tickets left
reads 1, passes check                           1
                        reads 1, passes check   1
writes 0, sells                                 0
                        writes 0, sells         0   (one ticket, two buyers)

PASS  the unlocked office sold its last ticket twice
    94 ms [main] unlocked: stock 10000, handed out 58645, oversold 48645, sales missing from the office's count 2110
   116 ms [main] locked: stock 10000, handed out 10000, oversold 0, sales missing from the office's count 0
PASS  the locked office handed out exactly its stock
   122 ms [together-1] two locks: refund done while a sale held the other lock
   124 ms [main] two locks: 2 sales, 1 refund, tickets left 8 (should be 9)
PASS  two locks lost the refunded ticket
   133 ms [main] group: 4 tickets true, then 2 tickets false, left 1
PASS  a group is sold whole or not at all
4 passed, 0 failed
```

What to notice:

- The first two lines show the forced interleaving: one ticket, handed out twice. The two lines can print in either order.
- The unlocked office handed out far more than its 10,000 tickets. **These numbers change from run to run**, and a run can even come out right. The demo calls `yield` in the gap to make the bug show more often.
- The sales missing from the office's own count are the second fault: `sold++` updates that overwrote each other.
- With two locks, a refund ran while a sale was paused inside its own lock, and the refunded ticket vanished.
- The locked office handed out exactly 10,000.

## Common mistakes

| Mistake | Symptom | Fix |
| --- | --- | --- |
| Locking writes but not reads | A reader sees an old value, or a count that is half updated | Make the reading methods `synchronized` too |
| Using a different lock for the same data, as `TwoLockOffice` does | Updates vanish although every method looks protected | Choose one lock for each piece of data |
| Locking on a public object, a `String` or a boxed number | Unrelated code can lock the same object and stall you; equal literals and small boxed numbers are shared | Lock a `private final Object` of your own |
| Checking stock and selling in two separate locked steps | Two tills both pass the check | Check and act while holding the lock once, as `sellGroup` does |

A `synchronized` method locks the object itself, which any caller can also lock. That is fine in an example. In a library class, prefer a private lock object.

## When to use it, and when not to

Use `synchronized` to guard a few fields that change together, with short critical sections.

Do not use it when:

- only one number or reference changes: use an atomic class or `LongAdder` (example 9);
- you need a timeout, an interruptible wait or several conditions: use `ReentrantLock` (example 7);
- many threads read and few write: see read-write locks (example 8);
- the data is a map or a queue: use the concurrent collections (examples 12 to 14).

## Try it yourself

1. Remove `synchronized` from `SafeTicketOffice.sell` and run the tests. Hint: look at which test fails and what it checks.
2. Make `TwoLockOffice` right by changing one line. Hint: which object does a `synchronized` method lock?
3. Add a `sellBest(int wanted)` that sells as many as are left, up to `wanted`, and returns the count. Hint: one lock hold, and `sell()` can be called from inside it.
