package com.conval.converttable.biosphere.engine;

import java.io.*;
import java.math.*;
import java.util.*;

/** Loaded column-time ledger. One 1200-tick period divvies up ONE production stream. */
final class Book {
  static final int PERIOD = 1200;
  static final List<String> FAMILIES = List.of("wood", "water", "open", "rock");
  static final BigDecimal ZERO = BigDecimal.ZERO,
      ONE = BigDecimal.ONE,
      SIXTEEN = BigDecimal.valueOf(16);
  static final MathContext MC = new MathContext(34, RoundingMode.HALF_EVEN);
  final long[] exposure = new long[4], issued = new long[4];
  boolean outputBlocked;
  final BigDecimal[] slates = {ZERO, ZERO, ZERO, ZERO};
  BigDecimal balance = ZERO,
      capacity = ZERO,
      stock = ZERO,
      regen = ZERO,
      repair = ZERO,
      ore = ZERO,
      pressure = ZERO,
      ashDemand = ZERO;
  long minutes;
  int ticks, quiet;
  boolean dormant, wakeNext, everFunded;

  private static BigDecimal d(long x) {
    return BigDecimal.valueOf(x);
  }

  private static BigDecimal decimal(String x) {
    return new BigDecimal(x);
  }

  private static BigDecimal div(BigDecimal a, BigDecimal b) {
    return a.divide(b, MC);
  }

  void advance(int[] active, int ash, int lux, boolean ward) {
    int total = 0;
    for (int i = 0; i < 4; i++) {
      total += active[i];
      exposure[i] += active[i];
    }
    if (total == 0) return; // no dormant catch-up or invented offline work
    if (++ticks < PERIOD) return;
    ticks = 0;
    minutes++;
    long sum = 0;
    for (long t : exposure) sum += t;
    BigDecimal a = div(d(sum), d(PERIOD)), r = div(a, SIXTEEN), cap = r.multiply(d(ward ? 12 : 8));
    if (!everFunded) {
      balance = cap;
      everFunded = true;
    } else if (capacity.signum() > 0 && cap.compareTo(capacity) != 0)
      balance = div(balance.multiply(cap), capacity).min(cap);
    capacity = cap;
    var maxStock = r.multiply(SIXTEEN);
    var t = r.multiply(ONE.add(decimal("0.10").multiply(d(Math.clamp(lux, 0, 3)))));
    var f = ONE.subtract(div(d(ash), a)).max(ZERO).min(ONE);
    var spend = pressure;
    pressure = ZERO;
    stock = stock.subtract(spend).max(ZERO);
    if (wakeNext) {
      dormant = false;
      wakeNext = false;
    }
    quiet = spend.signum() == 0 ? Math.min(quiet + 1, 1_000_000) : 0;
    regen = ZERO;
    repair = ZERO;
    ashDemand = ZERO; // unmatched work is not a second month's mint
    if (dormant) {
      balance =
          (spend.signum() == 0 ? balance.add(t.multiply(decimal("0.35"))) : balance.subtract(spend))
              .max(ZERO)
              .min(cap);
      if (spend.signum() != 0)
        ashDemand = a.subtract(d(ash)).max(ZERO).min(r.multiply(decimal(ward ? "0.75" : "1.5")));
      if (quiet >= 6 && balance.compareTo(cap.multiply(decimal("0.60"))) >= 0) wakeNext = true;
    } else {
      var loss =
          spend
              .min(r.multiply(decimal("0.9")))
              .multiply(ONE.subtract(div(stock, maxStock.multiply(decimal("0.30")))).max(ZERO));
      balance = balance.add(t.multiply(f)).subtract(spend).subtract(loss).max(ZERO).min(cap);
      if (balance.compareTo(cap.multiply(decimal("0.25"))) <= 0) {
        dormant = true;
        ashDemand = a.subtract(d(ash)).max(ZERO).min(r.multiply(decimal(ward ? "0.75" : "1.5")));
      } else {
        repair = t.multiply(decimal("0.25")).min(d(ash));
        var u = t.subtract(repair).min(t.multiply(f));
        BigDecimal credit = ZERO;
        if (balance.compareTo(cap.multiply(decimal("0.70"))) >= 0
            && stock.compareTo(maxStock.multiply(decimal("0.25"))) >= 0) {
          credit = u.multiply(decimal("0.08"));
          for (int i = 0; i < 4; i++) {
            var next = slates[i].add(div(credit.multiply(d(exposure[i])), d(sum)));
            slates[i] = outputBlocked ? next.min(SIXTEEN) : next;
          }
        }
        // Fractional material entitlements, unlike unused whole jobs, carry to make one-column beds
        // viable.
        var available = u.subtract(credit).min(maxStock.subtract(stock).max(ZERO));
        regen = available;
      }
    }
    Arrays.fill(exposure, 0L);
  }

  // Keep the unspent fractional ordinary/repair/ash work. An unplaceable whole candidate never
  // draws a second account.
  BigDecimal materialFraction = ZERO, repairFraction = ZERO, ashFraction = ZERO;

  void settleCredits(boolean eligibleOre, int oreCost) {
    var orePart =
        eligibleOre && !dormant
            ? regen.multiply(decimal("0.25")).min(d(oreCost).subtract(ore).max(ZERO))
            : ZERO;
    ore = eligibleOre ? ore.add(orePart).min(d(oreCost)) : ZERO;
    regen = regen.subtract(orePart).add(materialFraction);
    materialFraction = regen.remainder(ONE);
    regen = regen.setScale(0, RoundingMode.DOWN);
    repair = repair.add(repairFraction);
    repairFraction = repair.remainder(ONE);
    repair = repair.setScale(0, RoundingMode.DOWN);
    ashDemand = ashDemand.add(ashFraction);
    ashFraction = ashDemand.remainder(ONE);
    ashDemand = ashDemand.setScale(0, RoundingMode.DOWN);
  }

  void paid(int cost, boolean mineral) {
    var amount = d(cost);
    if (mineral) ore = ore.subtract(amount);
    else regen = regen.subtract(amount);
    stock = stock.add(amount);
  }

  void harvested(int cost) {
    pressure = pressure.add(d(cost));
  }

  void write(DataOutput out) throws IOException {
    out.writeLong(minutes);
    out.writeInt(ticks);
    out.writeInt(quiet);
    out.writeBoolean(dormant);
    out.writeBoolean(wakeNext);
    out.writeBoolean(everFunded);
    out.writeBoolean(outputBlocked);
    for (long n : issued) out.writeLong(n);
    for (long n : exposure) out.writeLong(n);
    for (var n : slates) out.writeUTF(n.toPlainString());
    for (var n :
        List.of(
            balance,
            capacity,
            stock,
            regen,
            repair,
            ore,
            pressure,
            ashDemand,
            materialFraction,
            repairFraction,
            ashFraction)) out.writeUTF(n.toPlainString());
  }

  static Book read(DataInput in) throws IOException {
    var b = new Book();
    b.minutes = in.readLong();
    b.ticks = in.readInt();
    b.quiet = in.readInt();
    b.dormant = in.readBoolean();
    b.wakeNext = in.readBoolean();
    b.everFunded = in.readBoolean();
    b.outputBlocked = in.readBoolean();
    for (int i = 0; i < 4; i++) b.issued[i] = in.readLong();
    for (int i = 0; i < 4; i++) b.exposure[i] = in.readLong();
    for (int i = 0; i < 4; i++) b.slates[i] = new BigDecimal(in.readUTF());
    b.balance = val(in);
    b.capacity = val(in);
    b.stock = val(in);
    b.regen = val(in);
    b.repair = val(in);
    b.ore = val(in);
    b.pressure = val(in);
    b.ashDemand = val(in);
    b.materialFraction = val(in);
    b.repairFraction = val(in);
    b.ashFraction = val(in);
    return b;
  }

  private static BigDecimal val(DataInput in) throws IOException {
    return new BigDecimal(in.readUTF());
  }
}
