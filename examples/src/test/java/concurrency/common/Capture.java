package concurrency.common;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** Collects what a piece of code prints to {@code System.out}. */
final class Capture {

  /** Code that prints and may throw. */
  interface Printing {
    void run() throws Exception;
  }

  private Capture() {}

  static String of(Printing code) throws Exception {
    PrintStream original = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      code.run();
    } finally {
      // Always put the real stream back, or later tests would print into the buffer.
      System.setOut(original);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }
}
