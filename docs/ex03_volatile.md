# 3. Visibility and `volatile`

## What you will learn

Why one thread can fail to see what another thread wrote, and how a `volatile` field fixes it. You will also publish a whole set of settings with one volatile reference. Read example 1 (starting and joining threads) first.

## The problem

A background worker should stop when the main thread sets a flag. With a plain `boolean` field the worker may never stop. The main thread did write `true`, but nothing says when, or whether, the worker must look at the field again.

The same happens with settings. A shop reloads its configuration while checkout threads are using it. Readers must see the new settings, and never half old and half new.

## The idea

**Visibility** means whether a write by one thread can be seen by another. Java does not promise it for plain fields. The JVM compiles busy code while the program runs, and the compiled code may read a field once and keep using that value.

Think of a colleague who copied today's price list onto a notepad. You change the list on the wall. They keep reading the notepad.

A **volatile** field is one the thread must really look up on every read, and whose writes every later reader sees. The rule behind it is called **happens-before**: everything a thread did before writing a volatile field is visible to a thread that then reads that new value.

**Publishing** means making an object reachable by other threads. An **immutable** object cannot change after it is built. Build a new immutable object, then publish it with one volatile write. A reader gets the old object or the new one.

## The API at a glance

| Call | What it does | Blocks? |
| --- | --- | --- |
| read of a `volatile` field | Returns the latest value written | No |
| write of a `volatile` field | Makes the value, and what was written before it, visible to later readers | No |
| `record` | A class for data whose fields are final | No |
| `Thread.ofPlatform().daemon()` | Builds a thread that does not keep the JVM alive | No |
| `thread.join(Duration)` | Waits for the thread to end, up to a limit; returns whether it ended | Yes, up to the limit |

## Code structure

| Class | What it is for |
| --- | --- |
| `InvisibleFlagWorker` | Broken: the stop flag is a plain field. It gives up after a set lifetime |
| `VolatileFlagWorker` | Fixed: the stop flag is volatile |
| `ShopConfig` | An immutable record of settings that belong together |
| `ConfigHolder` | Publishes the current `ShopConfig` through a volatile field |
| `Demo` | Runs all three scenarios |

## Code walkthrough

The broken worker has a plain flag:

```java
  // BUG: not volatile, so the worker has no reason to read it more than once.
  private boolean stopRequested;
```

Its loop does nothing but count, so nothing in it makes the thread look at shared memory again:

```java
    // BUG: the compiler may read stopRequested once and loop on that old value.
    while (!stopRequested) {
      count++;
      // About once in a million turns, look at the clock, so that a stuck worker ends by itself.
      if ((count & 0xFFFFF) == 0 && System.nanoTime() - start >= lifetimeNanos) {
        gaveUp = true;
        break;
      }
    }
```

A thread stuck like this cannot be stopped from outside, which is why this teaching version gives up by itself. Real code would have no such exit, and would spin until the program ended.

The fix is one word on the field:

```java
  // FIX: volatile makes the loop read the field again on every turn and see the new value.
  private volatile boolean stopRequested;
```

The settings are a record, and the holder keeps one volatile reference to it:

```java
  // Read and written by any thread. Guarded by: volatile.
  private volatile ShopConfig current;
```

```java
  public void publish(ShopConfig next) {
    // One write swaps all settings together. A reader gets the old record or the new one.
    current = next;
  }
```

A reader calls `current()` once and keeps the record for the whole piece of work:

```java
                    // Read once, then use that record: its fields cannot change under our feet.
                    seen = holder.current();
                    allConsistent[0] &= seen.isConsistent();
```

Two calls in a row could return two different releases. One call cannot.

## Picture it

```mermaid
sequenceDiagram
    participant M as main
    participant W as worker
    M->>W: start()
    loop until the flag is true
        W->>W: read stopRequested
    end
    M->>M: stopRequested = true (volatile write)
    Note over M,W: happens-before
    W->>W: next read sees true
    W-->>M: thread ends, join returns
```

## Run it

```bash
./mvnw -q verify
java -cp examples/target/classes concurrency.ex03_volatile.Demo
```

Output from one run on Temurin 25.0.5.1, 64-bit x86, 8 cores:

```text
     0 ms [main] plain flag: starting the worker
   520 ms [main] plain flag: asking the worker to stop
  1523 ms [main] plain flag: noticed within 1 second: NO
  1523 ms [main] plain flag: this can vary between runs and JVMs; either way the code is wrong
  3021 ms [main] plain flag: worker ended by giving up
  3021 ms [main] volatile flag: starting the worker
  3522 ms [main] volatile flag: asking the worker to stop
  3523 ms [main] volatile flag: noticed within 1 second: yes
PASS  the volatile worker stopped within 1 second
  3546 ms [checkout] config: checkout now uses ShopConfig[version=100000, maxOrders=1000000, timeoutMillis=10000000]
PASS  the reader saw the last release
PASS  every record the reader saw was consistent
3 passed, 0 failed
```

What to notice:

- The plain flag went unseen for a whole second. The worker ended only because it gave up.
- **This can vary.** Another JVM, processor or option may notice the flag. Running with `-Xint`, which switches the compiler off, is one way to see "yes". A run that notices does not make the code correct.
- The volatile worker stopped almost at once.

## Common mistakes

| Mistake | Symptom | Fix |
| --- | --- | --- |
| Believing `volatile` makes `count++` safe | Counts come out too low when several threads add | `count++` is a read, an add and a write, and another thread can act between them. Use an atomic class or a lock (examples 4 and 9) |
| "Fixing" the hang by adding a print statement in the loop | The worker seems to stop, until the print is removed | Printing takes a lock inside, which can force the field to be read again. The language promises nothing about your flag. Make the field volatile |
| Making the settings' fields changeable, with a volatile reference to the object | Readers see a mix of old and new values | Keep the object immutable, and publish a new one |
| Calling `current()` twice in one piece of work | The two calls can return different releases | Read once into a local variable |

## When to use it, and when not to

Use `volatile` for a flag or a reference that one thread writes and others read, where the new value does not depend on the old one.

Do not use it when:

- the new value is computed from the old one: use `AtomicInteger`, `LongAdder` or `AtomicReference` (example 9);
- several fields must change together and cannot be replaced as one object: use a lock (examples 4 and 7);
- a thread should wait for an event and not spin: use a `CountDownLatch` (example 10) or a blocking queue (example 12);
- you want to stop a task that may be blocked in a wait: use interruption (example 2), because a flag cannot wake a sleeping thread.

## Try it yourself

1. Add `volatile` to the field in `InvisibleFlagWorker` and run the demo. Hint: the "noticed" line and the "ended by" line should both change.
2. Run the demo with `-Xint` and explain the difference. Hint: who decided to read the field only once?
3. Give `ShopConfig` a fourth setting that follows from the version. Hint: `forVersion` and the test of mixed settings both need it.
