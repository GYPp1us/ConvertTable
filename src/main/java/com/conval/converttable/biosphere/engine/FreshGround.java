package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Sparse, positive evidence from a newly generated native chunk. Old terrain is never guessed from
 * appearance.
 */
final class FreshGround {
  private final Ecosystem e;
  private final Long2ObjectOpenHashMap<Chunk> loaded = new Long2ObjectOpenHashMap<>();

  static final class Chunk {
    final Long2ObjectOpenHashMap<Journal.Source> rows = new Long2ObjectOpenHashMap<>();
    final LongOpenHashSet editedWhileLoading = new LongOpenHashSet();
    CompletableFuture<List<Journal.Source>> disk;
  }

  FreshGround(Ecosystem e) {
    this.e = e;
  }

  void unload(long chunk) {
    loaded.remove(chunk);
  }

  void load(LevelChunk c, boolean generated) {
    if (e.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
    long key = c.getPos().pack();
    var part = new Chunk();
    loaded.put(key, part);
    if (!generated) {
      part.disk = e.journal.witnesses(key);
      return;
    }
    // A known generated structure, including a neighbor's bounding reference, is not a nature
    // permit.
    if (!c.getAllStarts().isEmpty() || !c.getAllReferences().isEmpty()) return;
    for (int x : new int[] {3, 11})
      for (int z : new int[] {3, 11}) {
        int wx = c.getPos().getMinBlockX() + x, wz = c.getPos().getMinBlockZ() + z;
        int surface = c.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        for (int off : new int[] {0, 1, 3, 12, 32}) {
          var p = new BlockPos(wx, surface - off, wz);
          if (e.level.isOutsideBuildHeight(p)) continue;
          String block = Ecosystem.ident(c.getBlockState(p));
          String role =
              switch (block) {
                case "minecraft:grass_block",
                    "minecraft:podzol",
                    "minecraft:moss_block",
                    "minecraft:snow_block" ->
                    "surface";
                case "minecraft:dirt", "minecraft:rooted_dirt", "minecraft:mud", "minecraft:clay" ->
                    "subsoil";
                case "minecraft:stone",
                    "minecraft:andesite",
                    "minecraft:diorite",
                    "minecraft:sandstone",
                    "minecraft:terracotta" ->
                    "host";
                case "minecraft:deepslate", "minecraft:tuff" -> "deep_host";
                default -> null;
              };
          if (role != null) {
            String biome = e.level.getBiome(p).unwrapKey().orElseThrow().identifier().toString();
            if (e.catalog.biomes().containsKey(biome))
              part.rows.put(p.asLong(), new Journal.Source(p.asLong(), role, biome, block));
          }
        }
      }
    e.journal.newWitness(key, List.copyOf(part.rows.values()));
  }

  private static long chunk(long pos) {
    return ChunkPos.pack(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4);
  }

  Journal.Source at(long pos) {
    var c = loaded.get(chunk(pos));
    if (c == null) return null;
    if (c.disk != null) {
      if (!c.disk.isDone()) return null;
      if (c.disk.isCompletedExceptionally()) return null;
      for (var r : c.disk.join())
        if (!c.editedWhileLoading.contains(r.pos())) c.rows.put(r.pos(), r);
      c.disk = null;
      c.editedWhileLoading.clear();
    }
    return c.rows.get(pos);
  }

  void edited(long pos) {
    int x0 = BlockPos.getX(pos) & 15, z0 = BlockPos.getZ(pos) & 15;
    if (x0 > 0 && x0 < 15 && z0 > 0 && z0 < 15) {
      var c = loaded.get(chunk(pos));
      if (c == null) return;
      if (c.disk != null && c.disk.isDone()) at(pos);
      if (c.disk == null && c.rows.isEmpty()) return;
    }
    var hits = new LongArrayList();
    for (int x = -1; x <= 1; x++)
      for (int y = -1; y <= 1; y++)
        for (int z = -1; z <= 1; z++) {
          long p = Wave.offset(pos, x, y, z);
          var c = loaded.get(chunk(p));
          if (c == null) continue;
          if (c.disk != null) {
            if (c.disk.isDone()) at(p);
            else {
              c.editedWhileLoading.add(p);
              hits.add(p);
            }
          }
          if (c.rows.remove(p) != null) hits.add(p);
        }
    e.journal.invalidateWitness(hits.toLongArray());
  }
}
