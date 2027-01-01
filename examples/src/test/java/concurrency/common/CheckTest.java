package concurrency.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CheckTest {

  private final List<Integer> exits = new ArrayList<>();

  @Test
  void printsPassAndDoesNotExitWhenEveryClaimHolds() throws Exception {
    Check check = new Check(exits::add);

    String out =
        Capture.of(() -> {
          check.that("one plus one is two", true);
          check.finish();
        });

    assertEquals(List.of("PASS  one plus one is two", "1 passed, 0 failed"), out.lines().toList());
    assertEquals(List.of(), exits);
  }

  @Test
  void exitsWithOneWhenClaimFails() throws Exception {
    Check check = new Check(exits::add);

    String out =
        Capture.of(() -> {
          check.that("holds", true);
          check.that("does not hold", false);
          check.finish();
        });

    assertTrue(out.contains("FAIL  does not hold"), out);
    assertTrue(out.contains("1 passed, 1 failed"), out);
    assertEquals(List.of(1), exits);
  }

  @Test
  void exitsWithOneWhenNothingWasChecked() throws Exception {
    Capture.of(() -> new Check(exits::add).finish());

    assertEquals(List.of(1), exits);
  }

  @Test
  void countsClaimsMadeAtTheSameTime() throws Exception {
    Check check = new Check(exits::add);

    String out =
        Capture.of(() -> {
          Together.run(
              8,
              index -> {
                for (int i = 0; i < 100; i++) {
                  check.that("claim", true);
                }
              });
          check.finish();
        });

    assertTrue(out.contains("800 passed, 0 failed"));
  }

  @Test
  void publicCheckerReturnsNormallyWhenClaimsHold() throws Exception {
    // This uses the real System.exit, which must not be reached here.
    Check check = new Check();

    String out =
        Capture.of(() -> {
          check.that("holds", true);
          check.finish();
        });

    assertTrue(out.contains("1 passed, 0 failed"), out);
  }
}
