package concurrency.ex05_waitnotify;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Check;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class DemoTest {

  @Test
  void slowSideGivesUpWhenNobodyHasToWait() {
    assertThrows(IllegalStateException.class, () -> Demo.awaitOtherSide(new CountDownLatch(1), 1));
  }

  @Test
  void demoPassesItsClaimsAndShowsBothSidesWaiting() throws Exception {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      Demo.run(new Check());
    } finally {
      System.setOut(original);
    }
    String output = bytes.toString(StandardCharsets.UTF_8);

    assertTrue(output.contains("hatch full, waits to put "), output);
    assertTrue(output.contains("hatch empty, waits to take"), output);
    assertTrue(output.contains("notifies all"), output);
    assertTrue(output.contains("PASS  all 8 plates were served once"), output);
    assertTrue(output.contains("PASS  the fast side had to wait"), output);
    assertFalse(output.contains("FAIL"), output);
  }
}
