package concurrency.ex03_volatile;

import concurrency.common.Check;
import concurrency.common.Log;
import concurrency.common.Simulate;
import java.time.Duration;

/**
 * Runs the three scenarios of example 3: a stop flag that may go unseen, the same flag made
 * volatile, and a configuration replaced while another thread reads it. Guide: {@code
 * docs/ex03_volatile.md}.
 */
public final class Demo {

  // Long enough for the JVM to compile the worker's loop before we ask it to stop.
  private static final long WARM_UP_MILLIS = 500;
  private static final Duration PATIENCE = Duration.ofSeconds(1);
  private static final int RELEASES = 100_000;

  private Demo() {}

  /** Runs the demo. It takes a few seconds and exits with code 1 if a claim fails. */
  public static void main(String[] args) throws InterruptedException {
    Check check = new Check();
    run(check);
    check.finish();
  }

  // Apart from main, so that a test can run the demo without a path to System.exit.
  static void run(Check check) throws InterruptedException {
    brokenFlag();
    volatileFlag(check);
    configuration(check);
  }

  // Shows the mistake. The outcome is reported, not checked, because it can differ between JVMs.
  private static void brokenFlag() throws InterruptedException {
    Log.line("plain flag: starting the worker");
    // It gives up after 3 seconds, so that it does not keep a processor core busy for ever.
    InvisibleFlagWorker worker = new InvisibleFlagWorker(Duration.ofSeconds(3));
    worker.start();
    // Not a guess that something happened: only time for the loop to get compiled.
    Simulate.io(WARM_UP_MILLIS);

    Log.line("plain flag: asking the worker to stop");
    worker.requestStop();
    // Give it one second, a very long time for a loop that reads the flag.
    boolean noticed = worker.awaitStop(PATIENCE);
    Log.line("plain flag: noticed within 1 second: " + (noticed ? "yes" : "NO"));
    Log.line("plain flag: this can vary between runs and JVMs; either way the code is wrong");

    // Wait out the rest of its lifetime, so that it is gone before the next scenario.
    if (worker.awaitStop(Duration.ofSeconds(5))) {
      Log.line("plain flag: worker ended " + (worker.gaveUp() ? "by giving up" : "by the flag"));
    }
  }

  private static void volatileFlag(Check check) throws InterruptedException {
    Log.line("volatile flag: starting the worker");
    VolatileFlagWorker worker = new VolatileFlagWorker();
    worker.start();
    // The same warm-up, so that the two scenarios differ only in the keyword.
    Simulate.io(WARM_UP_MILLIS);

    Log.line("volatile flag: asking the worker to stop");
    worker.requestStop();
    boolean stopped = worker.awaitStop(PATIENCE);
    Log.line("volatile flag: noticed within 1 second: " + (stopped ? "yes" : "NO"));
    check.that("the volatile worker stopped within 1 second", stopped);
  }

  private static void configuration(Check check) throws InterruptedException {
    ConfigHolder holder = new ConfigHolder(ShopConfig.forVersion(1));
    // Written by the reader thread, read here after join(). Guarded by: the thread's end.
    boolean[] allConsistent = {true};
    Thread reader =
        Thread.ofPlatform()
            .name("checkout")
            .daemon()
            .unstarted(() -> {
              ShopConfig seen;
              do {
                // Read once, then use that record: its fields cannot change under our feet.
                seen = holder.current();
                allConsistent[0] &= seen.isConsistent();
                // Leave if interrupted, so that the thread can never be left spinning.
              } while (seen.version() < RELEASES && !Thread.currentThread().isInterrupted());
              Log.line("config: checkout now uses " + seen);
            });

    reader.start();
    // Publish new releases while the reader is looking.
    for (int version = 2; version <= RELEASES; version++) {
      holder.publish(ShopConfig.forVersion(version));
    }

    // join() with a limit: the reader must reach the last release, or we report it.
    boolean finished = reader.join(Duration.ofSeconds(5));
    // Ask it to leave in case it did not finish.
    reader.interrupt();
    check.that("the reader saw the last release", finished);
    check.that("every record the reader saw was consistent", finished && allConsistent[0]);
  }
}
