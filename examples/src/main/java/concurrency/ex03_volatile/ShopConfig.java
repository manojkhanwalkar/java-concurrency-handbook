package concurrency.ex03_volatile;

/**
 * An immutable set of shop settings that belong together. Any thread may read it, because its
 * fields never change. Guide: {@code docs/ex03_volatile.md}.
 *
 * @param version which release of the settings this is
 * @param maxOrders how many orders may be open at once
 * @param timeoutMillis how long a checkout may take
 */
public record ShopConfig(int version, int maxOrders, int timeoutMillis) {

  /** Builds release {@code version}; the other settings follow from it. It does not block. */
  public static ShopConfig forVersion(int version) {
    return new ShopConfig(version, version * 10, version * 100);
  }

  /** Returns true if all settings come from the same release. It does not block. */
  public boolean isConsistent() {
    return equals(forVersion(version));
  }
}
