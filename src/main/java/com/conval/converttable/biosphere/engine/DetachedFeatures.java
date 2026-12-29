package com.conval.converttable.biosphere.engine;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Pure planning: this object cannot return, find, or unwrap a live Level. Even BulkSectionAccess
 * sees private chunks.
 */
final class DetachedFeatures {
  static final class Unsupported extends RuntimeException {
    Unsupported(String s) {
      super(s);
    }
  }

  record Effect(BlockPos pos, Block block, int delay) {}

  record Shape(Map<BlockPos, BlockState> blocks, List<Effect> effects, boolean vein) {}

  private static final Comparator<BlockPos> ORDER =
      Comparator.<BlockPos>comparingInt(BlockPos::getX)
          .thenComparingInt(BlockPos::getZ)
          .thenComparingInt(BlockPos::getY);

  static int top(
      ChunkGenerator generator, RandomState random, LevelHeightAccessor height, int x, int z) {
    var column = generator.getBaseColumn(x, z, height, random);
    int y = height.getMaxY();
    while (y > height.getMinY() && !column.isSolid(y)) y--;
    return y;
  }

  static int offset(int x, int z, int nativeY, int centerY, int bedY, int roof) {
    int cx = Math.floorDiv(x, 48) * 48 + 24, cz = Math.floorDiv(z, 48) * 48 + 24;
    double r = Math.hypot(x - cx, z - cz);
    if (r > 24) return 0;
    double a = Math.clamp((24 - r) / 6, 0, 1);
    int proposed = (int) Math.rint(Math.clamp((nativeY - centerY) / 2.0, -2, 2) * a);
    int clipped = Math.min(roof - 2, bedY + proposed) - bedY;
    return Math.abs(clipped) > 2 ? 0 : clipped;
  }

  static long seed(long seed, String dimension, long site, String candidate) {
    return net.minecraft.util.Mth.getSeed(BlockPos.of(site))
        ^ seed
        ^ ((long) dimension.hashCode() << 32)
        ^ candidate.hashCode();
  }

  static Shape ore(
      Feature feature,
      ChunkGenerator generator,
      PalettedContainerFactory palettes,
      BlockPos anchor,
      BlockState host,
      long seed) {
    int minY = (anchor.getY() - 14) & ~15;
    var height = LevelHeightAccessor.create(minY, 48);
    var scratch = new HashMap<Long, ProtoChunk>();
    for (int cx = (anchor.getX() - 15) >> 4; cx <= (anchor.getX() + 15) >> 4; cx++)
      for (int cz = (anchor.getZ() - 15) >> 4; cz <= (anchor.getZ() + 15) >> 4; cz++) {
        var pos = new ChunkPos(cx, cz);
        var chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, palettes, null);
        scratch.put(pos.pack(), chunk);
        for (var sec : chunk.getSections())
          for (int x = 0; x < 16; x++)
            for (int y = 0; y < 16; y++)
              for (int z = 0; z < 16; z++) sec.setBlockState(x, y, z, host, false);
      }
    WorldGenLevel world =
        proxy(
            (o, m, a) ->
                switch (m.getName()) {
                  case "getMinY" -> height.getMinY();
                  case "getMaxY" -> height.getMaxY();
                  case "getHeight" -> height.getHeight();
                  case "getSectionsCount" -> height.getSectionsCount();
                  case "getSectionIndex" -> height.getSectionIndex((int) a[0]);
                  case "getChunk" -> {
                    var chunk = scratch.get(ChunkPos.pack((int) a[0], (int) a[1]));
                    if (chunk == null) throw new Unsupported("feature left detached chunks");
                    yield chunk;
                  }
                  case "anyHeightMatches", "ensureCanWrite" -> true;
                  default -> throw new Unsupported("unapproved ore effect: " + m.getName());
                });
    var out = new TreeMap<BlockPos, BlockState>(ORDER);
    if (!feature.place(world, generator, RandomSource.create(seed), anchor))
      return new Shape(Map.of(), List.of(), true);
    for (var chunk : scratch.values())
      for (int x = 0; x < 16; x++)
        for (int z = 0; z < 16; z++)
          for (int y = height.getMinY(); y <= height.getMaxY(); y++) {
            var p =
                new BlockPos(
                    chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
            var st = chunk.getBlockState(p);
            if (st != host) {
              if (st.hasBlockEntity() || !st.getFluidState().isEmpty())
                throw new Unsupported("unapproved geological effect");
              out.put(p, st);
            }
          }
    return new Shape(Collections.unmodifiableMap(out), List.of(), true);
  }

  @SuppressWarnings("unchecked")
  static Shape tree(Feature feature, ChunkGenerator generator, BlockPos anchor, long seed) {
    var writes = new TreeMap<BlockPos, BlockState>(ORDER);
    var effects = new ArrayList<Effect>();
    var rand = RandomSource.create(seed);
    java.util.function.Function<BlockPos, BlockState> get =
        p -> {
          if (Math.abs(p.getX() - anchor.getX()) > 10
              || Math.abs(p.getZ() - anchor.getZ()) > 10
              || Math.abs(p.getY() - anchor.getY()) > 16)
            throw new Unsupported("tree left detached envelope");
          return writes.getOrDefault(
              p,
              p.getY() < anchor.getY()
                  ? Blocks.DIRT.defaultBlockState()
                  : Blocks.AIR.defaultBlockState());
        };
    WorldGenLevel proxy =
        proxy(
            (o, m, a) ->
                switch (m.getName()) {
                  case "getMinY" -> anchor.getY() - 16;
                  case "getMaxY" -> anchor.getY() + 16;
                  case "getHeight" -> 33;
                  case "getRandom" -> rand;
                  case "getBlockState" -> get.apply((BlockPos) a[0]);
                  case "getFluidState" -> get.apply((BlockPos) a[0]).getFluidState();
                  case "isEmptyBlock" -> get.apply((BlockPos) a[0]).isAir();
                  case "isStateAtPosition" ->
                      ((Predicate<BlockState>) a[1]).test(get.apply((BlockPos) a[0]));
                  case "isFluidAtPosition" ->
                      ((Predicate<Object>) a[1]).test(get.apply((BlockPos) a[0]).getFluidState());
                  case "setBlock" -> {
                    var p = ((BlockPos) a[0]).immutable();
                    get.apply(p);
                    var s = (BlockState) a[1];
                    if (s.hasBlockEntity() || !s.getFluidState().isEmpty())
                      throw new Unsupported("unapproved tree output");
                    writes.put(p, s);
                    if (writes.size() > 64) throw new Unsupported("whole tree exceeds 64 writes");
                    yield true;
                  }
                  case "scheduleTick" -> {
                    if (!(a[1] instanceof LeavesBlock leaves))
                      throw new Unsupported("unapproved scheduled effect");
                    effects.add(new Effect(((BlockPos) a[0]).immutable(), leaves, (int) a[2]));
                    yield null;
                  }
                  default -> throw new Unsupported("unapproved tree effect: " + m.getName());
                });
    if (!feature.place(proxy, generator, rand, anchor))
      return new Shape(Map.of(), List.of(), false);
    return new Shape(Collections.unmodifiableMap(writes), List.copyOf(effects), false);
  }

  private static WorldGenLevel proxy(InvocationHandler h) {
    return (WorldGenLevel)
        Proxy.newProxyInstance(
            DetachedFeatures.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class}, h);
  }
}
