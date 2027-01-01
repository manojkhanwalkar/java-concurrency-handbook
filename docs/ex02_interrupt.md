# Example 2: Interruption and cancellation

## What you will learn

How to ask a running thread to stop, and how to write a job that listens. Read
[example 1](ex01_threads.md) first, for starting and joining threads.

## The problem

A user starts a long report, changes their mind and presses cancel. The report is being built on
another thread, which may be waiting for a database or busy adding up figures. If nothing stops it,
it goes on using time and memory for a result that nobody wants. If you could kill it on the spot,
it might leave a half-written file behind.

## The idea

Java has no safe way to force a thread to stop. It has a polite request instead, called an
**interrupt**. Think of tapping a colleague on the shoulder: they finish the sentence they are
writing, tidy up and stop. A colleague who ignores the tap carries on.

Each thread has an **interrupt flag**, a yes or no note saying "somebody asked me to stop".
`interrupt()` sets it. What happens next depends on what the thread is doing:

- **Sleeping or waiting** in a call such as `sleep`: the call wakes at once and throws
  `InterruptedException`. It also **clears** the flag.
- **Computing:** nothing happens by itself. The code has to look at the flag.

## The API at a glance

| Method | What it does | Blocks? |
| --- | --- | --- |
| `thread.interrupt()` | Sets the thread's flag and wakes it from a sleep or wait | No |
| `Thread.interrupted()` | Tells whether the current thread's flag is set, and **clears** it | No |
| `thread.isInterrupted()` | Tells whether a thread's flag is set, and leaves it | No |
| `Thread.currentThread().interrupt()` | Sets your own flag again | No |
| `Thread.sleep(...)` | Pauses; throws `InterruptedException` if the flag is set or gets set | Yes |
| `thread.join(Duration)` | Waits for the thread to end | Yes, up to the limit |

## Code structure

| Class | What it is for |
| --- | --- |
| `ReportJob` | Builds a report in chunks; stops when interrupted and removes its partial file |
| `StubbornJob` | **Broken on purpose:** swallows the interrupt |
| `Demo` | Cancels both and checks each claim |

## Code walkthrough

Each chunk of `ReportJob.generate()` first sleeps, as if fetching data, and then computes. The sleep
needs no extra code: it throws when the thread is interrupted.

```java
// A blocking call such as this sleep notices an interrupt for us: it throws
// InterruptedException, and it clears the flag as it does so.
onPhase.accept(Phase.FETCHING);
Simulate.io(fetch.toMillis());
```

The calculation has to check for itself, often, and turns the flag into the same exception:

```java
// do-while: look at the flag at least once, even when there is no time to spend.
do {
  // Look at the flag often. interrupted() also clears it, as a blocking call would, and we
  // pass the request on by throwing.
  if (Thread.interrupted()) {
    throw new InterruptedException("cancelled while computing");
  }
  total = total * 31 + chunk;
} while (System.nanoTime() - start < budget);
```

The report is written to a `.part` file and renamed when complete. If anything goes wrong, a `catch`
block removes the partial file and throws the same exception again:

```java
} catch (Throwable failure) {
  // Clean up when anything goes wrong, cancellation included. A failed delete is attached to
  // the first exception, so that it cannot take its place.
  try {
    Files.deleteIfExists(partial);
  } catch (IOException cleanup) {
    failure.addSuppressed(cleanup);
  }
  throw failure;
}
```

A plain `finally` with the delete in it would look simpler. But if the delete threw there, its
exception would replace the `InterruptedException`, and the request to stop would be lost.

`generate()` lets the exception travel to its caller. `run()` cannot, because `Runnable.run` declares
no checked exception. So it records the outcome and **restores the flag**, so that the code that owns
the thread can still see the request:

```java
} catch (InterruptedException e) {
  outcome = Outcome.CANCELLED;
  boolean removed = e.getSuppressed().length == 0;
  Log.line("cancelled: partial file " + (removed ? "removed" : "could not be removed"));
  // FIX: the exception cleared the flag; restore it, so that the request is not lost.
  Thread.currentThread().interrupt();
}
```

`StubbornJob` catches the exception and does nothing:

```java
} catch (InterruptedException e) {
  // BUG: the request is thrown away. sleep() has already cleared the flag, so after this
  // block nothing in the program knows that anyone asked us to stop.
}
```

It also offers `requestStop()`, which sets a plain `boolean` flag (`volatile`, so that the other
thread sees it; example 3 explains why). The job looks at it only between chunks, so a sleeping job
sleeps on until its sleep is over.

## Picture it

```mermaid
sequenceDiagram
    participant U as main (the user)
    participant R as report thread
    U->>R: start
    R->>R: sleep (fetching)
    U->>R: interrupt()
    R-->>R: sleep throws InterruptedException
    R->>R: delete the partial file
    R->>R: set the flag again
    U->>R: join
    R-->>U: thread has ended
```

## Run it

```bash
./mvnw -q verify
java -cp examples/target/classes concurrency.ex02_interrupt.Demo
```

Output of one run on Temurin 25.0.5.1:

```text
     0 ms [main] --- cancel while it sleeps ---
PASS  the job reached FETCHING
    35 ms [main] user presses cancel
    36 ms [report] cancelled: partial file removed
    39 ms [main] the job stopped after 1 ms
PASS  it stopped in under 1000 ms
PASS  the outcome is CANCELLED
PASS  no file is left
    40 ms [main] --- cancel while it computes ---
PASS  the job reached COMPUTING
    41 ms [main] user presses cancel
    42 ms [report] cancelled: partial file removed
    42 ms [main] the job stopped after 0 ms
PASS  it stopped in under 1000 ms
PASS  the outcome is CANCELLED
PASS  no file is left
    42 ms [main] --- a stubborn job ---
    47 ms [main] user presses cancel
    53 ms [stubborn] stubborn chunk 1 of 3 done
   253 ms [stubborn] stubborn chunk 2 of 3 done
   454 ms [stubborn] stubborn chunk 3 of 3 done
PASS  the stubborn job did every chunk anyway
9 passed, 0 failed
```

What to notice:

- Both phases would have taken 5 seconds, yet each job stopped within a few milliseconds.
- The stubborn job's first chunk is "done" just after the cancel: the interrupt cut its sleep short,
  and the job threw the news away and carried on with all three chunks.

## Common mistakes

| Mistake | Symptom | Fix |
| --- | --- | --- |
| An empty `catch (InterruptedException e)` | Cancel has no effect; shutdown hangs until the work is done | Let the exception propagate, or restore the flag and stop |
| A plain boolean flag that a sleeping thread never checks | Cancel takes as long as the sleep | Interrupt the thread; blocking calls respond to that |
| A long calculation that never looks at the flag | Cancel waits for the calculation to finish | Check `Thread.interrupted()` inside the loop |
| Cleaning up only after success | Half-written files are left behind | Clean up on failure too, and do not let the cleanup replace the first exception |

## When to use it, and when not to

Use interruption to cancel work on a thread you manage. The higher-level tools are built on the same
request: `Future.cancel(true)` interrupts the thread running the task, and
`ExecutorService.shutdownNow()` interrupts the threads of a pool (example 15). A job that ignores
interrupts cannot be stopped by them either.

A `volatile` flag of your own is enough only when the thread never blocks and you want a separate,
application-level signal, such as "finish the current batch and stop".

## Try it yourself

1. Fix `StubbornJob`: restore the flag in the `catch` block and leave the loop. Which tests now fail,
   and why is that good? *Hint: `break` after `interrupt()`.*
2. Restore the flag but keep looping. What do the remaining sleeps do? *Hint: look at the
   `sleep` row of the API table.*
3. Remove the `Thread.interrupted()` check from `ReportJob.compute` and run the tests. Which
   ones fail? *Hint: which phase has nothing that throws?*
