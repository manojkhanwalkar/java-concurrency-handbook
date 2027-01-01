package concurrency.common;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class LogTest {

  private static String logFrom(Thread.Builder builder) throws Exception {
    AtomicReference<Thread> started = new AtomicReference<>();
    return Capture.of(() -> {
      started.set(builder.start(() -> Log.line("hello")));
      assertTrue(started.get().join(Duration.ofSeconds(5)));
    });
  }

  @Test
  void showsElapsedTimeAndThreadName() throws Exception {
    String out = logFrom(Thread.ofPlatform().name("worker-7"));

    assertTrue(out.matches("\\s*\\d+ ms \\[worker-7] hello\\R"), out);
  }

  @Test
  void marksVirtualThreads() throws Exception {
    String out = logFrom(Thread.ofVirtual().name("light"));

    assertTrue(out.matches("\\s*\\d+ ms \\[light \\(virtual\\)] hello\\R"), out);
  }

  @Test
  void showsTheIdOfAnUnnamedThread() throws Exception {
    String out = logFrom(Thread.ofVirtual());

    assertTrue(out.matches("\\s*\\d+ ms \\[#\\d+ \\(virtual\\)] hello\\R"), out);
  }

  @Test
  void elapsedTimeMovesForward() throws Exception {
    String first = Capture.of(() -> Log.line("a"));
    Simulate.cpu(20);
    String second = Capture.of(() -> Log.line("b"));

    assertTrue(millis(second) - millis(first) >= 19, first + second);
    // Counted from the start of the run, not from some arbitrary point of the clock.
    assertTrue(millis(second) < Duration.ofMinutes(10).toMillis(), second);
  }

  @Test
  void leavesTheInterruptFlagSet() throws Exception {
    Thread.currentThread().interrupt();

    Capture.of(() -> Log.line("hello"));

    // interrupted() reads and clears the flag, so later tests are not affected.
    assertTrue(Thread.interrupted());
  }

  private static long millis(String line) {
    return Long.parseLong(line.strip().split(" ", 2)[0]);
  }
}
