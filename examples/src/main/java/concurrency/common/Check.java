package concurrency.common;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * Checks the claims a demo makes and turns a false one into a non-zero exit code.
 *
 * <p>Create one per demo, call {@link #that} for each claim and {@link #finish} at the end of
 * {@code main}. Any thread may record a claim; {@code finish} belongs to the main thread, after the
 * others are done. See "Common code" in {@code SPEC.md}.
 */
public final class Check {

  // Guarded by: atomic updates, because any thread may record a claim.
  private final AtomicInteger passed = new AtomicInteger();
  // Guarded by: atomic updates.
  private final AtomicInteger failed = new AtomicInteger();

  private final IntConsumer exit;

  /** Creates a checker that ends the JVM with {@code System.exit} when a claim fails. */
  public Check() {
    this(System::exit);
  }

  // Lets tests see the exit code without ending the test JVM.
  Check(IntConsumer exit) {
    this.exit = exit;
  }

  /** Prints PASS or FAIL for {@code claim} and remembers the result. It does not wait. */
  public void that(String claim, boolean holds) {
    // One atomic increment, so claims recorded at the same moment are all counted.
    (holds ? passed : failed).incrementAndGet();
    System.out.println((holds ? "PASS  " : "FAIL  ") + claim);
  }

  /**
   * Prints the totals. If any claim failed, or none was checked, it exits with code 1; otherwise it
   * returns, so that {@code main} ends normally with code 0.
   */
  public void finish() {
    int good = passed.get();
    int bad = failed.get();
    System.out.println(good + " passed, " + bad + " failed");
    // A demo that checked nothing has proved nothing, so treat it as a failure too.
    if (bad > 0 || good == 0) {
      exit.accept(1);
    }
  }
}
