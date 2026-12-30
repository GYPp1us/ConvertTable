// Test-only readouts from the ledger and a reproducible time-compression fixture.
package com.conval.converttable.biosphere.engine;

import java.util.*;
import net.minecraft.server.level.ServerLevel;

public final class ArrayFixtures {
  public static int rate(ServerLevel l, UUID id) {
    return EngineModule.level(l).stored(id).tempo();
  }

  public static long clock(ServerLevel l, UUID id) {
    return EngineModule.level(l).stored(id).clock100;
  }

  public static int pressure(ServerLevel l, UUID id) {
    return EngineModule.level(l).stored(id).book.pressure.intValue();
  }

  public static int paid(ServerLevel l, UUID id) {
    int n = 0;
    for (var b : EngineModule.level(l).stored(id).beds.values())
      if (b.cost > 0 && b.origin == CoreState.Origin.ECO) n++;
    return n;
  }

  /**
   * One normal ledger interval. Occupancy is taken from already eligible, physically built columns;
   * the output still requires the actual engine's placement, loot and harvesting.
   */
  public static void month(
      ServerLevel l, UUID id, java.util.List<net.minecraft.core.BlockPos> tiles) {
    var c = EngineModule.level(l).stored(id);
    int[] a = new int[4];
    int ash = 0;
    for (var at : tiles) {
      var bed = c.beds.get(at.asLong());
      a[Book.FAMILIES.indexOf(bed.slate)]++;
      if (bed.ash) ash++;
    }
    for (int i = 0; i < 1200; i++) {
      c.book.advance(a, ash, c.lux(), c.ward());
      c.loadedTick++;
    }
    c.book.settleCredits(false, 0);
  }
}
