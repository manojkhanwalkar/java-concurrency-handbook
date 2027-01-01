# Java concurrency, Volume 2: tutorial handbook and build spec

Add examples 26 to 50 to the `java-concurrency-handbook` repository, taking a reader from using the JDK’s tools to reasoning about correctness, building production patterns and testing for races. Build it after Volume 1 is complete and passing.

## Scope, and how this builds on Volume 1

Volume 1 is the file `SPEC.md` in the repository ([Java concurrency: tutorial handbook and build spec](SPEC.md)). Its rules still apply here in full:

- Scope and rules for the coding agent
- Coding conventions
- Comments in the code
- Guide for each example, with its eleven sections
- Rules for testing concurrent code

Where the two documents differ, this one wins for examples 26 to 50. The differences are:

1. **Volume 1 code stays as it is.** Change it only for the additions listed under Project changes, or to fix a real bug.
2. **Each example still runs alone.** It may import `concurrency.common`, but no other example, including those in Volume 1. Repeat a few lines rather than create a dependency.
3. **Guides name their prerequisites.** Each spec lists the Volume 1 examples to read first.
4. **One exception to the no-dependency rule.** Example 49 uses jcstress and JMH, in modules of their own.
5. **Network demos stay on the local machine.** Servers listen on the loopback address and a free port chosen by the system.

## Project changes

Add three modules to the Maven project and extend `preview`.

```text
java-concurrency-handbook/
  SPEC.md                       Volume 1 spec, unchanged
  SPEC-VOLUME-2.md              this document
  docs/                         add ex26_happensbefore.md ... ex50_migration.md
  examples/                     Volume 1; also holds concurrency.common
  preview/                      add ex28_lazyinit and ex40_joiners
  volume2/                      the other 22 examples, no extra dependencies
  labs-jcstress/                example 49, race tests
  labs-jmh/                     example 49, benchmarks
```

- `volume2` depends on `examples` only for `concurrency.common`.
- The two `labs` modules build only with the Maven profile `labs`, so the normal build stays fast. Use the current stable releases of jcstress and JMH.
- Add a second GitHub Actions workflow, `labs.yml`, started by hand and once a week. It builds the labs and runs them in their short mode.

### Commands that must work

```bash
./mvnw -q verify                                                                      # both volumes, without the labs
java -cp volume2/target/classes:examples/target/classes concurrency.ex44_ratelimiter.Demo
java --enable-preview -cp preview/target/classes:examples/target/classes concurrency.ex40_joiners.Demo
java -cp examples/target/classes concurrency.RunAll                                   # 49 demos; says how to run example 49
./mvnw -q -Plabs verify                                                               # adds the labs
```

### Additions to shared code

| Class | Responsibility |
| --- | --- |
| `FakeClock` | A hand-advanced clock implementing `LongSupplier` (nanoseconds). Time-based patterns take a clock, so tests never wait for real time |
| `LocalServer` | Starts the JDK’s built-in HTTP server on a free loopback port, with configurable delays and failures, and closes it |
| `RunAll` | Extended to find demos in every module and to pass `--enable-preview` only to `preview` |

## Example catalog

Examples 31, 32, 33 and 35 are specialist topics; the README should mark them as optional reading.

| # | Example | Package | Main tools | Level |
| --- | --- | --- | --- | --- |
| 26 | Happens-before | `ex26_happensbefore` | Java Memory Model | Core |
| 27 | Safe publication and immutability | `ex27_publication` | `final`, records | Core |
| 28 | Lazy initialisation | `ex28_lazyinit` | Holder class, `volatile`, `StableValue` (preview) | Core |
| 29 | Livelock, starvation and fairness | `ex29_liveness` | `tryLock`, fair locks | Core |
| 30 | Designing a thread-safe class | `ex30_design` | Confinement, invariants | Core |
| 31 | Memory-ordering modes | `ex31_varhandle` | `VarHandle` | Specialist |
| 32 | Building a custom lock | `ex32_aqs` | `AbstractQueuedSynchronizer` | Specialist |
| 33 | False sharing | `ex33_falsesharing` | Padded arrays | Specialist |
| 34 | Results as they finish | `ex34_completionservice` | `FutureTask`, `ExecutorCompletionService` | Core |
| 35 | Advanced fork/join | `ex35_advancedforkjoin` | `CountedCompleter`, `ManagedBlocker` | Specialist |
| 36 | Custom collectors and spliterators | `ex36_collectors` | `Collector`, `Spliterator` | Advanced |
| 37 | Limited-concurrency streams | `ex37_mapconcurrent` | `Gatherers.mapConcurrent` | Core |
| 38 | Reactive streams | `ex38_flow` | `Flow`, `SubmissionPublisher` | Advanced |
| 39 | Bulk operations on a map | `ex39_bulkmap` | `ConcurrentHashMap` | Core |
| 40 | Custom joiner policies | `ex40_joiners` | `StructuredTaskScope.Joiner` (preview) | Advanced |
| 41 | Concurrent HTTP calls | `ex41_httpclient` | `HttpClient` | Core |
| 42 | One server, three designs | `ex42_servers` | Sockets, `Selector`, virtual threads | Advanced |
| 43 | Running external processes | `ex43_processes` | `ProcessBuilder` | Core |
| 44 | Rate limiter | `ex44_ratelimiter` | Token bucket | Core |
| 45 | Retry and circuit breaker | `ex45_resilience` | Backoff, state machine | Advanced |
| 46 | Bulkheads and load shedding | `ex46_bulkhead` | `Semaphore`, bounded queue | Advanced |
| 47 | Batching and coalescing | `ex47_batching` | `BlockingQueue`, map of futures | Advanced |
| 48 | Actors and mailboxes | `ex48_actors` | Virtual threads, `BlockingQueue` | Advanced |
| 49 | Race tests and benchmarks | `ex49_labs` | jcstress, JMH | Advanced |
| 50 | Capstone: moving a service to virtual threads | `ex50_migration` | Several | Capstone |

## Example specifications

Each spec follows Volume 1’s pattern. The code sketches, and the results quoted as observed, were checked on JDK 25 on a 2-core Linux x86 machine.

## Part G: Correctness foundations

### 26. Happens-before

- **Read first:** 3, 4.
- **Story:** Two people each leave a note, then check for the other’s. Surprisingly, both can find nothing.
- **Build:** `NotesExperiment`, in which thread A writes `x` then reads `y`, and thread B writes `y` then reads `x`. Provide a plain-field version (`Broken`) and a `volatile` version. Also `OrderRules`, one short method per rule.
- **The idea:** Without a *happens-before* link, a thread may see another’s writes late or in a different order. Cover the everyday links: program order within a thread, unlocking then locking, volatile write then read, `Thread.start`, and `Thread.join`.
- **Demo:** Run 200,000 rounds and count how often both threads read 0. It is rare: 3 to 5 times in the checked runs. Report “not seen this time” when the count is zero.
- **Tests:** The volatile version never shows both reading 0. Each `OrderRules` method passes its data across correctly.
- **Common mistakes:** Reasoning only about what the code order “obviously” does. Believing a passing test proves the ordering, since x86 processors hide some reorderings that ARM ones show.

### 27. Safe publication and immutability

- **Read first:** 3, 26.
- **Story:** A café publishes today’s menu while customers are reading it.
- **Build:** `LeakyMenu` (`Broken`), whose constructor registers `this` with a listener before its fields are set; `MutableMenu` (`Broken`), which hands out its internal list; and `Menu`, a record with an unmodifiable copy of its items.
- **Covers:** The special guarantee for `final` fields, and the four safe ways to publish: static initialiser, `volatile` or atomic reference, `final` field, and a lock.
- **Demo:** Use a latch to make a listener see the half-built `LeakyMenu` every time. Then change `MutableMenu` from outside.
- **Tests:** `Menu` does not change when the source list does. Readers swapping between menus always see a complete one.
- **Common mistakes:** Starting a thread in a constructor. A record holding a mutable list. Calling an object immutable because its fields are `final`, although what they point to can change.

### 28. Lazy initialisation

- **Read first:** 3, 27. This example lives in the `preview` module.
- **Story:** A translation dictionary takes a second to load, and many requests need it at once.
- **Build:** `RacyLazy` (`Broken`), `SynchronizedLazy`, `DoubleCheckedLazy` with a `volatile` field, `HolderLazy` using a nested class, and `StableLazy` using `StableValue.supplier(...)`.
- **Demo:** 50 tasks ask at the same moment. Print how many times each version loaded the dictionary.
- **Tests:** Every version except `RacyLazy` loads exactly once. State what each version does if loading fails, and test it.
- **Common mistakes:** Double-checked locking without `volatile`. Lazy loading something cheap. Using `HolderLazy` when loading can fail, since the class then stays unusable.
- **Upgrade note for the guide:** `StableValue` is a JDK 25 preview. JDK 26 renamed it `LazyConstant` and removed methods ([JEP 526](https://openjdk.org/jeps/526)). Keep all use of it inside `StableLazy`.
- **Guide must include:** A recommendation: use the holder class for static values, and double-checked locking only for instance fields that need it.

### 29. Livelock, starvation and fairness

- **Read first:** 7.
- **Story:** Two polite people keep stepping aside for each other in a corridor.
- **Build:** `PoliteCorridor` (`Broken`), where both threads back off in step; `RandomBackoffCorridor`; and `QueueAtTheDesk`, comparing fair and unfair `ReentrantLock`.
- **Demo:** Use a barrier to keep the polite threads in step, and stop after a fixed number of failed rounds. Then print how often each of 4 threads got the desk with each kind of lock.
- **Tests:** The random version always gets through. With the fair lock and constant demand, no thread gets less than half its equal share.
- **Common mistakes:** Thinking a busy thread is making progress. Using fair locks everywhere, which usually costs throughput. Relying on thread priorities.
- **Guide must include:** A table comparing deadlock, livelock and starvation: what the threads are doing, CPU use, how to spot it, and the usual fix.

### 30. Designing a thread-safe class

- **Read first:** 4, 9, 14.
- **Story:** A delivery company tracks its vans and enforces opening hours.
- **Build:** `OpeningHours` (`Broken`), two atomics meant to keep `open <= close`; `SafeOpeningHours`, one immutable pair in an `AtomicReference`; and `VanTracker` in two designs, one guarded by a lock and one delegating to a concurrent map of immutable positions.
- **Covers:** Three strategies, in order of preference: do not share, do not change, then guard.
- **Demo:** Break the `OpeningHours` rule with two racing updates, arranged with a latch.
- **Tests:** The rule holds under load in the safe version. Callers cannot change a tracker through what it returns.
- **Common mistakes:** Building a class from thread-safe parts and assuming the whole is safe. Returning internal collections. Leaving the locking policy undocumented.
- **Guide must include:** A reusable checklist: what is the state, what rules tie it together, who can touch it, what guards it, and where is that written down?

## Part H: Lower-level tools

Each guide in this part opens by saying that most applications never need the tool, and names the higher-level choice.

### 31. Memory-ordering modes

- **Read first:** 9, 26.
- **Story:** A weather station publishes readings, and the display must never show a half-written one.
- **Build:** `WeatherStation`, using a `VarHandle` to publish with `setRelease` and read with `getAcquire`, and `SpinFlag`, using `compareAndSet` on a plain `int` field.
- **Covers:** The four modes, from weakest to strongest: plain, opaque, acquire/release, and volatile.
- **Demo:** Send numbered readings and check that every reading seen is complete. The guide draws the release and acquire as the two halves of a handover.
- **Tests:** No reading is torn or goes backwards. `SpinFlag` admits one thread at a time.
- **Common mistakes:** Mixing plain and ordered access to one field by accident. Using weak modes for speed without measuring. Passing an `int` where the field is a `long`, which fails at run time.

### 32. Building a custom lock

- **Read first:** 6, 7.
- **Story:** Build a simple door lock, then a gate that opens for everyone at once.
- **Build:** `DoorLock` (one holder at a time) and `OneTimeGate` (shared mode), both on `AbstractQueuedSynchronizer`.

```java
private static final class Sync extends AbstractQueuedSynchronizer {
    // state: 0 = free, 1 = held
    @Override protected boolean tryAcquire(int unused) {
        if (compareAndSetState(0, 1)) {
            setExclusiveOwnerThread(Thread.currentThread());
            return true;                 // we have the lock
        }
        return false;                    // AQS queues and parks this thread for us
    }

    @Override protected boolean tryRelease(int unused) {
        if (getExclusiveOwnerThread() != Thread.currentThread())
            throw new IllegalMonitorStateException();
        setExclusiveOwnerThread(null);
        setState(0);                     // volatile write, so do it last
        return true;                     // AQS wakes the next thread
    }
}
```

- **Demo:** Print the queue of waiting threads as they arrive and leave.
- **Tests:** 8 threads each add 100,000 under `DoorLock`, with an exact total. Unlocking from the wrong thread throws. The gate releases every waiter, and later arrivals pass straight through.
- **Common mistakes:** Waiting inside `tryAcquire`. Clearing the owner after the state. Exposing the `Sync` class. Forgetting that this lock is not reentrant.

### 33. False sharing

- **Read first:** 9.
- **Story:** Two people edit different lines of one shared page, and must keep passing the page back and forth.
- **Build:** `NeighbourCounters` and `SpacedCounters`: two threads, each updating its own slot of an `AtomicLongArray`, with the slots either adjacent or 16 apart.
- **Demo:** Time both and print the ratio. The effect depends on the hardware, and the checked 2-core cloud machine showed almost none. The demo must report either result honestly and explain it, for example when both threads share one physical core.
- **Tests:** Both versions count correctly. Never assert on speed.
- **Common mistakes:** Padding everything “just in case”, which wastes cache. Padding with unused fields, which the JVM may reorder.
- **Guide must include:** That `LongAdder` already handles this, so it is the normal answer.

## Part I: More from the JDK

### 34. Results as they finish

- **Read first:** 15.
- **Story:** Ask several shops for a price and show each answer the moment it arrives.
- **Build:** `PriceBoard` using `ExecutorCompletionService`, and `OnceOnly`, a small memoiser built on `FutureTask`.
- **Demo:** Submit calls taking 300, 100 and 200 ms. Show that a loop over the futures prints 300 first, while the completion service prints 100, 200, 300.
- **Tests:** Results arrive in completion order. One failure does not hide the others. `OnceOnly` computes once for many callers.
- **Common mistakes:** Calling `take()` more times than tasks were submitted, which waits for ever. Forgetting to cancel the remaining tasks after enough answers.

### 35. Advanced fork/join

- **Read first:** 19.
- **Story:** Search a large archive of folders, where some steps must wait for a slow disk.
- **Build:** `ArchiveSearch`, a `CountedCompleter` with no joins, and `SlowDiskRead`, which wraps a blocking read in a `ManagedBlocker`.
- **How it works:** A task sets its pending count to the number of children, forks them all, then calls `tryComplete`. The last child to finish completes the parent.
- **Demo:** Print the tree of tasks as it completes. Then compare blocking reads with and without `ManagedBlocker`, showing the pool adding threads to compensate.
- **Tests:** Results equal a sequential search. An early match stops the remaining work.
- **Common mistakes:** Setting the pending count after forking. Forgetting `tryComplete` on one path, which hangs the whole task. Using this when `RecursiveTask` would do.

### 36. Custom collectors and spliterators

- **Read first:** 14, 19.
- **Story:** Summarise a huge log: count words, and keep the ten slowest requests.
- **Build:** `SlowestRequests`, a `Collector` using a bounded priority queue, and `LineSpliterator`, which splits text at line breaks. Also `BadCombiner` (`Broken`).
- **Demo:** Run sequentially and in parallel. Show `BadCombiner` giving the right answer sequentially and a wrong one in parallel.
- **Tests:** Parallel equals sequential for many random inputs, including empty text and text without a final line break. No line is cut in two or counted twice.
- **Common mistakes:** A combiner that loses one side. Declaring `CONCURRENT` for a container that is not thread-safe. Splitting in the middle of an item.

### 37. Limited-concurrency streams

- **Read first:** 20, 21.
- **Story:** Fetch 40 customer records, no more than 5 at a time, and keep them in order.
- **Build:** `RecordFetcher`, using `stream.gather(Gatherers.mapConcurrent(5, this::fetch))`, and the same job written with a semaphore and an executor, for comparison.
- **Covers:** The function runs in virtual threads, at most 5 at once, and results keep the order of the input. It is a standard feature in JDK 25.
- **Demo:** Print a timeline of overlapping calls. Make the first call the slowest, to show later results waiting for it.
- **Tests:** Never more than 5 at once. Output order matches input order. A failing call reaches the caller. `limit` stops the stream from starting all the remaining calls.
- **Common mistakes:** Using a parallel stream for I/O. Expecting results in completion order. Using this for CPU-heavy work.

### 38. Reactive streams

- **Read first:** 12, 18.
- **Story:** A stock ticker produces prices faster than one of its screens can draw them.
- **Build:** `Ticker` (`SubmissionPublisher`), `SlowScreen` (a `Flow.Subscriber` that requests one item at a time) and `RoundingStep` (a `Flow.Processor`).
- **The idea:** The consumer states how many items it is ready for, through `request(n)`. This is backpressure, as in example 12, but without blocking the consumer.
- **Demo:** With a small buffer, show `submit` slowing the publisher down, then `offer` dropping prices and counting the drops.
- **Tests:** With `submit`, all 100 items arrive in order. `onComplete` arrives after the last item. An error reaches `onError` once. Cancelling stops delivery.
- **Common mistakes:** Never calling `request`, so nothing arrives. Blocking inside `onNext` on the common pool. Requesting `Long.MAX_VALUE`, which turns backpressure off.
- **Guide must include:** When plain queues and virtual threads are simpler, which is often.

### 39. Bulk operations on a map

- **Read first:** 14.
- **Story:** A shop’s live stock map needs totals, searches and a price update while sales continue.
- **Build:** `StockReport`, using `forEach`, `search`, `reduceValuesToLong` and `replaceAll`, each with a parallelism threshold where the method takes one.
- **Covers:** The threshold: 1 means as parallel as possible, and `Long.MAX_VALUE` means one thread.
- **Demo:** Produce a report while 4 threads sell stock. Show the total moving between two reports.
- **Tests:** On a quiet map, results equal a plain loop for thresholds of 1, 10 and `Long.MAX_VALUE`. `search` returns `null` when nothing matches.
- **Common mistakes:** Treating the result as a snapshot of one moment. Updating the same map inside the function. Using a reduction whose result depends on order.

### 40. Custom joiner policies

- **Read first:** 23. This example lives in the `preview` module.
- **Story:** Ask three data centres for a value and accept it once any two reply.
- **Build:** `Quorum<T>`, a `Joiner` that succeeds after `k` successes, and `CollectErrors<T>`, which waits for everything and reports successes and failures together.

```java
final class Quorum<T> implements StructuredTaskScope.Joiner<T, List<T>> {
    private final int needed;
    private final Queue<T> successes = new ConcurrentLinkedQueue<>();
    private final AtomicInteger count = new AtomicInteger();

    Quorum(int needed) { this.needed = needed; }

    // Called by subtask threads, possibly several at once, so it must be thread-safe.
    @Override public boolean onComplete(Subtask<? extends T> task) {
        if (task.state() != Subtask.State.SUCCESS) return false;
        successes.add(task.get());                  // store first, then count
        return count.incrementAndGet() >= needed;   // true cancels the rest
    }

    // Called once, by the thread that called join().
    @Override public List<T> result() {
        if (count.get() < needed) throw new IllegalStateException("quorum not reached");
        return successes.stream().limit(needed).toList();
    }
}
```

- **Demo:** Two fast replies and one that takes 3 seconds: the answer comes quickly and the slow call is interrupted. Then let two fail.
- **Tests:** Success at exactly `k`. Failure when it is impossible. The slow subtask is interrupted.
- **Common mistakes:** Reusing one joiner for two scopes. Shared state that is not thread-safe. Slow work inside `onComplete`.
- **Upgrade note for the guide:** Later previews change the `Joiner` interface. In JDK 27, custom joiners must also implement `timeout()` ([details](https://www.happycoders.eu/java/structured-concurrency-structuredtaskscope/)).

## Part J: I/O and processes

### 41. Concurrent HTTP calls

- **Read first:** 18, 20.
- **Story:** A news page gathers headlines from 30 sources.
- **Build:** `HeadlineFetcher` in two styles: `sendAsync` with futures, and blocking `send` in virtual threads. Both use one shared `HttpClient` against `LocalServer`.
- **Covers:** Connect timeout and request timeout, limiting calls to one host, and turning HTTP error codes into failures, because the client does not throw for them.
- **Demo:** 30 calls of 200 ms each, one after another, then with each style. Include one slow source and one returning status 500.
- **Tests:** Both styles return the same headlines. A slow source times out without delaying the others. The limit per host is respected.
- **Common mistakes:** Creating a client per request. Setting no timeout. Treating a 500 response as success.
- **Guide must include:** A side-by-side comparison of both styles, and a recommendation to start with virtual threads.

### 42. One server, three designs

- **Read first:** 15, 20.
- **Story:** A small quiz server greets players, asks a question and checks the answer, one line at a time.
- **Build:** The same protocol three times: `PoolServer` (platform thread pool), `SelectorServer` (one thread with NIO `Selector`) and `VirtualServer` (a virtual thread per connection). A shared `QuizClient` drives them all.
- **Demo:** Open 200 slow connections to each. With 20 threads, show `PoolServer` making later players wait, while the other two serve everyone.
- **Tests:** One test suite runs against all three. Messages split across several network reads still work. Closing a server ends every connection and thread.
- **Common mistakes:** Assuming one read returns one whole message. Leaving out timeouts, so idle clients hold threads for ever. Blocking the selector thread. Keeping write interest registered when there is nothing to send, which spins the CPU.
- **Guide must include:** The three designs compared by lines of code, readability and threads used.

### 43. Running external processes

- **Read first:** 20, 2.
- **Story:** A media tool runs a converter program for each file and collects its output and errors.
- **Build:** `BlindRunner` (`Broken`), which waits for the process before reading its output; `SafeRunner`, which reads output and errors in two virtual threads with a timeout; and `NoisyChild`, a small Java program that writes about 500 KB to each stream.
- **The trap:** The pipe between the processes is small. When it fills up, the child waits for a reader while the parent waits for the child, and neither moves.
- **Demo:** Show `BlindRunner` stuck after 2 seconds, then stop the child. Run `SafeRunner` on 8 files, at most 2 at once.
- **Tests:** All output from both streams is captured. A process over its time limit is stopped, along with any processes it started. The exit code is reported.
- **Common mistakes:** Ignoring the error stream. Destroying the parent process but not its children. Building one command string instead of a list of arguments.
- **Portability:** Start the child with the running JVM’s own `java` command, so that the example works on macOS, Windows and Linux.

## Part K: Production patterns

These are teaching versions. Each guide must say so, explain what a production library adds, and advise using one for real services.

### 44. Rate limiter

- **Read first:** 4, 17.
- **Story:** An API allows each customer 10 calls a second, with short bursts of 5.
- **Build:** `TokenBucket`, `FixedWindowLimiter` for contrast, and `PerCustomerLimiter`, which keeps one bucket per customer in a map.
- **How it works:** A bucket refills steadily up to its capacity, and each call takes one token. Work out the refill from the time elapsed when a call arrives; no background thread is needed.
- **Demo:** Send a burst, pause, then send another. Show the fixed window letting nearly double the limit through at a window boundary.
- **Tests, using `FakeClock`:** From a full bucket of 5, 9 immediate calls give 5 accepted. After 200 ms, exactly 2 more are accepted. Under 8 threads, the accepted total never exceeds the limit.
- **Common mistakes:** Using wall-clock time, which can jump, instead of `System.nanoTime`. Keeping a bucket for every customer for ever. Sleeping while holding the lock.

### 45. Retry and circuit breaker

- **Read first:** 9, 2.
- **Story:** A payment provider has brief hiccups and, now and then, a long outage.
- **Build:** `Retrier`, with exponential backoff, random jitter, an attempt limit and an overall deadline; and `CircuitBreaker`.
- **Breaker states:**
  1. *Closed:* calls pass. Several failures in a row open it.
  2. *Open:* calls fail at once, without reaching the provider, until a wait has passed.
  3. *Half-open:* one trial call goes through. Success closes the breaker; failure opens it again.
- **Design:** Hold the state as one immutable record in an `AtomicReference`, so each change is a single step.
- **Demo:** Replay a scripted outage and print a timeline of states and of calls that reached the provider.
- **Tests, using `FakeClock`:** Every state change. Exactly one of many racing threads gets the trial call. Retries stop at the deadline, and stop at once when interrupted.
- **Common mistakes:** Retrying things that are not safe to repeat, such as a payment without a unique request id. Retrying without jitter, so that all clients return together. Retrying at several layers, which multiplies the load. Counting a customer’s bad input as a provider failure.

### 46. Bulkheads and load shedding

- **Read first:** 11, 16.
- **Story:** A ship’s compartments stop one leak from sinking it. In the same way, slow recommendations must not stop checkout.
- **Build:** `SharedPoolShop` (`Broken`), where one slow dependency uses up every thread; `BulkheadShop`, with a separate limit per dependency; and `LoadShedder`, which rejects early when too much is queued or the caller’s deadline has already passed.
- **Demo:** Make recommendations hang. Show checkout stalling in the first shop and continuing in the second.
- **Tests:** Checkout succeeds while recommendations hang. Permits come back after failures and timeouts. Expired requests are dropped without running.
- **Common mistakes:** Limits so large that they protect nothing. Waiting without limit for a permit. Doing expensive work before deciding to reject.

### 47. Batching and coalescing

- **Read first:** 12, 14.
- **Story:** Hundreds of small lookups reach the database, many of them for the same product.
- **Build:** `Batcher<K, V>`, which groups requests up to a maximum size or a maximum wait, and `SingleFlight<K, V>`, which lets simultaneous requests for one key share a single call.
- **How they differ from a cache:** `SingleFlight` forgets a key as soon as its call finishes. It removes duplicate work in progress, not repeated work over time.
- **Demo:** Send 300 lookups for 20 products. Print the number of database calls with neither, either and both.
- **Tests:** A batch goes out when full, and also when the wait ends. Every caller gets its own answer. 100 simultaneous requests for one key make one call. A failure reaches every waiting caller, and the next request tries again.
- **Common mistakes:** Starting the wait again with each new item, so a batch never leaves. Failing a whole batch for one bad key. Losing the last partial batch at shutdown. One caller cancelling the shared call for everyone.

### 48. Actors and mailboxes

- **Read first:** 12, 20.
- **Story:** Each bank account is a clerk with an inbox, who handles one letter at a time.
- **Build:** `Actor<M>`, with one virtual thread and a bounded inbox; `AccountActor`, whose messages form a sealed interface of records; and an `ask` method that replies through a `CompletableFuture`.
- **The idea:** Only one thread ever touches the account, so its fields need no lock.
- **Demo:** 50 customers pay in and withdraw at once. Then transfer between two accounts by exchanging messages.
- **Tests:** Balances are exact. Messages from one sender are handled in order. A message that fails is reported and does not stop the actor. Stopping handles everything already in the inbox.
- **Common mistakes:** Two actors that `ask` each other and wait, which is a deadlock. Sending mutable objects. Unbounded inboxes. Slow work inside an actor, which delays every later message.

## Part L: Testing, performance and capstone

### 49. Race tests and benchmarks

- **Read first:** 9, 26.
- **Story:** A test passed a million times, and the bug still reached production.
- **Build in `labs-jcstress`:** Three race tests: the two notes from example 26, plain and volatile; a lost update with `count++` against an atomic; and publishing an object with and without `final` fields. Start from the official jcstress Maven archetype.
- **Build in `labs-jmh`:** Three benchmarks: `AtomicLong` against `LongAdder` at 1, 2 and 4 threads; `synchronized` against `ReentrantLock`; and one deliberately misleading benchmark whose result is never used, beside its corrected form.
- **How to run:** Give each module a short mode of under 2 minutes and a full mode. This example has no `Demo` class and is not part of `RunAll`, which prints the commands instead.
- **Checks:** The short jcstress run reports no forbidden results in the fixed versions. Results marked “interesting” are expected in the broken ones, but the build must not require them.
- **Common mistakes:** Timing code with a hand-written loop. Trusting one run, or a laptop on battery. Reading a benchmark as a promise about a real application. Believing that no failure means no race.
- **Guide must include:** How to read a jcstress results table and a JMH score with its error range, using output from a real run.

### 50. Capstone: moving a service to virtual threads

- **Read first:** 16, 21, 22, 25, 46.
- **Story:** An order service built around a pool of 50 threads slows down badly whenever its suppliers do. Move it to virtual threads, safely and in steps.
- **Build:** One small `OrderService` interface with an implementation per step, so the reader can compare them file by file:

| Step | Class | Change | What it teaches |
| --- | --- | --- | --- |
| 1 | `LegacyOrderService` | Starting point: fixed pool, `ThreadLocal` user, per-thread cached formatter | Measure before changing anything |
| 2 | `NaiveOrderService` (`Broken`) | Swap the pool for virtual threads, and nothing else | The pool was also protecting the database, which is now flooded |
| 3 | `LimitedOrderService` | Add a `Semaphore` in front of each shared resource | Limit the resource, not the threads |
| 4 | `CleanContextOrderService` | Replace the `ThreadLocal` user with a `ScopedValue`, and the cached formatter with an immutable shared one | Per-thread caches do not suit thousands of threads |
| 5 | `ModernOrderService` | Call independent suppliers in parallel, with deadlines and load shedding | The new threads make simple code fast enough |

- **Simulated database:** Accepts 20 connections at once and rejects the rest, so that step 2 fails visibly.
- **Demo:** Run the same seeded load of 2,000 requests against each step. Print a table of completed, failed, peak database connections, and median and 99th-percentile response times. Label the times “indicative only”. Keep the whole demo under 30 seconds; this is the one exception to the 10-second rule.
- **Tests:** One test suite checks correct results for steps 1, 3, 4 and 5. Step 2 exceeds the database limit when the load is held at a latch. From step 3 on, the limit is never exceeded. The user name never leaks between requests.
- **Guide must include:** A migration checklist for a real service, how to roll back at each step, and when *not* to migrate, such as for CPU-heavy work.

## Build order and acceptance

Volume 1’s seven phases come first, so this volume starts at phase 8. Finish each phase with code, tests and guides together, a green `./mvnw -q verify`, and a commit.

- **Phase 8, groundwork:** the `volume2` module, `FakeClock`, `LocalServer` and `RunAll` changes, each with tests. Confirm that all Volume 1 tests still pass.
- **Phase 9, Part G:** examples 26 to 30.
- **Phase 10, Part H:** examples 31 to 33.
- **Phase 11, Part I:** examples 34 to 40.
- **Phase 12, Part J:** examples 41 to 43.
- **Phase 13, Part K:** examples 44 to 48.
- **Phase 14, Part L:** example 49 with its two modules and workflow, example 50, and the README update.

### Each example is done when

- [ ] It meets every item under “Each example is done when” in Volume 1, except where its own spec says otherwise
- [ ] Its guide lists the examples to read first, with links
- [ ] Time-based tests use `FakeClock`, not real waiting
- [ ] Servers, sockets and child processes are all closed, even when a test fails

### Volume 2 is done when

- [ ] `./mvnw -q verify` passes from a clean clone in under 10 minutes, covering both volumes
- [ ] `RunAll` reports 49 passes and explains how to run example 49
- [ ] `./mvnw -q -Plabs verify` passes, and the labs workflow has run once on GitHub
- [ ] The README presents two volumes, marks the specialist examples, and adds the new tools to its “which tool for which job” table
- [ ] Every departure from this spec is listed in `DEVIATIONS.md` with a reason

## Prompt for Claude Code in IntelliJ

Finish Volume 1 first. Then export this document as Markdown, save it as `SPEC-VOLUME-2.md` in the root of the same repository, and give Claude Code this prompt:

```text
Read SPEC.md and then SPEC-VOLUME-2.md in full before writing anything. Volume 1
is already built in this repository. SPEC-VOLUME-2.md is the requirements spec
for examples 26 to 50, and the rules in SPEC.md still apply.

First run ./mvnw -q verify and confirm that Volume 1 passes. If it does not,
stop and tell me. Then commit SPEC-VOLUME-2.md and work on a branch named
volume-2.

Build phases 8 to 14, listed under "Build order and acceptance". For each phase:
write the code, tests and guides, run ./mvnw -q verify, fix any failures, commit,
push, and check that the GitHub Actions run passes. Then give me a short summary
and continue to the next phase without waiting. At the end, open a pull request
and leave the merge to me.

In particular:
- Do not change Volume 1 examples unless you find a real bug. Tell me if you do.
- Follow "Comments and guides" in SPEC.md for every class and every example.
- Write original code and text.
- Do not weaken a test, or add a sleep, to make a test pass. Treat an
  intermittent failure as a real bug and find the cause.
- For examples 28 and 40, use the JDK 25 preview APIs. If your knowledge differs
  from the compiler, trust the compiler.
- If you think the spec is wrong, stop and tell me. Record any agreed change in
  DEVIATIONS.md.

Start with phase 8.
```

## Sources

- [JEP 502: Stable Values (Preview)](https://openjdk.org/jeps/502), for example 28
- [JEP 526: Lazy Constants (Second Preview)](https://openjdk.org/jeps/526), for the later rename
- [StructuredTaskScope, JDK 25 Javadoc](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/StructuredTaskScope.html), for example 40
- [Structured Concurrency in Java 27](https://www.happycoders.eu/java/structured-concurrency-structuredtaskscope/), HappyCoders, for later changes to `Joiner`
- [jcstress project](https://github.com/openjdk/jcstress/), for example 49
