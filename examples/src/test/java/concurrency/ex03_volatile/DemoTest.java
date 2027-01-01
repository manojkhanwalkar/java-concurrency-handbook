package concurrency.ex03_volatile;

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
  void demoPassesItsClaimsAndReportsBothFlags() throws InterruptedException {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      Demo.run(new Check());
    } finally {
      System.setOut(original);
    }
    String output = bytes.toString(StandardCharsets.UTF_8);

    // The plain flag's outcome can vary, so only its report is asserted, not yes or NO.
    assertTrue(output.contains("plain flag: noticed within 1 second: "), output);
    assertTrue(output.contains("plain flag: worker ended by "), output);
    assertTrue(output.contains("plain flag: this can vary"), output);
    assertTrue(output.contains("volatile flag: noticed within 1 second: yes"), output);
    assertTrue(output.contains("PASS  the reader saw the last release"), output);
    assertTrue(output.contains("PASS  every record the reader saw was consistent"), output);
    assertFalse(output.contains("FAIL"), output);
  }
}
