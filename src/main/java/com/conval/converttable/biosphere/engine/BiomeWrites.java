package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.shorts.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.*;

/**
 * Apply final block-resolution biomes, not noise quart biomes. Broadcast only approved, dirty,
 * tracked columns.
 */
final class BiomeWrites {
  private record Cell(CoreState c, long revision, String target, byte[] signature) {}

  private static java.security.MessageDigest digester() {
    try {
      return java.security.MessageDigest.getInstance("SHA-256");
    } catch (java.security.NoSuchAlgorithmException broken) {
      throw new ExceptionInInitializerError(broken);
    }
  }

  private final java.security.MessageDigest digest = digester();
  private final IdentityHashMap<Holder<Biome>, byte[]> sourceKeys = new IdentityHashMap<>();
  private final byte[] number = new byte[8];

  private void feedLong(long n) {
    for (int i = 7; i >= 0; i--) {
      number[i] = (byte) n;
      n >>>= 8;
    }
    digest.update(number);
  }

  private byte[] sourceKey(Holder<Biome> row) {
    var key = sourceKeys.get(row);
    if (key != null) return key;
    key =
        digester()
            .digest(
                row.unwrapKey()
                    .orElseThrow()
                    .identifier()
                    .toString()
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    sourceKeys.put(row, key);
    return key;
  }

  private final Long2ObjectLinkedOpenHashMap<Short2ObjectOpenHashMap<Cell>> pending =
      new Long2ObjectLinkedOpenHashMap<>();
  private final Long2LongLinkedOpenHashMap dirty = new Long2LongLinkedOpenHashMap();
  private final Map<String, Holder<Biome>> handles = new HashMap<>();
  long changed, sent, bytes, generated;
  long debt, clock, stagedSince;
  private final Long2LongLinkedOpenHashMap waiting = new Long2LongLinkedOpenHashMap(),
      sending = new Long2LongLinkedOpenHashMap();

  long oldest() {
    long earliest = clock;
    if (!waiting.isEmpty()) earliest = Math.min(earliest, waiting.get(waiting.firstLongKey()));
    if (staged != null) earliest = Math.min(earliest, stagedSince);
    if (!sending.isEmpty()) earliest = Math.min(earliest, sending.get(sending.firstLongKey()));
    return Math.max(0, clock - earliest);
  }

  private long sequence;

  private final IdentityHashMap<CoreState, Cell> shared = new IdentityHashMap<>();

  void queue(CoreState c, long p, String biome) {
    var cell = shared.get(c);
    if (cell == null || cell.revision != c.sealRev || !cell.target.equals(biome)) {
      byte[] key =
          digester()
              .digest(
                  (c.id + "/" + c.sealRev + "/" + biome)
                      .getBytes(java.nio.charset.StandardCharsets.UTF_8));
      cell = new Cell(c, c.sealRev, biome, key);
      shared.put(c, cell);
    }
    waiting.putIfAbsent(Wave.section(p), clock);
    pending
        .computeIfAbsent(Wave.section(p), k -> new Short2ObjectOpenHashMap<>())
        .put(Wave.local(p), cell);
  }

  void reset() {
    pending.clear();
    waiting.clear();
    staged = null;
    handles.clear();
    shared.clear();
    sourceKeys.clear();
  }

  private record Batch(
      long sec,
      Short2ObjectOpenHashMap<Cell> cells,
      Short2ObjectOpenHashMap<Holder<Biome>> expected,
      String op) {}

  private Batch staged;

  private long sectionEstimate = 80_000, networkEstimate = 60_000;

  private static long forecast(long prior, long measured) {
    return Math.clamp((prior * 7 + Math.min(measured, 2_000_000L)) / 8, 15_000L, 850_000L);
  }

  void flushOne(Ecosystem e, EngineModule.TickBudget b) {
    if (b.sections > 0 || !b.fits(sectionEstimate) || staged == null && pending.isEmpty()) return;
    long started = System.nanoTime();
    try {
      applyOne(e, b);
    } finally {
      sectionEstimate = forecast(sectionEstimate, System.nanoTime() - started);
    }
  }

  private Holder<Biome> target(Ecosystem e, String key) {
    Holder<Biome> result = handles.get(key);
    if (result != null) return result;
    result =
        e.level
            .registryAccess()
            .lookupOrThrow(Registries.BIOME)
            .getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(key)));
    handles.put(key, result);
    return result;
  }

  private void applyOne(Ecosystem e, EngineModule.TickBudget b) {
    if (b.sections > 0 || !b.time()) return;
    if (staged == null) {
      if (pending.isEmpty()) return;
      long sec = pending.firstLongKey();
      var rows = pending.removeFirst();
      stagedSince = waiting.remove(sec);
      if (rows.size() > 192) {
        var remaining = rows;
        rows = new Short2ObjectOpenHashMap<>();
        var iterator = remaining.short2ObjectEntrySet().fastIterator();
        while (rows.size() < 192 && iterator.hasNext()) {
          var row = iterator.next();
          rows.put(row.getShortKey(), row.getValue());
          iterator.remove();
        }
        pending.put(sec, remaining);
        waiting.put(sec, stagedSince);
      }
      int sx = SectionPos.x(sec), sy = SectionPos.y(sec), sz = SectionPos.z(sec);
      var ch = e.level.getChunkSource().getChunkNow(sx, sz);
      if (ch == null) return;
      var old = ch.getSection(e.level.getSectionIndexFromSectionY(sy)).getBiomes();
      var expected = new Short2ObjectOpenHashMap<Holder<Biome>>();
      digest.reset();
      feedLong(sec);
      short[] keys = rows.keySet().toShortArray();
      Arrays.sort(keys);
      for (short i : keys) {
        var cell = rows.get(i);
        if (cell.c.retired || cell.revision != cell.c.sealRev) continue;
        var handle = old.get(i & 15, i >> 8, (i >> 4) & 15);
        if (handle.equals(target(e, cell.target))) continue;
        expected.put(i, handle);
        digest.update((byte) (i >>> 8));
        digest.update((byte) i);
        digest.update(cell.signature);
        digest.update(sourceKey(handle));
      }
      if (expected.isEmpty()) return;
      staged =
          new Batch(
              sec, rows, expected, "biome/" + java.util.HexFormat.of().formatHex(digest.digest()));
    }
    var batch = staged;
    String r =
        e.mutate(
            batch.op,
            batch.op,
            () -> {
              long s = batch.sec;
              int sx = SectionPos.x(s), sy = SectionPos.y(s), sz = SectionPos.z(s);
              var chunk = e.level.getChunkSource().getChunkNow(sx, sz);
              if (chunk == null) return "UNLOADED";
              var sec = chunk.getSection(e.level.getSectionIndexFromSectionY(sy));
              var old = sec.getBiomes();
              var patch = new Short2ObjectOpenHashMap<Holder<Biome>>();
              for (var v : batch.expected.short2ObjectEntrySet()) {
                short i = v.getShortKey();
                var cell = batch.cells.get(i);
                if (cell.c.retired
                    || cell.revision != cell.c.sealRev
                    || !cell.c.rings[0].reached(Wave.position(s, i))
                    || !old.get(i & 15, i >> 8, (i >> 4) & 15).equals(v.getValue())) continue;
                patch.put(i, target(e, cell.target));
              }
              if (patch.isEmpty()) return "STALE";
              sec.fillBiome(
                  new BiomeResolver() {
                    public Holder<Biome> getBiome(int x, int y, int z) {
                      short ix = (short) ((x & 15) | ((z & 15) << 4) | ((y & 15) << 8));
                      return patch.getOrDefault(ix, old.get(x & 15, y & 15, z & 15));
                    }

                    @Override
                    public PalettedContainer<Holder<Biome>> fillSection(
                        PalettedContainerRO<Holder<Biome>> prior, int x, int y, int z) {
                      var copy = prior.copy();
                      for (var a : patch.short2ObjectEntrySet()) {
                        int i = a.getShortKey();
                        copy.set(i & 15, i >> 8, (i >> 4) & 15, a.getValue());
                      }
                      return copy;
                    }
                  },
                  sx << 4,
                  sy << 4,
                  sz << 4);
              chunk.markUnsaved();
              sending.putIfAbsent(chunk.getPos().pack(), clock);
              dirty.put(chunk.getPos().pack(), ++sequence);
              changed += patch.size();
              b.sections++;
              return "OK";
            });
    if (!r.equals("WAITING_IO")) staged = null;
  }

  void network(Ecosystem e, EngineModule.TickBudget b) {
    if (e.level.getGameTime() % 4 != 0 || !b.time() || dirty.isEmpty()) return;
    long available = Math.max(0, 131072 - debt);
    debt = Math.max(0, debt - 131072);
    while (!dirty.isEmpty() && b.columns < 8 && b.fits(networkEstimate)) {
      long started = System.nanoTime();
      long key = dirty.firstLongKey(), version = dirty.get(key);
      var c = e.level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
      if (c == null) {
        dirty.remove(key);
        sending.remove(key);
        continue;
      }
      var tracker = e.level.getChunkSource().chunkMap;
      int people = tracker.getPlayers(c.getPos(), false).size();
      if (people == 0) {
        dirty.remove(key);
        sending.remove(key);
        continue;
      }
      int n = com.conval.converttable.biosphere.engine.mixin.BiomePacketSize.snowline$size(c);
      if (n > 2_000_000) {
        throw new IllegalStateException("Biosphere column exceeds native packet size");
      }
      int len = 1;
      for (int k = n; k >= 128; k >>>= 7) len++;
      long cost = (1L + 8 + len + n) * people;
      if (b.networkBytes + cost > available && (b.columns > 0 || available < 131072)) break;
      tracker.resendBiomesForChunks(List.of(c));
      networkEstimate = forecast(networkEstimate, System.nanoTime() - started);
      b.columns++;
      b.networkBytes += cost;
      bytes += cost;
      sent += people;
      if (cost > available) debt = cost - available;
      if (dirty.get(key) == version) {
        dirty.remove(key);
        sending.remove(key);
      }
    }
  }
}
