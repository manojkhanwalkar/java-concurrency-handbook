# 5. Wait and notify

## What you will learn

How threads wait for something to change, with `wait` and `notifyAll`, and how a small bounded buffer works inside. Read example 4 (race conditions and `synchronized`) first.

**In real code, use a `BlockingQueue` (example 12).** This example shows what one does for you.

## The problem

A kitchen hatch holds at most four plates. A cook with a plate and no room must wait. A waiter with an empty hatch must wait. Asking again and again in a loop burns a processor core, and sleeping for a guessed time is either too slow or too soon.

## The idea

Every object has a lock and a **wait set**: the threads asleep on it. A thread that holds the lock and cannot go on calls `wait()`. That releases the lock and puts the thread to sleep in one step. A thread that changes something calls `notifyAll()`, which wakes the sleepers. Each must take the lock again before it goes on.

Think of a bell at the hatch. Someone who finds nothing to do steps away and listens. Whoever puts down or picks up a plate rings the bell, and everyone who was listening comes to look again.

Being woken does not mean the thing you want is there. Another thread may have taken it first, and Java also allows a **spurious wakeup**, a wake with no reason. So a wait always sits in a loop that checks again.

## The API at a glance

| Call | What it does | Blocks? |
| --- | --- | --- |
| `wait()` | Releases the object's lock and sleeps until notified or interrupted | Yes, without limit |
| `wait(millis)` | The same, with a limit | Yes, up to the limit |
| `notify()` | Wakes one thread in the wait set; you cannot choose which | No |
| `notifyAll()` | Wakes all threads in the wait set | No |

All four must be called while holding the object's lock, or they throw `IllegalMonitorStateException`.

## Code structure

| Class | What it is for |
| --- | --- |
| `KitchenHatch` | A buffer of limited size, built with `synchronized`, `wait` and `notifyAll` |
| `Demo` | Runs the hatch with slow waiters, then with slow cooks |

## Code walkthrough

A cook waits while the hatch is full:

```java
    // A loop, not an if. When we wake up, another cook may already have filled the place that was
    // freed, and Java also allows a thread to wake for no reason.
    while (items.size() == capacity) {
      events.accept("hatch full, waits to put " + item);
      // wait() releases the lock while we sleep. Without that, no waiter could enter take(), and we
      // would wait for ever.
      wait();
    }
```

Then adds the plate and wakes the others:

```java
    // We hold the lock again and know there is room.
    items.addLast(item);
    events.accept("puts " + item + " (" + items.size() + " in hatch), notifies all");

    // There is a plate now. Wake everyone, because cooks and waiters wait on the same lock. With
    // notify(), a wake-up could go to a cook who cannot use it, while a waiter slept on. The woken
    // threads run after we leave this method.
    notifyAll();
  }
```

`take` is the mirror image:

```java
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
```

If a thread is interrupted while it waits, `wait()` throws `InterruptedException` and clears the interrupt flag. It takes the lock back before throwing, and leaving the method releases it. Nothing was added or removed.

## Picture it

```mermaid
sequenceDiagram
    participant C as cook
    participant H as hatch
    participant W as waiter
    C->>H: put (hatch is full)
    C->>C: wait(), releases the lock
    W->>H: take, removes a plate
    H-->>C: notifyAll()
    C->>H: takes the lock again, checks, puts
```

## Run it

```bash
./mvnw -q verify
java -cp examples/target/classes concurrency.ex05_waitnotify.Demo
```

Output from one run on Temurin 25.0.5.1, 64-bit x86, 8 cores:

```text
     0 ms [main] --- slow waiters ---
    55 ms [cook-1] puts plate 1.1 (1 in hatch), notifies all
    56 ms [cook-1] puts plate 1.2 (2 in hatch), notifies all
    56 ms [cook-2] puts plate 2.1 (3 in hatch), notifies all
    56 ms [cook-2] puts plate 2.2 (4 in hatch), notifies all
    56 ms [cook-1] hatch full, waits to put plate 1.3
    56 ms [cook-2] hatch full, waits to put plate 2.3
    98 ms [waiter-2] takes plate 1.1 (3 in hatch), notifies all
    99 ms [waiter-1] takes plate 1.2 (2 in hatch), notifies all
    99 ms [cook-1] puts plate 1.3 (3 in hatch), notifies all
    99 ms [cook-1] puts plate 1.4 (4 in hatch), notifies all
    99 ms [cook-2] hatch full, waits to put plate 2.3
   139 ms [waiter-2] takes plate 2.1 (3 in hatch), notifies all
   139 ms [waiter-1] takes plate 2.2 (2 in hatch), notifies all
   139 ms [cook-2] puts plate 2.3 (3 in hatch), notifies all
   139 ms [cook-2] puts plate 2.4 (4 in hatch), notifies all
   179 ms [waiter-2] takes plate 1.3 (3 in hatch), notifies all
   179 ms [waiter-1] takes plate 1.4 (2 in hatch), notifies all
   219 ms [waiter-2] takes plate 2.3 (1 in hatch), notifies all
   220 ms [waiter-1] takes plate 2.4 (0 in hatch), notifies all
PASS  all 8 plates were served once
PASS  the fast side had to wait
   222 ms [main] --- slow cooks ---
   223 ms [waiter-1] hatch empty, waits to take
   223 ms [waiter-2] hatch empty, waits to take
   263 ms [cook-1] puts plate 1.1 (1 in hatch), notifies all
   263 ms [cook-2] puts plate 2.1 (2 in hatch), notifies all
   263 ms [waiter-1] takes plate 1.1 (1 in hatch), notifies all
   264 ms [waiter-1] takes plate 2.1 (0 in hatch), notifies all
   264 ms [waiter-1] hatch empty, waits to take
   264 ms [waiter-2] hatch empty, waits to take
   303 ms [cook-1] puts plate 1.2 (1 in hatch), notifies all
   304 ms [cook-2] puts plate 2.2 (2 in hatch), notifies all
   304 ms [waiter-1] takes plate 1.2 (1 in hatch), notifies all
   304 ms [waiter-1] takes plate 2.2 (0 in hatch), notifies all
   304 ms [waiter-2] hatch empty, waits to take
   344 ms [cook-1] puts plate 1.3 (1 in hatch), notifies all
   344 ms [cook-2] puts plate 2.3 (2 in hatch), notifies all
   344 ms [waiter-2] takes plate 1.3 (1 in hatch), notifies all
   344 ms [waiter-2] takes plate 2.3 (0 in hatch), notifies all
   344 ms [waiter-2] hatch empty, waits to take
   384 ms [cook-1] puts plate 1.4 (1 in hatch), notifies all
   384 ms [cook-2] puts plate 2.4 (2 in hatch), notifies all
   384 ms [waiter-2] takes plate 1.4 (1 in hatch), notifies all
   385 ms [waiter-2] takes plate 2.4 (0 in hatch), notifies all
PASS  all 8 plates were served once
PASS  the fast side had to wait
4 passed, 0 failed
```

What to notice:

- In the first half the cooks fill the hatch and wait, and each `takes` line frees a place for one of them.
- In the second half the waiters wait at an empty hatch.
- A woken thread can go straight back to waiting, as `cook-2` does with plate 2.3. That is the loop at work.
- The order of lines differs from run to run. The demo starts the slow side only after the fast side has had to wait, so that every run shows it.

## Common mistakes

| Mistake | Symptom | Fix |
| --- | --- | --- |
| Using `if` instead of `while` | Two woken waiters both take one plate: `NoSuchElementException`. Two woken cooks both put into one free place: the hatch holds too much | Check again in a loop |
| Calling `wait` without holding the lock | `IllegalMonitorStateException` | Call it inside a `synchronized` method or block on the same object |
| Using `notify` when different kinds of thread wait on one lock | The one thread woken may be unable to go on, while the one that could keeps sleeping, and the program stops | Use `notifyAll` |

## When to use it, and when not to

Reach for `wait` and `notifyAll` when you must read or maintain old code, or to learn what the higher-level tools do.

For new code:

- a buffer between producers and consumers: `ArrayBlockingQueue` (example 12);
- waiting for other threads to finish or arrive: a latch or a barrier (example 10);
- limiting how many run at once: `Semaphore` (example 11);
- separate waiting rooms for cooks and waiters: `ReentrantLock` with two conditions (example 7).

## Try it yourself

1. Change `while` to `if` in `take` and run the tests. Hint: which test wakes two waiters with one plate?
2. Change `notifyAll` to `notify` in both `put` and `take`, then run the tests. Hint: look for the tests where cooks and waiters sleep at the same time.
3. Add `offer(item, Duration)` that gives up after the limit. Hint: `wait` with a limit, still in a loop, and work out the time left each turn.
