package concurrency.ex03_volatile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import concurrency.common.Await;
import concurrency.common.Together;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class ConfigHolderTest {

  private static final int RELEASES = 200_000;
  private static final int ROUNDS = 5;

  @Test
  void readersNeverSeeHalfAnUpdateAndNeverGoBackwards() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      ConfigHolder holder = new ConfigHolder(ShopConfig.forVersion(1));
      // One writer (thread 0) and three readers, released at the same moment.
      Together.run(
          4,
          index -> {
            if (index == 0) {
              for (int version = 2; version <= RELEASES; version++) {
                holder.publish(ShopConfig.forVersion(version));
              }
            } else {
              readUntilLast(holder);
            }
          });
    }
  }

  // The reader has its own deadline, so that a value it never sees fails with a named assertion.
  private static void readUntilLast(ConfigHolder holder) {
    long start = System.nanoTime();
    long budget = Duration.ofSeconds(5).toNanos();
    int last = 0;
    while (last < RELEASES) {
      ShopConfig seen = holder.current();
      assertTrue(seen.isConsistent(), () -> "half-updated configuration: " + seen);
      int previous = last;
      assertTrue(seen.version() >= previous, () -> seen + " is older than version " + previous);
      last = seen.version();
      assertTrue(System.nanoTime() - start < budget, "reader never saw the last release");
    }
  }

  // The reader first spins long enough for its loop to be compiled, and only then is the new
  // release
  // published. Without volatile on the holder's field the compiled loop can miss it.
  @Test
  void compiledReaderLoopSeesLaterRelease() throws InterruptedException {
    ConfigHolder holder = new ConfigHolder(ShopConfig.forVersion(1));
    Thread reader =
        Thread.ofPlatform()
            .name("spinning-reader")
            .daemon()
            .start(() -> spinUntilNewRelease(holder));
    Await.until(
        () ->
            ManagementFactory.getThreadMXBean().getThreadCpuTime(reader.threadId())
                >= Duration.ofMillis(300).toNanos(),
        Duration.ofSeconds(15));

    holder.publish(ShopConfig.forVersion(2));

    assertTrue(reader.join(Duration.ofSeconds(5)), "compiled reader never saw the new release");
  }

  // A stuck reader ends by itself, so that a failure does not leave a core busy.
  private static void spinUntilNewRelease(ConfigHolder holder) {
    long start = System.nanoTime();
    long lifetime = Duration.ofSeconds(30).toNanos();
    long count = 0;
    while (holder.current().version() == 1) {
      if ((++count & 0xFFFFF) == 0 && System.nanoTime() - start >= lifetime) {
        return;
      }
    }
  }

  @Test
  void holderStartsWithTheFirstConfiguration() {
    ShopConfig first = ShopConfig.forVersion(7);

    assertEquals(first, new ConfigHolder(first).current());
  }

  @Test
  void mixedSettingsAreNotConsistent() {
    assertTrue(ShopConfig.forVersion(3).isConsistent());
    assertFalse(new ShopConfig(3, 20, 300).isConsistent());
    assertFalse(new ShopConfig(3, 30, 200).isConsistent());
  }
}
