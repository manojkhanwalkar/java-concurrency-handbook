# 6. Park and unpark

## What you will learn

How `LockSupport.park` puts a thread to sleep, how `unpark` wakes it, and how to build a tiny gate from the two. These are the tools underneath the JDK's locks and latches. Read example 2 (interruption) and example 3 (`volatile`) first.

## The problem

Several runners must wait at a gate until the starter opens it. They must not run early, must not be left behind, and must be able to give up.

A loop that checks a flag again and again wastes a processor core. `Thread.sleep` wakes too late or too early. We want a thread to stop, and another thread to wake that very one.

## The idea

**Parking** means a thread takes itself off the processor until someone wakes it. `unpark(thread)` wakes a named thread.

Each thread has one **permit**, like a single coupon. `unpark` gives the thread the coupon. `park` spends it and returns at once. If there is no coupon, `park` waits for one. A thread holds at most one coupon, however many times `unpark` is called.

That means a wake-up sent early is not lost. But `park` can also return when nobody sent anything. The JDK calls this a **spurious** return, and it does not say why a `park` returned. So a thread parks in a loop and checks its own condition each time.

A **gate** is then three steps. Write your name in a queue. Check whether the gate is open. If not, park. The opener sets the flag, then unparks every name in the queue.

## The API at a glance

| Call | What it does | Blocks? |
| --- | --- | --- |
| `LockSupport.park(blocker)` | Waits for a permit; also returns on interrupt or for no reason. `blocker` is shown in thread dumps | Yes |
| `LockSupport.parkNanos(nanos)` | The same, with a time limit | Yes, up to the limit |
| `LockSupport.unpark(thread)` | Gives the thread the permit, waking it if it is parked | No |
| `LockSupport.getBlocker(thread)` | Returns what a parked thread said it waits for | No |
| `Thread.interrupted()` | Returns the interrupt flag and clears it | No |

## Code structure

| Class | What it is for |
| --- | --- |
| `StartGate` | A gate that opens once; built on `LockSupport` |
| `Permits` | Measures two parks after some unparks |
| `Demo` | Runs the permit, interrupt and gate scenarios |

## Code walkthrough

`await` registers first and checks second:

```java
    waiters.add(me);
    try {
      // A loop, not an if: park may return for no reason, or for somebody else's unpark.
      while (!open) {
```

Suppose the gate opens between the check and the park. We are already in the queue, so the opener unparks us, the permit is stored, and the `park` that follows returns at once. If we checked first and registered second, the opener could read the queue before we were in it, and we would sleep for ever.

Inside the loop, the thread looks for an interrupt itself, because `park` will not throw:

```java
        if (Thread.interrupted()) {
          throw new InterruptedException("interrupted at the start gate");
        }
        beforePark.run();
        // Sleep until unparked or interrupted. An unpark that came first is remembered, so this
        // then returns at once. "this" shows up in thread dumps as what we are waiting for.
        LockSupport.park(this);
```

`beforePark` does nothing in normal use. The tests use it to act at exactly this moment.

`open` changes the state first and wakes second:

```java
    open = true;
    // A thread that registers after this point sees the flag and never parks.
    for (Thread waiter : waiters) {
      LockSupport.unpark(waiter);
    }
```

The other order can lose a wake-up: a thread woken before the flag is set parks again, and nobody wakes it a second time. The window is tiny, and the tests here do not show it reliably.

## Picture it

```mermaid
sequenceDiagram
    participant R as runner
    participant G as gate
    participant S as starter
    R->>G: add name to queue
    R->>G: is it open? no
    S->>G: open = true
    S->>R: unpark (permit stored)
    R->>R: park returns at once
    R->>G: is it open? yes
    R->>G: remove name
```

## Run it

```bash
./mvnw -q verify
java -cp examples/target/classes concurrency.ex06_park.Demo
```

Output from one run on Temurin 25.0.5.1, 64-bit x86, 8 cores:

```text
     0 ms [main] one unpark, then park: waited 0 ms
PASS  an early unpark is remembered
   216 ms [main] two unparks, then park: waited 0 ms
   216 ms [main] two unparks, park again: waited 200 ms
PASS  two unparks store only one permit
   221 ms [main] park while interrupted: returned after 0 ms, flag still set: true
PASS  park returns without throwing when interrupted
   226 ms [runner-1] at the gate
   227 ms [runner-2] at the gate
   227 ms [runner-3] at the gate
   227 ms [runner-4] at the gate
   230 ms [main] starter: 4 runners are waiting at the gate
PASS  nobody starts while the gate is closed
   230 ms [runner-4] withdrawn
PASS  the withdrawn runner left
   230 ms [main] starter: go!
   231 ms [runner-1] off!
   231 ms [runner-2] off!
   231 ms [runner-3] off!
PASS  all other runners started
   231 ms [late] at the gate
   231 ms [late] off!
PASS  a late runner passes the open gate
PASS  nobody is left registered at the gate
8 passed, 0 failed
```

What to notice:

- After one `unpark`, `park` did not wait at all.
- After two `unpark` calls, only the first `park` was free. The second waited the full 200 ms.
- An interrupted `park` returned at once and threw nothing. The flag stayed set.
- The order of the runners' lines can differ from run to run.

### sleep, wait, await and park

| | Needs a lock? | Releases a lock? | How it wakes |
| --- | --- | --- | --- |
| `Thread.sleep` | No | No. Locks you hold stay held | Time runs out, or interrupt (throws) |
| `Object.wait` | Yes, that object's monitor | Yes, that monitor only | `notify` or `notifyAll`, interrupt (throws), time limit, or for no reason |
| `Condition.await` | Yes, the `Lock` that made it | Yes, that lock | `signal` or `signalAll`, interrupt (throws), time limit, or for no reason |
| `LockSupport.park` | No | No. Locks you hold stay held | `unpark` (remembered if early), interrupt (does not throw), time limit with `parkNanos`, or for no reason |

A **monitor** is the lock built into every Java object, the one `synchronized` uses.

## Common mistakes

| Mistake | Symptom | Fix |
| --- | --- | --- |
| Parking without a loop | A thread goes on while the condition is still false | `while (!condition) park();` |
| Checking the condition before registering for the wake-up | A thread can sleep for ever, now and then | Register first, then check |
| Expecting `park` to throw when interrupted | The interrupt is ignored, and the loop may spin, because `park` returns at once while the flag is set | Check `Thread.interrupted()` in the loop and react |
| Waking before changing the state | A woken thread sees the old state and parks again | Change the state, then `unpark` |
| Holding a lock while parked | Others who need the lock wait too | Release it first, or use `Condition.await` |

## When to use it, and when not to

Use `LockSupport` only when you build a new synchronizer, which is rare. It is what `ReentrantLock` and `CountDownLatch` are built with.

For everyday code:

- to wait until an event happens once, use `CountDownLatch` (example 10);
- to wait for a condition on shared data, use `synchronized` with `wait` (example 5) or `ReentrantLock` with `Condition` (example 7);
- to hand items from one thread to another, use a `BlockingQueue` (example 12).

`StartGate` is a teaching version. It has no time limit and cannot be closed again.

## Try it yourself

1. Change `while` to `if` in `StartGate.await` and run the tests. Hint: one test wakes a runner on purpose.
2. Add `await(Duration)` that returns `false` if the gate stays closed. Hint: use `parkNanos` and compute the time left on every turn.
3. Move `waiters.add(me)` below `beforePark.run()` and run the tests. Hint: which test opens the gate at that moment?
