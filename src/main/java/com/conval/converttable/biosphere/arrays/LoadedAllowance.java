package com.conval.converttable.biosphere.arrays;

/**
 * An additional, per-machine clock. The authoritative per-core ledger still admits/debits each
 * actual harvest. This clock prevents a stopped or changed machine banking the core's whole age.
 */
final class LoadedAllowance {
  private static final long MINUTE = 1200L;
  private long units;

  static long price(int cost) {
    return Math.max(0L, (long) cost) * MINUTE;
  }

  long read() {
    return units;
  }

  void restore(long saved, int cost) {
    units = Math.clamp(saved, 0L, price(Math.max(4, cost)));
  }

  void tick(int cost) {
    units = Math.min(price(Math.max(4, cost)), units + 4);
  }

  boolean affords(int cost) {
    return cost > 0 && units >= price(cost);
  }

  void debit(int cost) {
    if (!affords(cost)) throw new IllegalStateException("Unfunded harvest settlement");
    units -= price(cost);
  }

  void reset() {
    units = 0;
  }
}
