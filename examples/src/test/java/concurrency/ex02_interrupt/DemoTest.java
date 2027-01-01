package concurrency.ex02_interrupt;

import static org.junit.jupiter.api.Assertions.assertEquals;

import concurrency.common.Check;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class DemoTest {

  // Proves that every claim the demo makes holds. main() is not called, as it may exit the JVM.
  @Test
  void everyClaimOfTheStoryHolds() throws Exception {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      Demo.tellStory(new Check());
    } finally {
      System.setOut(original);
    }

    String out = bytes.toString(StandardCharsets.UTF_8);
    assertEquals(0, out.lines().filter(line -> line.startsWith("FAIL")).count(), out);
    assertEquals(9, out.lines().filter(line -> line.startsWith("PASS")).count(), out);
  }
}
