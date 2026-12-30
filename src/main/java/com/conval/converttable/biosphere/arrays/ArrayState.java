package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.engine.BiosphereApi.Stone;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class ArrayState {
  private ArrayState() {}

  public enum Status {
    UNBOUND,
    JOINING,
    ACTIVE,
    REDUNDANT,
    SLOW,
    FROZEN,
    NO_SAMPLE,
    SEARCHING,
    CHARGING,
    PRODUCING,
    RESTING,
    UNSEALED,
    FULL,
    OWNER_AWAY,
    RECONCILE,
    THAW_PENDING,
    SPROUTING,
    STRAINED;

    public Component label() {
      return Component.translatable(
          "arrays.convert_table." + name().toLowerCase(java.util.Locale.ROOT));
    }
  }

  public record Ranked(BlockPos position, int pathCost) {}

  public static final Comparator<Ranked> ORDER =
      Comparator.comparingInt(Ranked::pathCost)
          .thenComparingInt(x -> x.position().getX())
          .thenComparingInt(x -> x.position().getY())
          .thenComparingInt(x -> x.position().getZ());

  public static boolean active(Stone mode, BlockPos pos, List<Ranked> entries) {
    int limit = mode == Stone.WARD ? 1 : mode == Stone.LUX ? 3 : Integer.MAX_VALUE;
    return entries.stream().sorted(ORDER).limit(limit).anyMatch(r -> r.position().equals(pos));
  }
}
