package concurrency.ex03_volatile;

/**
 * Publishes the current {@link ShopConfig} to many threads without a lock.
 *
 * <p>The problem: readers must see a new configuration soon, and never half of one. The idea: build
 * a whole immutable record, then replace one volatile reference to it. Any thread may call {@link
 * #current} and {@link #publish}. Guide: {@code docs/ex03_volatile.md}.
 */
public final class ConfigHolder {

  // Read and written by any thread. Guarded by: volatile.
  private volatile ShopConfig current;

  /** Creates a holder that starts with {@code initial}. */
  public ConfigHolder(ShopConfig initial) {
    this.current = initial;
  }

  /**
   * Returns the latest configuration. It does not block. Call it once per piece of work and use
   * that one record, because a second call may return a newer one.
   */
  public ShopConfig current() {
    // A volatile read: we see the newest reference, and the record behind it is complete.
    return current;
  }

  /**
   * Replaces the configuration. It does not block. If two threads publish at once, one of the two
   * wins; this is not a way to change a value based on the old one.
   */
  public void publish(ShopConfig next) {
    // One write swaps all settings together. A reader gets the old record or the new one.
    current = next;
  }
}
