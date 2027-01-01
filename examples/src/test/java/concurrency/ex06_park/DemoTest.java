package concurrency.ex06_park;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Check;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class DemoTest {

  @Test
  void demoPassesEveryClaim() throws InterruptedException {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      Demo.run(new Check());
    } finally {
      System.setOut(original);
    }
    String output = bytes.toString(StandardCharsets.UTF_8);

    assertTrue(output.contains("PASS  an early unpark is remembered"), output);
    assertTrue(output.contains("PASS  two unparks store only one permit"), output);
    assertTrue(output.contains("PASS  park returns without throwing when interrupted"), output);
    assertTrue(output.contains("PASS  nobody starts while the gate is closed"), output);
    assertTrue(output.contains("PASS  the withdrawn runner left"), output);
    assertTrue(output.contains("PASS  all other runners started"), output);
    assertTrue(output.contains("PASS  a late runner passes the open gate"), output);
    assertTrue(output.contains("PASS  nobody is left registered at the gate"), output);
    assertFalse(output.contains("FAIL"), output);
  }
}
