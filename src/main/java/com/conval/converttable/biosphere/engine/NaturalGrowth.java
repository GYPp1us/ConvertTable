package com.conval.converttable.biosphere.engine;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Witnesses a single synchronous vanilla random growth call, without granting new bed rights. */
final class NaturalGrowth {
  record Edit(BlockPos pos, BlockState old, BlockState now) {}
  record Root(CoreState owner, CoreState.Bed bed, BlockState start) {}

  final BlockPos center;
  final String wood;
  final Map<Long, Root> paid = new HashMap<>();
  final Map<Long, List<Edit>> changes = new LinkedHashMap<>();
  final Set<Long> explicitEdits = new HashSet<>();

  NaturalGrowth(BlockPos center, String wood, Root primary) {
    this.center = center.immutable();
    this.wood = wood;
    paid.put(center.asLong(), primary);
  }

  static String species(BlockState plant) {
    return switch (Ecosystem.ident(plant)) {
      case "minecraft:oak_sapling" -> "oak";
      case "minecraft:spruce_sapling" -> "spruce";
      case "minecraft:birch_sapling" -> "birch";
      case "minecraft:jungle_sapling" -> "jungle";
      case "minecraft:acacia_sapling" -> "acacia";
      case "minecraft:dark_oak_sapling" -> "dark_oak";
      case "minecraft:pale_oak_sapling" -> "pale_oak";
      case "minecraft:cherry_sapling" -> "cherry";
      case "minecraft:mangrove_propagule" -> "mangrove";
      case "minecraft:poplar_sapling" -> "poplar";
      default -> null;
    };
  }

  boolean stem(BlockState s) {
    String id = Ecosystem.ident(s);
    return id.equals("minecraft:" + wood + "_log")
        || wood.equals("mangrove") && id.equals("minecraft:mangrove_roots");
  }

  boolean tissue(BlockState s) {
    String id = Ecosystem.ident(s);
    return stem(s) || id.equals("minecraft:" + wood + "_leaves")
        || wood.equals("poplar") && id.equals("minecraft:yellow_poplar_leaves");
  }

  boolean capture(BlockPos p, BlockState old, BlockState now) {
    long k = p.asLong();
    if (explicitEdits.contains(k)) return false;
    // Only the paid root(s) and actual new matching vanilla tissue. Unknown blocks, support
    // material, and edits outside this small native feature remain ordinary external edits.
    if (!paid.containsKey(k) && !changes.containsKey(k)
        && (Math.abs((long) p.getX() - center.getX()) > 16
            || Math.abs((long) p.getY() - center.getY()) > 32
            || Math.abs((long) p.getZ() - center.getZ()) > 16
            || !old.isAir() || !tissue(now))) return false;
    changes.computeIfAbsent(k, unused -> new ArrayList<>())
        .add(new Edit(p.immutable(), old, now));
    return true;
  }

  boolean paidTransition(Root source, List<Edit> edits, BlockState result, boolean main) {
    BlockState start = source.start();
    if (edits.getFirst().old() != start || edits.getLast().now() != result) return false;
    if (!(main && result.is(start.getBlock())) && !stem(result)) return false;
    // TreeGrower temporarily removes the sapling and restores it if placement fails. A removed
    // block is not a harvest until the observed sequence establishes what was really left there.
    for (int i = 0; i < edits.size(); i++) {
      var e = edits.get(i);
      if (i > 0 && edits.get(i - 1).now() != e.old()) return false;
      if (!(e.now().isAir() || e.now().is(start.getBlock()) || stem(e.now()))) return false;
      if (e.now().is(start.getBlock())
          && e.now().getValue(SaplingBlock.STAGE) < start.getValue(SaplingBlock.STAGE)) return false;
    }
    return true;
  }

  boolean newTissue(List<Edit> edits, BlockState result) {
    if (!edits.getFirst().old().isAir() || !tissue(result) || edits.getLast().now() != result) return false;
    for (int i = 0; i < edits.size(); i++) {
      var e = edits.get(i);
      if (i > 0 && edits.get(i - 1).now() != e.old()) return false;
      if (!tissue(e.now())) return false;
    }
    return true;
  }
}
