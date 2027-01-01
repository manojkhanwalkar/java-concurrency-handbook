# Example 1: Starting and joining threads

## What you will learn

How to start a thread, wait for it to end, and collect what it produced. A **thread** is one line of
execution inside a program; a program can have many, and they run at the same time or take turns.
This is the first example, so there is nothing to read before it.

## The problem

You are making breakfast: coffee, eggs and toast. Most of the time goes on waiting for a kettle, a
pan and a toaster. One cook who does the dishes one after another waits 300 ms, then 500 ms, then
200 ms: a full second. The waits do not depend on each other, so they could all happen at once.

## The idea

Give each dish to its own cook. You call out the three orders, then stand at the counter until each
cook has handed over a plate. Calling out an order is **starting** a thread. Standing at the counter
until a cook is done is **joining** it. The breakfast then takes about as long as the slowest dish.

Two more words. A **daemon** thread is a helper that does not keep the program running: when all
other threads have ended, the JVM (the Java virtual machine, which runs your program) exits and cuts
the helper off. An **uncaught-exception handler** is code that runs when an exception escapes from a
thread.

## The API at a glance

| Method | What it does | Blocks? |
| --- | --- | --- |
| `Thread.ofPlatform()` | Returns a builder for a platform thread, one backed by the operating system | No |
| `name(...)` | Names the thread, for logs and thread dumps | No |
| `daemon(true)` | Marks the thread as a daemon | No |
| `uncaughtExceptionHandler(...)` | Sets what runs if an exception escapes | No |
| `start(runnable)` | Creates and starts a new thread | No |
| `unstarted(runnable)` | Creates a thread without starting it | No |
| `thread.join(Duration)` | Waits for the thread to end; returns `false` if it has not | Yes, up to the limit |
| `thread.getState()` | Tells what the thread is doing: `NEW`, `RUNNABLE`, `TIMED_WAITING`, `TERMINATED` and others | No |

## Code structure

| Class | What it is for |
| --- | --- |
| `BreakfastKitchen` | Makes the breakfast sequentially or with one thread per dish; starts the dishwasher |
| `BreakfastKitchen.Dish`, `Cook`, `Breakfast` | A dish and its time, the work of cooking it, and the result |
| `Demo` | Tells the story and checks each claim |

## Code walkthrough

`makeSequentially()` is an ordinary loop on the caller's thread:

```java
for (Dish dish : menu) {
  // Nothing else happens until this dish is done: the next one cannot even begin.
  ready.add(prepare(dish));
}
```

`makeInParallel()` builds and starts one thread per dish. Each thread writes its plate into its own
slot of an array:

```java
Thread thread =
    Thread.ofPlatform()
        .name("cook-" + dish.name())
        // An exception that leaves a thread does not reach the caller. Without a handler
        // it is only printed; with one we can record it. It runs on the failing thread,
        // before that thread ends, so join() returns after the failure is recorded.
        .uncaughtExceptionHandler((failed, error) -> {
          Log.line("failed: " + error.getMessage());
          failures.put(dish.name(), error);
        })
        .start(() -> {
          try {
            plates[slot] = prepare(dish);
          } catch (InterruptedException e) {
            // A cook may give up like this on its own, so record it as a failure too.
            failures.put(dish.name(), e);
            // run() cannot throw this, so put the flag back and end the thread.
            Thread.currentThread().interrupt();
          }
        });
```

Then it joins them all. The time limit is for the whole breakfast, so each join gets what is left:

```java
long deadline = System.nanoTime() + limit.toNanos();
for (Thread thread : cooks) {
  // join() blocks until the thread ends. The limit is shared, so each join gets what is left.
  if (!thread.join(Duration.ofNanos(deadline - System.nanoTime()))) {
    throw new IllegalStateException(
        thread.getName() + " still working after " + limit.toMillis() + " ms");
  }
}
```

Only after the joins does the caller read the array. `join` does more than wait: once it returns,
everything the joined thread wrote is visible to you. On every way out, a `finally` block asks every
cook that is still working to stop, by interrupting it, and waits up to a second for each. A cook that
ignores the request keeps running, and keeps the program running too, because it is not a daemon.
[Example 2](ex02_interrupt.md) explains interruption.

## Picture it

```mermaid
sequenceDiagram
    participant M as main
    participant C as cook-coffee
    participant E as cook-eggs
    participant T as cook-toast
    M->>C: start
    M->>E: start
    M->>T: start
    M->>C: join (waits)
    T-->>T: toast ready after 200 ms
    C-->>M: coffee ready after 300 ms, thread ends
    M->>E: join (waits)
    E-->>M: eggs ready after 500 ms, thread ends
    M->>T: join (returns at once, toast ended long ago)
```

## Run it

```bash
./mvnw -q verify
java -cp examples/target/classes concurrency.ex01_threads.Demo
```

Output of one run on Temurin 25.0.5.1:

```text
     0 ms [main] --- one after another ---
    39 ms [main] start coffee
   347 ms [main] coffee is ready
   348 ms [main] start eggs
   848 ms [main] eggs is ready
   848 ms [main] start toast
  1049 ms [main] toast is ready
  1061 ms [main] took 1015 ms
PASS  one after another takes at least 1000 ms
  1062 ms [main] --- one thread per dish ---
  1086 ms [cook-coffee] start coffee
  1088 ms [cook-eggs] start eggs
  1088 ms [cook-toast] start toast
  1288 ms [cook-toast] toast is ready
  1387 ms [cook-coffee] coffee is ready
  1589 ms [cook-eggs] eggs is ready
  1597 ms [main] took 534 ms
PASS  in parallel takes less than 900 ms
PASS  all three dishes are ready
  1598 ms [main] --- run() is not start() ---
  1608 ms [main] frying an egg
PASS  run() ran on the caller
PASS  the thread is still NEW
  1609 ms [main] --- thread states ---
  1621 ms [main] toaster went through [NEW, TIMED_WAITING, TERMINATED]
PASS  the states were NEW, TIMED_WAITING, TERMINATED
  1622 ms [main] --- one cook fails ---
  1625 ms [cook-coffee] start coffee
  1628 ms [cook-coffee] coffee is ready
  1628 ms [cook-eggs] start eggs
  1629 ms [cook-eggs] failed: no eggs left
PASS  the handler saw the eggs fail
PASS  the coffee was still made
  1635 ms [main] --- daemon thread ---
PASS  the dishwasher is a daemon
PASS  the dishes are not done yet
  1692 ms [main] main ends now, and the JVM will not wait for the dishwasher
10 passed, 0 failed
```

What to notice:

- The first breakfast took about the sum of the times (1015 ms), the second about the longest one
  (534 ms). Your numbers will differ a little.
- The three `start` lines of the second breakfast appear before any `ready` line. Their order can
  change from run to run.
- "frying an egg" was printed by `main`, not by `never-started`.
- "dishes are clean" never appears: the program ended while the dishwasher was still washing.

## Common mistakes

| Mistake | Symptom | Fix |
| --- | --- | --- |
| Calling `run()` instead of `start()` | The work runs on your own thread, one piece after another, and the thread stays `NEW` | Call `start()` |
| Reading a result before `join()` | The value is sometimes missing or stale, depending on timing | Join first, then read; check what `join` returned |
| Relying on a daemon thread to finish its work | The work is cut off when the program ends: files half written, messages unsent | Use a normal thread, or join the daemon before you finish |

The `run()` mistake is in `Demo`:

```java
// BUG: run() starts no thread. It blocks the caller until the lambda returns.
thread.run();
```

## When to use it, and when not to

Start a thread by hand when you have a small, fixed number of jobs and want to see exactly what
happens. In most programs, prefer something higher up:

- An **executor** reuses a set of threads and hands you results and exceptions through a `Future`
  (example 15).
- **Virtual threads** are cheap threads for work that mostly waits (example 20).
- **`CompletableFuture`** chains steps without joining by hand (example 18).

## Try it yourself

1. Add a fourth dish that takes 800 ms. Predict both times before you run it. *Hint: sum against
   maximum.*
2. Move the `joinAll` call inside the `for` loop, so that each thread is joined right after it starts.
   What happens to the time? *Hint: when can the second cook start?*
3. Remove `.daemon(true)` from the dishwasher, and remove the check "the dishwasher is a daemon"
   from `Demo`, which would now fail and end the program at once. Run the demo. What changes at the
   end? *Hint: who is the JVM waiting for now?*
