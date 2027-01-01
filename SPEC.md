# Java concurrency: tutorial handbook and build spec

Build 25 small, independently runnable Java examples that teach when and how to use the JDK’s concurrency tools, from raw threads to virtual threads and structured tasks. This document is the complete requirements spec: Claude Code should be able to create the project, code, tests and guides from it alone.

## Scope and rules for the coding agent

The reader is a Java developer who can write everyday code but finds concurrency hard to reason about. Every example answers three questions: what problem does this tool solve, how do I use it correctly, and what goes wrong if I don’t?

1. **Teach use, not internals.** Use the JDK’s own classes. Do not reimplement locks, queues or executors, except where a spec asks for a tiny teaching version.
2. **Every example runs alone.** Each has its own `main`, tests and guide. No example imports another example’s package.
3. **Show the mistake, then the fix.** Where a spec lists a `Broken` class, build it, label it clearly and demonstrate the failure safely.
4. **Keep each example small.** Aim for under 300 lines of main code, comments excluded. The capstone may be larger.
5. **Prefer realistic stories.** Use orders, reports, price lookups and the like instead of `Foo` and `Bar`. Never call real external services; simulate them.
6. **Write original code and text.** Do not copy from books, blogs, Javadoc or other repositories.
7. **If this spec looks wrong, stop and report it.** Record agreed changes in `DEVIATIONS.md`.

Out of scope: building lock-free algorithms, reactive libraries, frameworks such as Spring, and publishable performance numbers.

## Which tool for which job

Start with the highest-level tool that fits; drop to a lower level only when you must. Put this table in the project README.

| You need to… | Reach for | Example |
| --- | --- | --- |
| Run many tasks that mostly wait on I/O | Virtual threads | 20, 21 |
| Run CPU-heavy tasks | A fixed-size executor | 15, 16 |
| Split one big computation into pieces | Fork/join or parallel streams | 19 |
| Fork a few related subtasks and fail as a unit | Structured concurrency (preview) | 23 |
| Chain asynchronous steps | `CompletableFuture` | 18 |
| Run something later or repeatedly | `ScheduledExecutorService` | 17 |
| Hand work from one thread to another | `BlockingQueue` | 12, 13 |
| Share a map between threads | `ConcurrentHashMap` | 14 |
| Update one number or reference | Atomics, `LongAdder` | 9 |
| Publish a flag or an immutable object | `volatile` | 3 |
| Protect several fields together | `synchronized` or `ReentrantLock` | 4, 7 |
| Allow many readers, few writers | `ReadWriteLock`, `StampedLock` | 8 |
| Wait for others to finish or arrive | Latch, barrier, phaser | 10 |
| Limit how many run at once | `Semaphore` | 11 |
| Pass request data down the call chain | `ScopedValue` | 22 |
| Build a new synchronizer | `LockSupport`, rarely | 6 |

### Status of the newer features

The project targets **JDK 25**, the current long-term support release. “Fiber” was the early project name for what shipped as the *virtual thread*; use the shipped name throughout.

| Feature | Status | How this project treats it |
| --- | --- | --- |
| Virtual threads | Final since JDK 21 | Used freely |
| Virtual threads and `synchronized` | Blocking inside `synchronized` no longer pins the carrier thread ([JEP 491](https://openjdk.org/jeps/491), in JDK 25) | Taught in example 21 |
| Scoped values | Final since JDK 25 ([JEP 506](https://openjdk.org/jeps/506)) | Used freely |
| Structured concurrency | Preview in JDK 25, and still preview in JDK 27 ([status](https://www.danvega.dev/blog/java-structured-concurrency-jdk-27)) | Isolated in its own module, example 23 only |

Many online articles describe an older structured concurrency API. Follow the [JDK 25 Javadoc](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/StructuredTaskScope.html), and expect small code changes when moving to a later JDK.

## Project setup

A two-module Maven project on JDK 25 with no runtime dependencies. JUnit 5 is the only test dependency; use its current stable release.

```text
java-concurrency-handbook/
  pom.xml                       parent: Java 25, shared plugin versions
  mvnw, mvnw.cmd                Maven wrapper, so nobody has to install Maven
  README.md                     which tool for which job, index of examples, how to run
  SPEC.md                       this document
  docs/                         one guide per example, ex01_threads.md ... ex25_quotes.md
  .github/workflows/ci.yml      build and test on every push and pull request
  examples/                     module with 24 examples and the shared code
    src/main/java/concurrency/common/
    src/main/java/concurrency/ex01_threads/  ...  ex25_quotes/
    src/test/java/concurrency/  same packages
  preview/                      module with example 23 only, built with --enable-preview
    src/main/java/concurrency/ex23_structured/
```

The `preview` module exists because preview features tie compiled classes to one exact JDK version. Keeping them apart leaves the other 24 examples free of that limit. It depends on `examples` only for `concurrency.common`.

### Each example contains

- **Implementation classes**, named in the example’s spec.
- **`Demo.java`** with a `main` method that tells the story step by step on the console, finishes in under 10 seconds, and exits non-zero if a check fails.
- **Tests** for the behaviour the spec lists.
- **A Markdown guide** in `docs/`, named after the package.
- **`package-info.java`** with a two-sentence summary and the path of the guide.

### Commands that must work

```bash
./mvnw -q verify                                                      # build and all tests
java -cp examples/target/classes concurrency.ex12_blockingqueue.Demo  # one example
java --enable-preview -cp preview/target/classes:examples/target/classes concurrency.ex23_structured.Demo
java -cp examples/target/classes concurrency.RunAll                   # every demo, one process each, with a summary
```

The README also gives the Windows form of the third command, which separates paths with `;` instead of `:`.

### IntelliJ and GitHub

- Every demo must run from the green arrow beside its `main` method once the Maven project is imported with a JDK 25 SDK. Example 23 also needs the preview language level and the `--enable-preview` VM option; explain both in its guide.
- Commit shared run configurations for example 23 and `RunAll` in `.run/`. Ignore the rest of `.idea/`, plus `target/`.
- The CI workflow uses Temurin JDK 25 on Ubuntu, runs `./mvnw -q verify`, and stops after 15 minutes.
- Create the repository as **private**. The owner decides when to make it public and which licence to add.

### Coding conventions

- Java 25 language level. Use records for data. No preview features outside the `preview` module.
- Close every executor with try-with-resources unless the example is about shutdown itself.
- Name every platform thread and thread pool, because names make logs and thread dumps readable.
- Never swallow `InterruptedException`. Rethrow it, or restore the flag with `Thread.currentThread().interrupt()`.
- Give every wait in demos and tests a timeout, so a bug fails instead of hanging.

## Comments and guides

The code and its guide must each make sense alone. Someone reading only the source should understand it, and someone reading only the guide should learn the concept.

### Comments in the code

Comment generously, for a reader who knows Java but is new to concurrency.

- **Class header:** the problem, the idea in two or three plain sentences, which threads use the class, and a link to its guide.
- **Shared fields:** which threads touch the field, and what protects it. Use the form `// Guarded by: lock`.
- **Methods:** Javadoc saying what the method does, whether it can block, for how long, and what interruption does.
- **Inside methods:** a comment before each logical step. Explain every acquire, release, wait, signal, submit, join and cancel: why it is here, what other threads may be doing now, and what would break without it.
- **Broken versions:** mark the faulty line with `// BUG:` and the repaired line in the fixed class with `// FIX:`.
- **Demos and tests:** say what the scenario proves.

Explain why, not only what, and do not restate syntax. This is the expected density:

```java
/**
 * Removes and returns the oldest item, waiting while the buffer is empty.
 * Blocks without limit; throws InterruptedException if the thread is interrupted.
 */
public synchronized E take() throws InterruptedException {
    // Use a loop, not an if. When we wake up, another consumer may already have
    // taken the item, and Java also allows a thread to wake for no reason.
    while (items.isEmpty()) {
        // wait() releases the lock while we sleep. Without that, no producer
        // could enter put(), and we would wait for ever.
        wait();
    }

    // We hold the lock again and know there is an item, so this is safe.
    E item = items.removeFirst();

    // Space is now free. Wake everyone, because producers and consumers wait on
    // the same lock, and notify() could wake only another consumer.
    notifyAll();
    return item;
}
```

### Guide for each example

Write one Markdown guide per example in `docs/`, such as `docs/ex12_blockingqueue.md`. Use short sentences and plain words, and define every term on first use. Use these sections, in this order:

1. **What you will learn:** two or three sentences, and which examples to read first.
2. **The problem:** a realistic situation, and what goes wrong without this tool.
3. **The idea:** the concept in everyday terms, with an analogy where one truly fits, before any code.
4. **The API at a glance:** a small table of the methods used, what each does and whether it blocks.
5. **Code structure:** a table of the example’s classes and what each is for.
6. **Code walkthrough:** the main methods step by step, with short excerpts from the real code.
7. **Picture it:** a Mermaid diagram, usually a sequence diagram with one lane per thread.
8. **Run it:** the command, output from a real run, and what to notice in it.
9. **Common mistakes:** the pitfalls from this spec, each with its symptom and fix.
10. **When to use it, and when not to:** alternatives in the JDK and how to choose.
11. **Try it yourself:** two or three exercises, with hints.

Excerpts and output must match the final code, so write each guide after its example passes its tests.

## Common code

Keep the shared code tiny, so that a reader can learn it in five minutes. Build and test it first.

| Class | Responsibility |
| --- | --- |
| `Log` | Prints a line with elapsed milliseconds and the current thread’s name, marking virtual threads. This makes the interleaving visible |
| `Simulate` | `io(ms)` sleeps like a slow network call; `cpu(ms)` keeps a core busy. Both respond to interruption |
| `Together` | Runs a task on N threads released at the same instant, waits with a timeout, and rethrows the first failure |
| `Await` | `until(condition, timeout)` polls a condition and fails with a clear message |
| `Check` | Prints pass or fail for a demo’s claims and sets the exit code |

### Rules for testing concurrent code

- Do not use `Thread.sleep` to guess that something has happened. Use a latch, a future or `Await.until`.
- Put a JUnit timeout on every test. Make it generous: 10 seconds, not 200 milliseconds.
- Test timing only by order of magnitude, such as “1,000 one-second waits finish in under 10 seconds”.
- A race may not appear on every run. Tests for `Broken` classes must not fail the build when the bug hides. The demo reports what it saw, and the guide explains why results vary.
- Test the fixed version hard: many threads, many rounds, exact totals.
- Leave nothing running. Each test closes its executors and releases any thread it blocked.

## Example catalog

The order is a learning path: each part builds on the one before, though every example still runs alone.

| # | Example | Package | Main tools | Level |
| --- | --- | --- | --- | --- |
| 1 | Starting and joining threads | `ex01_threads` | `Thread`, `Thread.Builder` | Intro |
| 2 | Interruption and cancellation | `ex02_interrupt` | `interrupt`, `InterruptedException` | Intro |
| 3 | Visibility and `volatile` | `ex03_volatile` | `volatile`, immutable records | Core |
| 4 | Race conditions and `synchronized` | `ex04_synchronized` | `synchronized` | Intro |
| 5 | Wait and notify | `ex05_waitnotify` | `wait`, `notifyAll` | Core |
| 6 | Park and unpark | `ex06_park` | `LockSupport` | Advanced |
| 7 | Explicit locks and conditions | `ex07_reentrantlock` | `ReentrantLock`, `Condition` | Core |
| 8 | Read-write and optimistic locks | `ex08_readwrite` | `ReentrantReadWriteLock`, `StampedLock` | Core |
| 9 | Atomics and adders | `ex09_atomics` | `AtomicInteger`, `AtomicReference`, `LongAdder` | Core |
| 10 | Latches, barriers and phasers | `ex10_coordination` | `CountDownLatch`, `CyclicBarrier`, `Phaser` | Core |
| 11 | Semaphores and exchangers | `ex11_semaphore` | `Semaphore`, `Exchanger` | Core |
| 12 | Producer–consumer | `ex12_blockingqueue` | `ArrayBlockingQueue` | Intro |
| 13 | Specialised queues | `ex13_specialqueues` | `PriorityBlockingQueue`, `DelayQueue`, `SynchronousQueue`, `LinkedTransferQueue` | Core |
| 14 | Concurrent collections | `ex14_collections` | `ConcurrentHashMap`, `CopyOnWriteArrayList` | Core |
| 15 | Executors and futures | `ex15_executors` | `ExecutorService`, `Future` | Intro |
| 16 | Sizing and protecting a pool | `ex16_threadpool` | `ThreadPoolExecutor` | Core |
| 17 | Scheduled work | `ex17_scheduled` | `ScheduledExecutorService` | Core |
| 18 | Asynchronous pipelines | `ex18_completablefuture` | `CompletableFuture` | Core |
| 19 | Fork/join and parallel streams | `ex19_forkjoin` | `ForkJoinPool`, `RecursiveTask` | Core |
| 20 | Virtual threads | `ex20_virtual` | `Thread.ofVirtual`, per-task executor | Core |
| 21 | Virtual threads in practice | `ex21_virtualpractice` | Virtual threads, `Semaphore` | Advanced |
| 22 | From `ThreadLocal` to `ScopedValue` | `ex22_scopedvalue` | `ThreadLocal`, `ScopedValue` | Advanced |
| 23 | Structured concurrency | `ex23_structured` | `StructuredTaskScope` (preview) | Advanced |
| 24 | Finding deadlocks and stuck threads | `ex24_diagnosis` | `jcmd`, `ThreadMXBean`, Flight Recorder | Core |
| 25 | Capstone: travel quote service | `ex25_quotes` | Seven or more of the above | Capstone |

## Example specifications

Each spec gives the story, what to build, what the demo shows, what the tests check, and the mistakes the guide must explain. The code sketches and the less obvious behaviours below were checked on JDK 25 on a 2-core Linux machine.

## Part A: Threads and low-level primitives

### 1. Starting and joining threads

- **Story:** Prepare a breakfast order: coffee, eggs and toast, first one after another, then in parallel.
- **Build:** `BreakfastKitchen` with `makeSequentially()` and `makeInParallel()`.
- **Covers:** `Thread.ofPlatform().name(...).start(...)`, `join(Duration)`, daemon threads, thread states, and an uncaught-exception handler.
- **Demo:** Print both timelines. Then show that calling `run()` directly starts no thread, by printing the thread name.
- **Tests:** The parallel version takes roughly as long as the slowest item. An exception in one thread reaches its handler and does not stop the others.
- **Common mistakes:** Calling `run()` instead of `start()`. Reading a result before `join()`. Relying on a daemon thread to finish its work.

### 2. Interruption and cancellation

- **Story:** A user cancels a long report while it is being generated.
- **Build:** `ReportJob`, which computes in chunks and also sleeps, and `StubbornJob` (`Broken`), which swallows the interrupt.
- **Covers:** Interruption is a polite request, not a kill. A blocking call throws `InterruptedException` and clears the flag; computing code must check the flag itself.
- **Demo:** Cancel `ReportJob` while it sleeps, then while it computes. Then show `StubbornJob` ignoring the request.
- **Tests:** The job stops promptly in both cases and cleans up its partial file. The interrupt flag is restored when a method cannot rethrow.
- **Common mistakes:** An empty `catch (InterruptedException e)`. Using a plain boolean flag that a sleeping thread never checks.

### 3. Visibility and `volatile`

- **Story:** A background worker should stop when the main thread sets a flag, but may never notice.
- **Build:** `InvisibleFlagWorker` (`Broken`), `VolatileFlagWorker`, and `ConfigHolder`, which publishes an immutable record through a volatile field.
- **Demo:** Run the broken worker as a daemon thread with an empty counting loop. Report whether it noticed the flag within one second. On most JVMs it does not, because the compiled loop stops re-reading the field. Say plainly that the result can vary.
- **Tests:** The volatile worker always stops. Readers of `ConfigHolder` never see a half-updated configuration.
- **Common mistakes:** Believing `volatile` makes `count++` safe. “Fixing” the bug by adding a print statement, which only hides it.

### 4. Race conditions and `synchronized`

- **Story:** Several tills sell tickets for the same concert.
- **Build:** `RacyTicketOffice` (`Broken`), `SafeTicketOffice`, and `TwoLockOffice` (`Broken`), where methods guard the same data with different locks.
- **Demo:** Sell tickets from 8 threads and print how many were oversold or lost. Draw the interleaving that causes it.
- **Tests:** The safe office sells exactly the stock over 100 rounds. A synchronized method can call another on the same object, which shows that the lock is reentrant.
- **Common mistakes:** Locking writes but not reads. Locking on a public object, a `String` or a boxed number. Checking stock and selling in two separate locked steps.

### 5. Wait and notify

- **Story:** A small kitchen hatch holds at most four plates between cooks and waiters.
- **Build:** `KitchenHatch<E>`, a bounded buffer using only `synchronized`, `wait` and `notifyAll`. The `take` method under “Comments in the code” is the model; `put` mirrors it.
- **Demo:** Slow waiters make the cooks wait, then the reverse. The log shows who waits and who wakes whom.
- **Tests:** 4 producers and 4 consumers move 80,000 items with the right total. An interrupted waiter leaves cleanly.
- **Common mistakes:** Using `if` instead of `while`. Calling `wait` without holding the lock. Using `notify` when different kinds of thread wait on one lock.
- **Say clearly:** In real code, use a `BlockingQueue` (example 12). This example shows what one does for you.

### 6. Park and unpark

- **Story:** Runners wait at a gate until the starter opens it.
- **Build:** `StartGate`, a tiny synchronizer built on `LockSupport`.

```java
private volatile boolean open;
private final Queue<Thread> waiters = new ConcurrentLinkedQueue<>();

void await() throws InterruptedException {
    Thread me = Thread.currentThread();
    waiters.add(me);                 // register BEFORE checking, or we could miss the opening
    try {
        while (!open) {              // park may return for no reason, so always re-check
            if (Thread.interrupted()) throw new InterruptedException();
            LockSupport.park(this);
        }
    } finally {
        waiters.remove(me);
    }
}

void open() {
    open = true;                     // change the state first, then wake the waiters
    for (Thread t : waiters) LockSupport.unpark(t);
}
```

- **Demo:** Show that `unpark` before `park` is remembered, so the park returns at once. Show that two early unparks still store only one permit.
- **Tests:** 3,000 rounds that race `await` against `open`, with nobody left waiting. An interrupted waiter throws.
- **Common mistakes:** Parking without a loop. Checking the state before registering. Assuming `park` throws when interrupted; it just returns.
- **Guide must include:** A table comparing `sleep`, `wait`, `Condition.await` and `park`: whether each needs a lock, whether it releases one, and how it wakes.

## Part B: Locks, atomics and coordination

### 7. Explicit locks and conditions

- **Story:** Transfer money between two accounts while other transfers run in the opposite direction.
- **Build:** `DeadlockingBank` (`Broken`), `OrderedBank`, which always locks the lower account id first, and `TimedBank`, which uses `tryLock` with a timeout. Also `ConditionBuffer`, which is example 5 rewritten with `notFull` and `notEmpty` conditions.
- **Demo:** Force the deadlock with a latch so that it happens every time, using daemon threads. Then run both fixes on the same workload.
- **Tests:** The total balance never changes. Both fixes complete. `lockInterruptibly` responds to interruption.
- **Common mistakes:** Forgetting to unlock in `finally`. Calling `lock()` inside the `try`, so a failed lock leads to a wrong unlock. Retrying `tryLock` without a random pause.
- **Guide must include:** When `synchronized` is still the better choice.

### 8. Read-write and optimistic locks

- **Story:** A price list is read constantly and updated rarely.
- **Build:** `RwPriceList` using `ReentrantReadWriteLock`, and `OptimisticPriceList` using `StampedLock`.
- **How it works:** An optimistic read takes no lock. Copy the fields into local variables, then call `validate`. If it fails, take a real read lock and read again.
- **Demo:** Many readers and one writer. Print how often optimistic reads succeeded and how often they fell back.
- **Tests:** Bid and ask prices are always from the same update. Downgrading from write to read lock works. `tryLock` on the write lock while holding the read lock times out.
- **Common mistakes:** Trying to upgrade a read lock, which deadlocks with yourself. Using values before `validate`. Expecting `StampedLock` to be reentrant.
- **Guide must include:** Read-write locks help only when reads are long and writes are rare. Measure before choosing one.

### 9. Atomics and adders

- **Story:** Count page views and keep the highest bid in an auction.
- **Build:** `PageViews` with `AtomicLong` and `LongAdder` versions, and `HighestBid`, which holds an immutable `Bid` record in an `AtomicReference`.
- **Covers:** `incrementAndGet`, `updateAndGet`, `accumulateAndGet`, and one hand-written compare-and-set loop.
- **Demo:** Two bidders race; print the failed attempt and the retry. Print counter throughput labelled “indicative only”.
- **Tests:** Exact counts. The highest bid always wins, and a tie keeps the earlier bid.
- **Common mistakes:** Combining two atomics and expecting the pair to be atomic. Side effects in the update function, which may run more than once. Treating `LongAdder.sum()` as an exact reading during updates.

### 10. Latches, barriers and phasers

- **Story:** A relay race: everyone starts together, regroups after each lap, and the number of runners can change.
- **Build:** `RaceStart` (`CountDownLatch`), `LapRegroup` (`CyclicBarrier` with a barrier action) and `OpenRace` (`Phaser`, where runners join and leave).
- **Demo:** One race with each tool, with a clear log of who waits for whom.
- **Tests:** Nobody starts lap 2 before everyone finishes lap 1. The barrier action runs once per lap. One interrupted runner breaks the barrier for the others, and they see `BrokenBarrierException`.
- **Common mistakes:** Counting down outside `finally`, so one failure blocks everyone. Trying to reuse a latch. A thread count that does not match the barrier size.
- **Guide must include:** A table: reusable or not, fixed or changing parties, and who waits.

### 11. Semaphores and exchangers

- **Story:** A car park with three spaces, and two workers who swap full and empty crates.
- **Build:** `CarPark` (`Semaphore`), `ConnectionPool` (semaphore plus a queue of simulated connections, returned through `AutoCloseable`) and `CrateSwap` (`Exchanger`).
- **Demo:** Ten cars arrive; print occupancy over time. One driver gives up after a timed `tryAcquire`.
- **Tests:** Occupancy never exceeds three. A failing user of the pool still returns the connection. Closing a connection twice does not add an extra permit.
- **Common mistakes:** Releasing a permit that was never acquired, which silently raises the limit. Placing `acquire` inside the `try` whose `finally` releases.

## Part C: Queues and concurrent collections

### 12. Producer–consumer

- **Story:** A web shop accepts orders quickly and packs them more slowly.
- **Build:** `OrderPipeline` with an `ArrayBlockingQueue`, several producers and consumers, and a clean shutdown using one “end” marker per consumer.
- **Covers:** The four ways to insert and remove: throw, return a value, block, or time out. Also *backpressure*: a full queue slows the producers down.
- **Demo:** Run with a queue of 5 and print its size over time. Then use `offer` with a timeout to reject orders when overloaded.
- **Tests:** Every order is packed exactly once. The queue never exceeds its capacity. All consumers stop.
- **Common mistakes:** An unbounded queue, which hides overload until memory runs out. Sending one end marker for several consumers. Using `size()` or `isEmpty()` to decide whether to take.

### 13. Specialised queues

- **Story:** A hospital desk, a reminder service and a direct handover each need a different kind of queue.
- **Build:** Four small classes:
  - `TriageDesk` (`PriorityBlockingQueue`): most urgent first, then order of arrival.
  - `ReminderService` (`DelayQueue`): items become available only when due.
  - `DirectHandover` (`SynchronousQueue`): no storage, so a put waits for a take.
  - `ConfirmedDelivery` (`LinkedTransferQueue`): the sender can wait until the item is received.
- **Demo:** One short scene per queue.
- **Tests:** Patients of equal urgency keep arrival order. No reminder arrives early. `offer` on the handover fails when nobody is waiting. `transfer` returns only after the receiver takes the item.
- **Common mistakes:** Expecting the priority queue to keep arrival order without a sequence number, or to iterate in sorted order. Forgetting that it is unbounded.
- **Guide must include:** A table for choosing among all the blocking queues, including `LinkedBlockingQueue`.

### 14. Concurrent collections

- **Story:** Count words across many documents, and notify listeners while others subscribe.
- **Build:** `WordCounter` using `ConcurrentHashMap.merge`, `RacyWordCounter` (`Broken`) using `get` then `put`, `EventBus` using `CopyOnWriteArrayList`, and `Leaderboard` using `ConcurrentSkipListMap`.
- **Demo:** Compare totals from both counters. Unsubscribe a listener during a notification.
- **Tests:** `WordCounter` matches a sequential count. The event bus never throws `ConcurrentModificationException`. The leaderboard stays sorted under updates.
- **Common mistakes:** Two safe calls do not make one safe action. Changing the same map inside `computeIfAbsent`, which can throw `IllegalStateException: Recursive update`. Slow work inside `compute`, which blocks other keys. Using copy-on-write for frequently changed data.

## Part D: Executors, futures and fork/join

### 15. Executors and futures

- **Story:** Resize a batch of photos with a small team of workers.
- **Build:** `PhotoBatch`, using a fixed pool, `submit`, `invokeAll`, `invokeAny` and a timed `Future.get`. Also `GracefulShutdown`, a helper that tries `shutdown`, waits, then calls `shutdownNow`.
- **Covers:** `Runnable` and `Callable`, and that `ExecutorService` is `AutoCloseable`: closing waits for submitted tasks to finish.
- **Demo:** Process 20 photos with 4 workers. Let one fail and show where the exception appears.
- **Tests:** Results keep the submission order from `invokeAll`. A failure arrives as `ExecutionException` with the right cause. No tasks are accepted after shutdown. `shutdownNow` interrupts running tasks.
- **Common mistakes:** Calling `submit` and never checking the future, so the exception vanishes. By contrast, `execute` passes it to the thread’s handler. Creating a new pool per request. Submitting a task that waits for another task in the same full pool.

### 16. Sizing and protecting a pool

- **Story:** A payment service must stay responsive when traffic spikes.
- **Build:** `PaymentPool`, a `ThreadPoolExecutor` with a bounded queue, named threads and a rejection policy, plus `PoolMonitor`, which prints active threads, queue length and completed tasks.
- **The surprising rule:** Extra threads are added only when the queue is *full*. Show it with 2 core threads, 4 maximum and a queue of 3, submitting 9 tasks that all block:

| Task | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Outcome | New thread | New thread | Queued | Queued | Queued | New thread | New thread | Rejected | Rejected |
| Pool size | 1 | 2 | 2 | 2 | 2 | 3 | 4 | 4 | 4 |

- **Demo:** Print that table from a live pool, then run the same burst with each of the four built-in rejection policies.
- **Tests:** Assert the exact pool sizes above. `CallerRunsPolicy` runs the task on the submitting thread.
- **Common mistakes:** Setting a maximum size with an unbounded queue, where the maximum never applies. Discarding work silently.
- **Guide must include:** A starting rule for sizing. For CPU work, use about one thread per core. For I/O-heavy work, use virtual threads with a limit instead (example 21).

### 17. Scheduled work

- **Story:** Poll a sensor, refresh a cache and send a reminder.
- **Build:** `SensorPoller`, `CacheRefresher`, and `SafeTask`, a wrapper that logs exceptions so that a repeating task survives them.
- **Covers:** `schedule`, `scheduleAtFixedRate` (measured start to start) and `scheduleWithFixedDelay` (measured end to start).
- **Demo:** Draw text timelines of both repeat modes with a task that sometimes overruns. Then show a repeating task that throws on its third run and silently stops.
- **Tests:** An unwrapped task runs exactly 3 times and its future is done. A wrapped one continues. Cancelling stops later runs. Runs of one task never overlap.
- **Common mistakes:** Letting an exception end the schedule unnoticed. Long tasks on a single-threaded scheduler, which delay all the others. Using the old `Timer` class.

### 18. Asynchronous pipelines

- **Story:** Build a product page from price, stock and reviews, each from a different slow service.
- **Build:** `ProductPage`, using `supplyAsync`, `thenApply`, `thenCompose`, `thenCombine`, `allOf`, `exceptionally`, `handle`, `orTimeout` and `completeOnTimeout`.
- **Demo:** Load the page normally, then with reviews too slow (show a default), then with the price service failing (show an error page).
- **Tests:** Independent calls overlap. Each fallback works. A failure in any step reaches the end of the chain with its cause intact.
- **Common mistakes:**
  - Running blocking calls on the shared common pool. Pass your own executor.
  - Calling `join` inside a stage.
  - Expecting `cancel(true)` to interrupt the work. It only completes the future, and the task runs on.
  - Expecting `completeOnTimeout` to stop the slow task. Closing its executor still waits for it.
- **Guide must include:** A table mapping each method to its everyday meaning, such as “then transform”, “then start another call” and “combine two”.

### 19. Fork/join and parallel streams

- **Story:** Add up a year of sales figures by splitting the work in half again and again.
- **Build:** `SalesSum` (`RecursiveTask`), `ParallelMergeSort` (`RecursiveAction`), and the same sum as a parallel stream.

```java
protected Long compute() {
    if (high - low <= THRESHOLD) return sumDirectly();
    int mid = (low + high) >>> 1;
    var left  = new SalesSum(data, low, mid);
    var right = new SalesSum(data, mid, high);
    left.fork();                          // hand the left half to another worker
    long rightSum = right.compute();      // do the right half ourselves
    return rightSum + left.join();        // then collect the left half
}
```

- **Demo:** Try thresholds of 100, 10,000 and the whole array. Print times labelled “indicative only”, and explain work stealing with a diagram.
- **Tests:** Results equal the sequential ones for empty, single-item and large inputs.
- **Common mistakes:** Calling `left.join()` before `right.compute()`, which removes the parallelism. A threshold that is too small. Blocking I/O in fork/join tasks. Adding to an `ArrayList` from a parallel stream instead of using `toList` or `collect`.

## Part E: Virtual threads, scoped values and structured tasks

### 20. Virtual threads

- **Story:** A chat server where each of 10,000 users has their own simple, blocking conversation.
- **Build:** `ChatServer`, using `Executors.newVirtualThreadPerTaskExecutor()`, and `ThreadStyles`, showing each way to create a virtual thread.
- **The idea:** A virtual thread is cheap. When it blocks, the JVM parks it and lets its *carrier*, a real operating-system thread, run another one.
- **Demo:** Run 10,000 tasks that each wait one second. They finish in a little over one second in total. For comparison, calculate the time for a pool of 200 platform threads (50 seconds) and run a scaled-down version. Print the names of the carrier threads used.
- **Tests:** The 10,000 waits finish in under 10 seconds. Virtual threads are always daemon threads. They have an empty name unless you set one.
- **Common mistakes:** Expecting CPU-heavy work to run faster. Expecting the JVM to stay alive for a virtual thread. Pooling virtual threads.

### 21. Virtual threads in practice

- **Story:** Thousands of requests call a partner service that allows only 10 at a time.
- **Build:** `PartnerClient`, which uses a `Semaphore` as the limit; `PooledVirtual` (`Broken`), which puts virtual threads in a fixed pool to limit them; and `SynchronizedDemo`.
- **Demo:**
  1. Send 1,000 requests and show that at most 10 reach the partner at once.
  2. Run 200 virtual threads that each sleep 200 ms inside their own `synchronized` block. On JDK 25 the total is close to 200 ms, because the carrier is released.
  3. Run a CPU-heavy virtual thread per core and show that others are delayed, because the scheduler does not interrupt running virtual threads to share time.
- **Tests:** The concurrency limit is never exceeded. The `synchronized` run finishes in under 2 seconds.
- **Common mistakes:** Following pre-JDK 24 advice to replace every `synchronized`. Holding a lock during slow I/O. Large per-thread caches in `ThreadLocal`, multiplied by thousands of threads.
- **Guide must include:** The remaining case of *pinning*, where native code calls back into Java code that blocks, and the Flight Recorder event `jdk.VirtualThreadPinned` that reveals it.

### 22. From `ThreadLocal` to `ScopedValue`

- **Story:** Every log line should carry the current user’s name without passing it to every method.
- **Build:** `LeakyContext` (`Broken`), using a `ThreadLocal` in a pool without `remove`; `CleanThreadLocalContext`; and `ScopedContext`, using `ScopedValue.where(USER, name).run(...)`.
- **Demo:** Show user B seeing user A’s name in the leaky version. Then show the scoped version, including a nested rebinding that ends by itself.
- **Tests:** The value is unbound outside the scope. Nested bindings restore the outer value. A task submitted to an ordinary executor does *not* see the binding.
- **Common mistakes:** Forgetting `remove()` in pooled threads. Expecting scoped values to reach executor tasks; bind them again inside the task. Calling `get()` when unbound, which throws `NoSuchElementException`.

### 23. Structured concurrency

- **Story:** Load a dashboard’s user, orders and offers together. If one essential call fails, stop the rest.
- **Build:** `Dashboard`, in the `preview` module, with four methods, one per policy:
  - `loadAll`: everything must succeed. The default policy.
  - `fastestMirror`: the first success wins. `Joiner.anySuccessfulResultOrThrow()`.
  - `loadWithDeadline`: a timeout for the whole group. `allSuccessfulOrThrow()` with `withTimeout`.
  - `loadWhatWeCan`: keep partial results. `Joiner.awaitAll()`, then check each subtask’s state.

```java
Page loadAll(String userId) throws InterruptedException {
    // The scope owns its subtasks: none can outlive this try block.
    try (var scope = StructuredTaskScope.open()) {
        Subtask<User> user = scope.fork(() -> findUser(userId));
        Subtask<List<Order>> orders = scope.fork(() -> findOrders(userId));

        // Wait for both. If one fails, the other is interrupted
        // and join() throws FailedException, with the real error as its cause.
        scope.join();

        return new Page(user.get(), orders.get());   // safe only after join()
    }
}
```

- **Demo:** Run each method. In the failure case, log the sibling being interrupted. Run the same failure with plain futures and show the sibling running on.
- **Tests:** The real cause is preserved. A sibling is interrupted within 1 second. The timeout throws `StructuredTaskScope.TimeoutException`. A scoped value from example 22’s idea is visible inside `fork`.
- **Common mistakes:** Calling `get()` before `join()`. Subtasks that ignore interruption, which keep the scope open. Copying code written for a different JDK.
- **Upgrade note for the guide:** Keep all preview API calls inside `Dashboard`. JDK 26 and 27 rename one joiner and change results and exceptions; in JDK 27 `join()` throws the checked `ExecutionException` ([details](https://www.happycoders.eu/java/structured-concurrency-structuredtaskscope/)).

## Part F: Diagnosis and capstone

### 24. Finding deadlocks and stuck threads

- **Story:** The application has stopped responding. Find out why.
- **Build:** `StuckApp`, with switches for a deadlock, a starved pool and a contended lock; and `ThreadDoctor`, which uses `ThreadMXBean` to report deadlocks and the busiest locks.
- **Demo:** Create each problem with daemon threads, print the doctor’s report, then exit normally. With `--pause`, keep running so that the reader can attach tools.
- **Tests:** `ThreadDoctor` names both threads and both locks in a platform-thread deadlock. It reports the starved pool’s queue. It reports nothing for a healthy application.
- **Know this limit:** `findDeadlockedThreads()` does not report a deadlock between virtual threads. Include a test that shows it, and explain that a thread dump file is needed instead.
- **Guide must include:** Step-by-step instructions, with annotated sample output, for these commands and for IntelliJ’s thread dump button:

```bash
jcmd <pid> Thread.print                                  # platform threads and deadlocks
jcmd <pid> Thread.dump_to_file -format=json threads.json # includes virtual threads
jcmd <pid> JFR.start duration=30s filename=app.jfr       # locks, pinning and more
```

- **Common mistakes:** Restarting before taking a dump. Taking only one dump; three, a few seconds apart, show what is really stuck. Unnamed threads.

### 25. Capstone: travel quote service

- **Story:** A customer asks for a trip price. The service asks several simulated airlines and hotels at once, and answers within a deadline using whatever arrived.
- **Build:** `QuoteService` and its parts. Each part uses the simplest suitable tool:

| Part | Job | Tool | From example |
| --- | --- | --- | --- |
| `ProviderClient` | One blocking call per provider | Virtual threads | 20 |
| `ProviderLimits` | At most 5 calls per provider at once | `Semaphore` | 11, 21 |
| `QuoteCollector` | Gather results until the deadline, then cancel the rest | `Future`, `invokeAll` with a timeout | 15 |
| `QuoteCache` | One provider call per key, even when many ask together | `ConcurrentHashMap` of futures | 14, 18 |
| `CacheCleaner` | Remove old entries | `ScheduledExecutorService` | 17 |
| `AuditLog` | Write events on one background thread | Bounded `BlockingQueue` | 12 |
| `Metrics` | Count hits, misses, timeouts and errors | `LongAdder` | 9 |
| `RequestContext` | Carry the request id into log lines | `ScopedValue` | 22 |

- **Cache rule:** Remove a future from the cache if it fails, so that an error is not remembered.
- **Context rule:** Bind the request id again inside each provider task, because executor tasks do not inherit it.
- **Shutdown order:** Stop accepting requests, finish those in progress, stop the cleaner, then drain and stop the audit log.
- **Demo:** 200 customers, 6 providers with random delays, one slow and one failing. Print a few quotes, the metrics and a clean shutdown. Use a fixed random seed.
- **Tests:** Every reply arrives within its deadline plus a generous margin. No provider exceeds 5 calls at once. 100 simultaneous requests for one trip cause one call per provider. No audit event is lost at shutdown. A failed call is retried on the next request.
- **Guide must include:** An architecture diagram, a sequence diagram of one request, and a paragraph on why each tool was chosen over the next-best option.

## Build order and acceptance

Build in seven phases. Finish each with code, tests and guides together, a green `./mvnw -q verify`, and a commit.

1. **Skeleton:** Maven modules and wrapper, `common` with tests, CI workflow, README outline.
2. **Part A:** examples 1 to 6.
3. **Part B:** examples 7 to 11.
4. **Part C:** examples 12 to 14.
5. **Part D:** examples 15 to 19.
6. **Part E:** examples 20 to 23, including the `preview` module.
7. **Part F:** examples 24 and 25, `RunAll`, and the finished README.

### Each example is done when

- [ ] Its `Demo` runs alone from the command line and from IntelliJ, finishes in under 10 seconds and exits 0
- [ ] Its tests pass 20 times in a row
- [ ] Its code meets the comment rules, with every wait, lock, submit and cancel explained
- [ ] Its guide has all eleven sections, and its excerpts and sample output match the final code
- [ ] Broken classes are clearly labelled and cannot hang the build
- [ ] It imports only the JDK, `concurrency.common` and its own package

### The project is done when

- [ ] `./mvnw -q verify` passes from a clean clone in under 5 minutes, locally and in GitHub Actions
- [ ] `RunAll` reports 25 passes
- [ ] The README has the “which tool for which job” table, and links every example to its guide
- [ ] A reader can go from a fresh clone to running example 1 by following the README alone
- [ ] Every departure from this spec is listed in `DEVIATIONS.md` with a reason

## Prompt for Claude Code in IntelliJ

Before you start, install JDK 25, Git and the GitHub CLI, and sign in with `gh auth login`. Export this document as Markdown, save it as `SPEC.md` in an empty folder, open that folder in IntelliJ, and give Claude Code this prompt:

```text
Read SPEC.md in full before writing anything. It is the complete requirements
spec for a Java 25 tutorial project of 25 concurrency examples.

First check that JDK 25, git and gh are available and that gh is signed in.
Tell me if anything is missing. Then:

1. Initialise a git repository here and make a first commit with SPEC.md.
2. Create a PRIVATE GitHub repository named java-concurrency-handbook with gh
   and push to it. If that name is taken, ask me for another.
3. Build the project in the seven phases listed under "Build order and
   acceptance". For each phase: write the code, tests and guides, run
   ./mvnw -q verify, fix any failures, commit, push, and check that the GitHub
   Actions run passes. Then give me a short summary and continue to the next
   phase without waiting.

Follow "Scope and rules for the coding agent" strictly. In particular:
- The reader is new to concurrency. Follow "Comments and guides" for every
  class and every example.
- Write original code and text.
- Do not weaken a test, or add a sleep, to make a test pass. Treat an
  intermittent failure as a real bug and find the cause.
- For example 23, use the JDK 25 version of StructuredTaskScope. If your
  knowledge differs from the compiler, trust the compiler.
- If you think the spec is wrong, stop and tell me. Record any agreed change
  in DEVIATIONS.md.

Start with phase 1.
```

## Sources

- [JEP 491: Synchronize Virtual Threads without Pinning](https://openjdk.org/jeps/491)
- [JEP 506: Scoped Values](https://openjdk.org/jeps/506)
- [StructuredTaskScope, JDK 25 Javadoc](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/StructuredTaskScope.html)
- [Structured Concurrency in Java 27](https://www.happycoders.eu/java/structured-concurrency-structuredtaskscope/), HappyCoders, for API changes after JDK 25
- [Java Structured Concurrency in JDK 27](https://www.danvega.dev/blog/java-structured-concurrency-jdk-27), Dan Vega, for preview status
