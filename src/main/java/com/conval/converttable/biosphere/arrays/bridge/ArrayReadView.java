// This optional adapter lives with its consumer's source, in the frozen engine's Java package
// solely to read the package-private frontier and paid-bed indexes. It has no writer.
package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.arrays.ArrayState;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;

public final class ArrayReadView {
  private ArrayReadView() {}

  public record Claim(UUID id, UUID owner, BlockPos root, long revision, int distance) {}

  public record Search(BlockPos source, long cursor, int price) {}

  public static Claim claim(ServerLevel level, Collection<CoreEntity> roots, BlockPos stone) {
    Ecosystem env = EngineModule.level(level);
    if (!env.ready() || env.topologyPending() || !level.hasChunkAt(stone)) return null;
    long p = stone.asLong();
    for (CoreEntity root : roots) {
      if (root.isRemoved() || root.coreId() == null || root.getLevel() != level) continue;
      var c = env.stored(root.coreId());
      if (c == null
          || c.retired
          || !c.rings[0].reached(p)
          || c.claims.pending(Wave.section(p))
          || !c.claims.contains(p)) continue;
      return new Claim(c.id, c.owner, BlockPos.of(c.root), c.rev, c.rings[0].distance(p));
    }
    return null;
  }

  public static boolean effective(
      ServerLevel level, Claim claim, BlockPos pos, BiosphereApi.Stone mode) {
    var c = EngineModule.level(level).stored(claim.id());
    if (c == null || c.retired || !mode.name().equals(c.stones.get(pos.asLong()))) return false;
    if (mode != BiosphereApi.Stone.WARD && mode != BiosphereApi.Stone.LUX) return true;
    var candidates = new ArrayList<ArrayState.Ranked>();
    for (var e : c.stones.long2ObjectEntrySet()) {
      if (mode.name().equals(e.getValue())) {
        long k = e.getLongKey();
        candidates.add(new ArrayState.Ranked(BlockPos.of(k), c.rings[0].distance(k)));
      }
    }
    return ArrayState.active(mode, pos, candidates);
  }

  /**
   * Walk at most 24 paid-bed records per visit; restart only on wrap/removal. Never load a chunk.
   */
  public static Search next(ServerLevel level, UUID core, ItemStack sample, long cursor) {
    var env = EngineModule.level(level);
    var c = env.stored(core);
    if (c == null || c.retired || sample.isEmpty() || c.beds.isEmpty())
      return new Search(null, cursor, 0);
    var keys = c.beds.keySet();
    var it = keys.contains(cursor) ? keys.iterator(cursor) : keys.iterator();
    for (int i = 0; i < Math.min(24, keys.size()); i++) {
      if (!it.hasNext()) it = keys.iterator();
      long k = it.nextLong();
      cursor = k;
      var b = c.beds.get(k);
      if (b.cost <= 0 || b.ash || b.origin != CoreState.Origin.ECO || !env.isLoaded(k)) continue;
      var p = BlockPos.of(k);
      var state = env.state(k);
      var block = state.getBlock();
      // Ordinary pioneers drop themselves. Non-self minerals use the frozen geology's product,
      // not a rerolled prospective loot table. The engine determines the actual stack and price.
      // Bed cost is not an item identifier: e.g. iron & copper share 4W.
      var result =
          switch (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString()) {
            case "minecraft:copper_ore", "minecraft:deepslate_copper_ore" ->
                net.minecraft.world.item.Items.RAW_COPPER;
            case "minecraft:iron_ore", "minecraft:deepslate_iron_ore" ->
                net.minecraft.world.item.Items.RAW_IRON;
            case "minecraft:gold_ore", "minecraft:deepslate_gold_ore" ->
                net.minecraft.world.item.Items.RAW_GOLD;
            case "minecraft:coal_ore", "minecraft:deepslate_coal_ore" ->
                net.minecraft.world.item.Items.COAL;
            case "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore" ->
                net.minecraft.world.item.Items.EMERALD;
            case "minecraft:redstone_ore", "minecraft:deepslate_redstone_ore" ->
                net.minecraft.world.item.Items.REDSTONE;
            case "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore" ->
                net.minecraft.world.item.Items.LAPIS_LAZULI;
            case "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore" ->
                net.minecraft.world.item.Items.DIAMOND;
            case "minecraft:amethyst_cluster" -> net.minecraft.world.item.Items.AMETHYST_SHARD;
            case "minecraft:stone" -> net.minecraft.world.item.Items.COBBLESTONE;
            case "minecraft:deepslate" -> net.minecraft.world.item.Items.COBBLED_DEEPSLATE;
            case "minecraft:grass_block", "minecraft:podzol", "minecraft:mycelium" ->
                net.minecraft.world.item.Items.DIRT;
            case "minecraft:clay" -> net.minecraft.world.item.Items.CLAY_BALL;
            default -> block.asItem();
          };
      boolean match = sample.is(result);
      if (match && env.eligible(c, k, true)) return new Search(p, cursor, b.cost);
    }
    return new Search(null, cursor, 0);
  }

  public static int price(ServerLevel level, UUID core, BlockPos pos) {
    var c = EngineModule.level(level).stored(core);
    if (c == null || c.retired) return 0;
    var b = c.beds.get(pos.asLong());
    return b != null && !b.ash && b.origin == CoreState.Origin.ECO ? b.cost : 0;
  }
}
