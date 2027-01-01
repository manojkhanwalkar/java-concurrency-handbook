package concurrency.ex04_synchronized;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Check;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class DemoTest {

  // A replay whose other till never comes must fail, not hang.
  @Test
  void barrierFailuresAreReportedAndKeepTheInterrupt() {
    CyclicBarrier barrier = new CyclicBarrier(2);
    Thread.currentThread().interrupt();

    assertThrows(IllegalStateException.class, () -> Demo.meet(barrier));
    // interrupted() also clears the flag, so that it does not leak into other tests.
    assertTrue(Thread.interrupted(), "the interrupt request was lost");
    // The interrupted wait broke the barrier, so the next arrival fails at once.
    assertThrows(IllegalStateException.class, () -> Demo.meet(barrier));
  }

  @Test
  void demoPassesItsClaims() throws Exception {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      Demo.run(new Check());
    } finally {
      System.setOut(original);
    }
    String output = bytes.toString(StandardCharsets.UTF_8);

    assertTrue(output.contains("PASS  the unlocked office sold its last ticket twice"), output);
    assertTrue(output.contains("PASS  the locked office handed out exactly its stock"), output);
    assertTrue(output.contains("PASS  two locks lost the refunded ticket"), output);
    assertTrue(output.contains("PASS  a group is sold whole or not at all"), output);
    assertTrue(output.contains("unlocked: stock 10000, handed out "), output);
    assertFalse(output.contains("FAIL"), output);
  }
}
