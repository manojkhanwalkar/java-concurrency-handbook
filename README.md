# java-concurrency-handbook

Small, independently runnable Java 25 examples that teach when and how to use the JDK's concurrency tools.

The examples are being built from [SPEC.md](SPEC.md) (examples 1 to 25) and
[SPEC-VOLUME-2.md](SPEC-VOLUME-2.md) (examples 26 to 50). So far the project holds the build, the
shared code in `concurrency.common` and examples 1 to 6.

## Which tool for which job

Start with the highest-level tool that fits; drop to a lower level only when you must.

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

Structured concurrency is a preview feature in JDK 25, so it lives in its own module, `preview`.

## Examples

The order is a learning path. Each example gets a guide in `docs/`, named after its package.

| # | Example | Package | Main tools | Level | Status |
| --- | --- | --- | --- | --- | --- |
| 1 | Starting and joining threads | `ex01_threads` | `Thread`, `Thread.Builder` | Intro | Built: [guide](docs/ex01_threads.md) |
| 2 | Interruption and cancellation | `ex02_interrupt` | `interrupt`, `InterruptedException` | Intro | Built: [guide](docs/ex02_interrupt.md) |
| 3 | Visibility and `volatile` | `ex03_volatile` | `volatile`, immutable records | Core | Built: [guide](docs/ex03_volatile.md) |
| 4 | Race conditions and `synchronized` | `ex04_synchronized` | `synchronized` | Intro | Built: [guide](docs/ex04_synchronized.md) |
| 5 | Wait and notify | `ex05_waitnotify` | `wait`, `notifyAll` | Core | Built: [guide](docs/ex05_waitnotify.md) |
| 6 | Park and unpark | `ex06_park` | `LockSupport` | Advanced | Built: [guide](docs/ex06_park.md) |
| 7 | Explicit locks and conditions | `ex07_reentrantlock` | `ReentrantLock`, `Condition` | Core | Not built yet |
| 8 | Read-write and optimistic locks | `ex08_readwrite` | `ReentrantReadWriteLock`, `StampedLock` | Core | Not built yet |
| 9 | Atomics and adders | `ex09_atomics` | `AtomicInteger`, `AtomicReference`, `LongAdder` | Core | Not built yet |
| 10 | Latches, barriers and phasers | `ex10_coordination` | `CountDownLatch`, `CyclicBarrier`, `Phaser` | Core | Not built yet |
| 11 | Semaphores and exchangers | `ex11_semaphore` | `Semaphore`, `Exchanger` | Core | Not built yet |
| 12 | Producer–consumer | `ex12_blockingqueue` | `ArrayBlockingQueue` | Intro | Not built yet |
| 13 | Specialised queues | `ex13_specialqueues` | `PriorityBlockingQueue`, `DelayQueue`, `SynchronousQueue`, `LinkedTransferQueue` | Core | Not built yet |
| 14 | Concurrent collections | `ex14_collections` | `ConcurrentHashMap`, `CopyOnWriteArrayList` | Core | Not built yet |
| 15 | Executors and futures | `ex15_executors` | `ExecutorService`, `Future` | Intro | Not built yet |
| 16 | Sizing and protecting a pool | `ex16_threadpool` | `ThreadPoolExecutor` | Core | Not built yet |
| 17 | Scheduled work | `ex17_scheduled` | `ScheduledExecutorService` | Core | Not built yet |
| 18 | Asynchronous pipelines | `ex18_completablefuture` | `CompletableFuture` | Core | Not built yet |
| 19 | Fork/join and parallel streams | `ex19_forkjoin` | `ForkJoinPool`, `RecursiveTask` | Core | Not built yet |
| 20 | Virtual threads | `ex20_virtual` | `Thread.ofVirtual`, per-task executor | Core | Not built yet |
| 21 | Virtual threads in practice | `ex21_virtualpractice` | Virtual threads, `Semaphore` | Advanced | Not built yet |
| 22 | From `ThreadLocal` to `ScopedValue` | `ex22_scopedvalue` | `ThreadLocal`, `ScopedValue` | Advanced | Not built yet |
| 23 | Structured concurrency | `ex23_structured` | `StructuredTaskScope` (preview) | Advanced | Not built yet |
| 24 | Finding deadlocks and stuck threads | `ex24_diagnosis` | `jcmd`, `ThreadMXBean`, Flight Recorder | Core | Not built yet |
| 25 | Capstone: travel quote service | `ex25_quotes` | Seven or more of the above | Capstone | Not built yet |

## How to run

You need JDK 25. Maven comes with the project (`mvnw`, or `mvnw.cmd` on Windows).

```bash
./mvnw -q verify                                                      # build and all tests
java -cp examples/target/classes concurrency.ex12_blockingqueue.Demo  # one example
java --enable-preview -cp preview/target/classes:examples/target/classes concurrency.ex23_structured.Demo
java -cp examples/target/classes concurrency.RunAll                   # every demo, with a summary
```

On Windows, paths in `-cp` are separated with `;` instead of `:`, and the quotes keep the shell from
splitting the command:

```bat
java --enable-preview -cp "preview/target/classes;examples/target/classes" concurrency.ex23_structured.Demo
```

Examples 1 to 6 are built: run one with `java -cp examples/target/classes concurrency.ex01_threads.Demo`
(or `ex02_interrupt` and so on). The other example commands above work once the example they name
is built, and `RunAll` once it is written.

## Working on the project

```bash
scripts/test-example.sh common   # one package's tests and its 95% line coverage
scripts/test-example.sh 12       # the same for example 12
scripts/ci-local.sh              # what a pull request's CI runs: only what your diff affects
scripts/ci-local.sh all          # everything, as on main
./mvnw spotless:apply            # Google Java Style formatting
```

A pull request tests only the examples it affects; `main` and a nightly run on x86-64 and ARM test
everything.

Departures from the specs are listed in [DEVIATIONS.md](DEVIATIONS.md).

Licensed under the [Apache License 2.0](LICENSE).
