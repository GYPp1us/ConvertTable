package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.arrays.StoneEntity;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import it.unimi.dsi.fastutil.longs.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The server thread owns the mutable world and its accounting. The worker sees only prepared
 * immutable inputs.
 */
final class Ecosystem implements Closure.Space {
  static final Comparator<UUID> UUID_ORDER =
      (a, b) -> {
        int r = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return r != 0
            ? r
            : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
      };
  final ServerLevel level;
  final Journal journal;
  UUID world;
  ClimateCatalog catalog;
  private boolean loaded, mutating, topologyDirty, areaDirty = true;
  boolean broken;
  private final TreeMap<UUID, CoreState> cores = new TreeMap<>(UUID_ORDER);
  private final Ownership claims = new Ownership();

  private boolean everColdClaims;

  private final class Ownership {
    boolean readySection(long sec) {
      if (!everColdClaims) return true;
      boolean ok = true;
      for (var c : cores.values())
        if (!c.retired && c.claims.anyCold()) {
          long old = c.claims.cacheGeneration;
          if (c.claims.pending(sec)) ok = false;
          if (old != c.claims.cacheGeneration) valid = false;
        }
      return ok;
    }

    boolean ready(long p) {
      return readySection(Wave.section(p));
    }

    boolean neighborhood(long p) {
      if (!everColdClaims) return true;
      int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
      boolean ok = true;
      for (int cx = (x - 1) >> 4; cx <= (x + 1) >> 4; cx++)
        for (int cy = (y - 1) >> 4; cy <= (y + 1) >> 4; cy++)
          for (int cz = (z - 1) >> 4; cz <= (z + 1) >> 4; cz++)
            if (!readySection(SectionPos.asLong(cx, cy, cz))) ok = false;
      return ok;
    }

    private CoreState[] active = new CoreState[0];
    private static final int SETS = CACHE;
    private final long[] keys = new long[SETS], ages = new long[SETS];
    private final long[][][] references = new long[SETS][][];
    private long age = 1;
    private boolean valid;

    private long[][] sectionWords(long key) {
      boolean different = active.length != cores.size();
      if (!valid || different) {
        valid = true;
        age++;
        if (different) {
          active = cores.values().toArray(CoreState[]::new);
          Arrays.fill(references, null);
        }
      }
      int slot = readIndex(key) & (SETS - 1);
      long[][] words = references[slot];
      if (words == null || ages[slot] != age || keys[slot] != key) {
        if (words == null) references[slot] = words = new long[active.length][];
        for (int k = 0; k < active.length; k++) words[k] = active[k].claims.words(key);
        ages[slot] = age;
        keys[slot] = key;
      }
      return words;
    }

    UUID get(long p) {
      var words = sectionWords(Wave.section(p));
      return owner(words, Wave.local(p));
    }

    private UUID owner(long[][] words, int i) {
      long mask = 1L << (i & 63);
      for (int k = 0; k < active.length; k++) {
        var row = words[k];
        if (!active[k].retired && row != null && (row[i >>> 6] & mask) != 0) return active[k].id;
      }
      return null;
    }

    private boolean anyForeign(long[][] words, CoreState current) {
      for (int k = 0; k < active.length; k++)
        if (active[k] != current && !active[k].retired && words[k] != null) return true;
      return false;
    }

    UUID putIfAbsent(long p, UUID owner) {
      var old = get(p);
      if (old == null) {
        var c = cores.get(owner);
        long key = Wave.section(p);
        boolean first = c.claims.words(key) == null;
        c.claims.add(p);
        if (first) valid = false;
      }
      return old;
    }

    boolean containsKey(long p) {
      return get(p) != null;
    }
  }

  private final Long2ObjectOpenHashMap<LevelChunk> chunkCache = new Long2ObjectOpenHashMap<>();
  private final Map<String, Journal.Action> done = new HashMap<>();
  private final Map<String, String> applied = new LinkedHashMap<>();
  private final Map<String, CompletableFuture<Journal.Action>> preparing = new HashMap<>();
  private final Set<String> recovered = new HashSet<>();
  private final Map<UUID, int[]> areas = new HashMap<>();
  private final Map<UUID, Integer> ashes = new HashMap<>();
  private final Map<UUID, ClimateCatalog.Member> targets = new HashMap<>();

  private record Offer(
      UUID actor, UUID core, BiosphereApi.Role role, long expires, String source) {}

  private final Long2ObjectOpenHashMap<Offer> offers = new Long2ObjectOpenHashMap<>();
  private final LongOpenHashSet touchedOffers = new LongOpenHashSet();

  private record Broken(CoreState core, CoreState.Bed bed, String expected, int cost, long time) {}

  private final Long2ObjectOpenHashMap<Broken> recentlyBroken = new Long2ObjectOpenHashMap<>();
  final BiomeWrites biomes = new BiomeWrites();
  final Habitat habitat;
  private int turn;
  private long memory;
  private boolean memoryStopped;
  private final Long2LongOpenHashMap certifiedBeds = new Long2LongOpenHashMap();
  private final Long2ObjectOpenHashMap<UUID> colOwner = new Long2ObjectOpenHashMap<>();

  Ecosystem(ServerLevel level) {
    this.level = level;
    var root =
        level.getServer().getWorldPath(LevelResource.ROOT).resolve("data/convert_table/biosphere");
    journal = new Journal(root, level.dimension().identifier().toString());
    habitat = new Habitat(this);
    reload();
  }

  void reload() {
    clearGeometry();
    try (var reader =
        level
            .getServer()
            .getResourceManager()
            .openAsReader(ConvertTable.id("biosphere/catalog.json"))) {
      var next = new ClimateCatalog(reader);
      for (var m : next.biomes().values()) {
        level
            .registryAccess()
            .lookupOrThrow(Registries.BIOME)
            .getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(m.biome())));
        BuiltInRegistries.ITEM.get(Identifier.parse(m.key())).orElseThrow();
      }
      for (var m : next.ores())
        level
            .registryAccess()
            .lookupOrThrow(Registries.FEATURE)
            .getOrThrow(ResourceKey.create(Registries.FEATURE, Identifier.parse(m.feature())));
      if (catalog != null) {
        topologyDirty = true;
        for (var c : cores.values()) {
          c.climateRev++;
          c.rev++;
        }
        targets.clear();
        biomes.reset();
        habitat.load();
      }
      catalog = next;
    } catch (Exception ex) {
      ConvertTable.LOGGER.error("Invalid biosphere datapack; previous generation retained", ex);
      if (catalog == null) broken = true;
    }
  }

  boolean ready() {
    if (broken || journal.fault != null) return false;
    if (loaded) return true;
    if (!journal.initial.isDone()) return false;
    try {
      var i = journal.initial.join();
      world = i.world();
      for (var e : i.cores().entrySet()) {
        var c = CoreState.decode(e.getValue(), i.parts().get(e.getKey()));
        c.claims.pager = journal.pager(c.id, 3, 0);
        everColdClaims |= c.claims.anyCold();
        cores.put(c.id, c);
      }
      done.putAll(i.operations());
      for (var op : done.values()) if (!op.state().equals("ACK")) recovered.add(op.id());
      loaded = true;
      return true;
    } catch (Exception ex) {
      broken = true;
      ConvertTable.LOGGER.error("Biosphere recovery halted; no world writes", ex);
      return false;
    }
  }

  void suspend(Throwable cause) {
    if (!broken) {
      broken = true;
      ConvertTable.LOGGER.error(
          "Biosphere suspended this dimension; no new writes until storage is reconciled", cause);
    }
  }

  String waitReason() {
    return broken || journal.fault != null ? "CORRUPT" : "WAITING_IO";
  }

  boolean active() {
    return ready() && !cores.isEmpty();
  }

  void close() {
    try {
      if (loaded && !broken && journal.fault == null) save(false);
    } finally {
      journal.close();
      habitat.close();
    }
  }

  void save(boolean fence) {
    if (!loaded || broken || cores.isEmpty() || journal.fault != null) return;
    var snapshots = new LinkedHashMap<UUID, byte[]>();
    var parts = new LinkedHashMap<UUID, StateParts>();
    try {
      // Immutable page versions are prepared in small writer batches. A single transactional
      // head update publishes the whole generation; orphaned future pages cannot become visible
      // to a previous frontier after a crash. Startup reads only headers/frontiers/cold indexes.
      class Batch {
        final ArrayList<Journal.DiskPage> rows = new ArrayList<>();
        int bytes;

        void flush() {
          if (rows.isEmpty()) return;
          if (journal.queuedBytes.get() + bytes > Journal.MAX_QUEUE) journal.barrier().join();
          journal.storePages(rows);
          rows.clear();
          bytes = 0;
        }

        void add(Journal.DiskPage p) {
          rows.add(p);
          bytes += p.bytes().length;
          if (bytes >= 131072) flush();
        }
      }
      var batch = new Batch();
      for (var c : cores.values()) {
        var fields = new StateParts();
        parts.put(c.id, fields);
        snapshots.put(
            c.id,
            c.encode(
                (band, sec, stamp, bytes) ->
                    batch.add(
                        new Journal.DiskPage(
                            c.id, band, band == 3 ? 0 : c.sealRev, sec, stamp, bytes)),
                fields));
      }
      batch.flush();
      long headers = 0;
      for (var v : snapshots.values()) headers += v.length;
      for (var fields : parts.values()) headers += fields.size();
      ArrayList<Journal.Column> columns = null;
      if (!areaDirty) {
        columns = new ArrayList<>();
        for (var row : colOwner.long2ObjectEntrySet()) {
          var c = cores.get(row.getValue());
          if (c == null || c.retired) continue;
          long pos = certifiedBeds.get(row.getLongKey());
          var bed = c.beds.get(pos);
          if (bed != null)
            columns.add(
                new Journal.Column(
                    row.getLongKey(),
                    c.id,
                    BlockPos.getY(pos),
                    c.book.minutes,
                    bed.slate,
                    c.sealRev));
        }
      }
      headers += columns == null ? 0 : columns.size() * 88L;
      if (headers + journal.queuedBytes.get() > Journal.MAX_QUEUE) journal.barrier().join();
      var receipt =
          journal.checkpoint(
              snapshots,
              Map.copyOf(applied),
              fence,
              parts,
              columns == null ? null : List.copyOf(columns));
      if (fence) receipt.join();
      if (fence) {
        for (String id : applied.keySet()) {
          done.remove(id);
          recovered.remove(id);
        }
        applied.clear();
      }
    } catch (Exception ex) {
      broken = true;
      ConvertTable.LOGGER.error("Biosphere save failed; writes suspended", ex);
    }
  }

  void begin(EngineModule.TickBudget b) {
    biomes.clock = level.getGameTime();
    chunkCache.clear();
    gridTick++;
    if (!ready() || cores.isEmpty()) return;
    if (!recentlyBroken.isEmpty())
      recentlyBroken.long2ObjectEntrySet().removeIf(x -> x.getValue().time < level.getGameTime());
    if (!offers.isEmpty() && level.getGameTime() % 100 == 0)
      offers
          .values()
          .removeIf(x -> !cores.containsKey(x.core) || x.expires < cores.get(x.core).loadedTick);
    if (topologyDirty) {
      causalEvent();
      for (var c : cores.values())
        if (!c.retired) {
          c.restart();
          c.sealRev++;
          c.reason = "RECHECKING";
        }
      biomes.reset();
      markAreaDirty();
      topologyDirty = false;
    }
    if (b.paused) return;
    for (var c : cores.values())
      for (int i = 0; i < 3; i++)
        if (c.rings[i].pager == null) c.rings[i].pager = journal.pager(c.id, i, c.sealRev);
    if (memory > 60L * 1024 * 1024
        && journal.queuedBytes.get() < Journal.MAX_QUEUE - 65536
        && b.time()) {
      Wave biggest = null;
      for (var c : cores.values())
        for (var wave : c.rings)
          if (biggest == null || wave.bytes() > biggest.bytes()) biggest = wave;
      CoreState claimHeavy = null;
      for (var c : cores.values())
        if (claimHeavy == null || c.claims.bytes() > claimHeavy.claims.bytes()) claimHeavy = c;
      if (claimHeavy != null && (biggest == null || claimHeavy.claims.bytes() > biggest.bytes())) {
        long old = claimHeavy.claims.bytes();
        if (claimHeavy.claims.spill()) {
          everColdClaims = true;
          claims.valid = false;
          memory -= old - claimHeavy.claims.bytes();
        }
      } else if (biggest != null) {
        long old = biggest.bytes();
        if (biggest.spill()) memory -= old - biggest.bytes();
      }
      memoryStopped = memory >= 64L * 1024 * 1024 - 65536;
    }
    for (var c : cores.values())
      if (!c.retired && rootLoaded(c)) {
        if (c.claims.pager == null) c.claims.pager = journal.pager(c.id, 3, 0);
        sample(c);
        c.loadedTick++;
        int tempo = c.tempo();
        boolean owes = false;
        for (int n = 0; n < 3; n++)
          if (c.rings[n].head() <= c.limit(n)) {
            owes = true;
            break;
          }
        boolean served = c.frontierCommits != c.lastClockSample;
        c.lastClockSample = c.frontierCommits;
        // A serviced micro-slice is not permission to age thousands of unvisited shells. The next
        // grant stays within one actual pending distance band; otherwise an adjacent, slower front
        // could reserve remote cells by old wall time while still far short of reaching them.
        int head = c.rings[0].witnessedGrantHorizon();
        boolean withinOneBand = head == Integer.MAX_VALUE || c.limit(0) <= head + 10L;
        if (tempo > 0 && (!owes || served && withinOneBand) && !memoryStopped) c.earn(tempo);
        var a = areas.get(c.id);
        if (a != null && !areaDirty && c.closure.state() == Closure.Seal.CLOSED) {
          long prev = c.book.minutes;
          c.book.advance(a, ashes.getOrDefault(c.id, 0), c.lux(), c.ward());
          if (c.book.minutes != prev) {
            var o = habitat.ore(c);
            c.book.settleCredits(o != null, o == null ? 0 : o.cost());
            c.seq++;
          }
        }
      }
  }

  private BiosphereApi.Slot capture(ItemStack stack) {
    if (stack.isEmpty()) return BiosphereApi.Slot.empty();
    var ops =
        level
            .registryAccess()
            .createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
    return new BiosphereApi.Slot(
        BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
        stack.getCount(),
        ItemStack.CODEC.encodeStart(ops, stack).getOrThrow().toString());
  }

  private static boolean same(ItemStack a, ItemStack b) {
    return a != null && a.getCount() == b.getCount() && ItemStack.isSameItemSameComponents(a, b);
  }

  private void sample(CoreState c) {
    var entity = level.getBlockEntity(BlockPos.of(c.root));
    if (!(entity instanceof CoreEntity box)) return;
    c.lastObserved = level.getGameTime();
    var key = box.getItem(0);
    var out = box.getItem(1);
    if (!same(c.lastKey, key)) {
      c.lastKey = key.copy();
      c.keySlot = capture(key);
      String held = c.keySlot.item();
      if (!held.equals(c.key)
          && (held.isEmpty()
              || catalog.pools().get(c.pool).members().stream()
                  .anyMatch(m -> m.key().equals(held)))) {
        causalEvent();
        c.key = held;
        c.rev++;
        c.climateRev++;
        c.sealRev++;
        c.restart();
        targets.remove(c.id);
        markAreaDirty();
      }
      c.seq++;
    }
    if (!same(c.lastOutput, out)) {
      c.lastOutput = out.copy();
      c.outputSlot = capture(out);
      c.seq++;
    }
  }

  boolean rootLoaded(CoreState c) {
    long p = c.root;
    var chunk = chunk(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4);
    if (chunk == null) return false;
    return chunk.getBlockState(BlockPos.of(p)).is(FrostRegistry.CORE);
  }

  LevelChunk chunk(int x, int z) {
    long k = ChunkPos.pack(x, z);
    if (!chunkCache.containsKey(k)) chunkCache.put(k, level.getChunkSource().getChunkNow(x, z));
    return chunkCache.get(k);
  }

  boolean isLoaded(long p) {
    return !level.isOutsideBuildHeight(BlockPos.getY(p))
        && chunk(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4) != null;
  }

  BlockState state(long p) {
    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
    if (level.isOutsideBuildHeight(y)) return Blocks.VOID_AIR.defaultBlockState();
    return chunk(x >> 4, z >> 4)
        .getSection(level.getSectionIndex(y))
        .getBlockState(x & 15, y & 15, z & 15);
  }

  // Small, direct-mapped section cache. Native palette predicates can prove a whole loaded
  // section contains no seals; individual physical edits, unload or tag reload revoke that proof
  // immediately.
  // A direct 8x8x8 torus: adjacent positive or negative physical sections cannot alias.
  private static final int CACHE = 512;
  private static final java.util.function.Predicate<BlockState> SEAL_PREDICATE =
      q -> q.is(FrostRegistry.SEALS);

  private static final class SectionRead {
    long key;
    boolean valid, inside, noSeals;
    LevelChunk chunk;
    LevelChunkSection sec;
    long borderTick = Long.MIN_VALUE;
  }

  private final SectionRead[] reads = new SectionRead[CACHE];
  private long gridTick;

  private static int readIndex(long key) {
    return ((SectionPos.x(key) & 7) << 6)
        | ((SectionPos.z(key) & 7) << 3)
        | (SectionPos.y(key) & 7);
  }

  private void clearGeometry() {
    for (var r : reads) if (r != null) r.valid = false;
  }

  private void changedGeometry(BlockPos pos) {
    long key = Wave.section(pos.asLong());
    var a = reads[readIndex(key)];
    if (a != null && a.key == key) a.valid = false;
  }

  private SectionRead geometry(long p) {
    long key = Wave.section(p);
    int i = readIndex(key);
    var a = reads[i];
    if (a == null) reads[i] = a = new SectionRead();
    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
    if (!a.valid || a.key != key) {
      a.key = key;
      a.valid = true;
      a.borderTick = Long.MIN_VALUE;
      a.chunk = chunk(x >> 4, z >> 4);
      a.sec = a.chunk == null ? null : a.chunk.getSection(level.getSectionIndex(y));
      a.noSeals = a.sec != null && !a.sec.maybeHas(SEAL_PREDICATE);
    }
    if (a.borderTick != gridTick) {
      a.borderTick = gridTick;
      int x0 = x & ~15, z0 = z & ~15;
      var border = level.getWorldBorder();
      a.inside =
          border.isWithinBounds((double) x0 - 1, z0 - 1)
              && border.isWithinBounds((double) x0 + 16, z0 + 16);
    }
    return a;
  }

  @Override
  public Wave.Cell at(long p) {
    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
    if (y < level.getMinY() || y > level.getMaxY()) return Wave.Cell.UNKNOWN;
    var a = geometry(p);
    if (a.sec == null || !a.inside && !level.getWorldBorder().isWithinBounds(x + .5, z + .5))
      return Wave.Cell.UNKNOWN;
    return a.noSeals || !a.sec.getBlockState(x & 15, y & 15, z & 15).is(FrostRegistry.SEALS)
        ? Wave.Cell.PASS
        : Wave.Cell.WALL;
  }

  @Override
  public boolean exterior(long p) {
    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
    var a = geometry(p);
    return a.chunk != null
        && (y >= level.getMaxY()
            || y <= level.getMinY()
            || y > a.chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15)
            || !a.inside
                && (!level.getWorldBorder().isWithinBounds(x - 1.0, z)
                    || !level.getWorldBorder().isWithinBounds(x + 1.0, z)
                    || !level.getWorldBorder().isWithinBounds(x, z - 1.0)
                    || !level.getWorldBorder().isWithinBounds(x, z + 1.0)));
  }

  ClimateCatalog.Member target(CoreState c) {
    var current = targets.get(c.id);
    if (current != null) return current;
    current = catalog.choose(world, c.id, c.pool, c.key, c.cursors.getOrDefault(c.pool, 0L));
    targets.put(c.id, current);
    return current;
  }

  /**
   * Lookup-or-prepare is asynchronous even when a receipt is many saves old. Never turn an old ACK
   * into an effect.
   */
  private String observeOperation(String id, String fingerprint) {
    var previous = done.get(id);
    if (previous == null) {
      if (journal.queuedBytes.get() >= Journal.MAX_QUEUE) return "WAITING_IO";
      var f = preparing.computeIfAbsent(id, k -> journal.prepare(id, fingerprint));
      if (!f.isDone()) return "WAITING_IO";
      try {
        previous = f.join();
        done.put(id, previous);
        preparing.remove(id);
      } catch (CompletionException bad) {
        return "CORRUPT";
      }
    }
    return fingerprint.equals(previous.fingerprint()) ? null : "CONFLICT";
  }

  String mutate(String id, String fingerprint, Supplier<String> effect) {
    if (!ready()) return waitReason();
    String pending = observeOperation(id, fingerprint);
    if (pending != null) return pending;
    var previous = done.get(id);
    if (recovered.contains(id)
        && !previous.state().equals("ACK")
        && (previous.result().isEmpty() || previous.result().equals("OK"))) return "CONFLICT";
    if (!previous.result().isEmpty()) return previous.result();
    String result = effect.get();
    if (!Set.of("WAITING_IO", "OVER_CAP", "UNLOADED", "OUTPUT_FULL", "UNSEALED").contains(result)) {
      done.put(id, new Journal.Action(id, fingerprint, "APPLIED", result));
      applied.put(id, result);
    }
    return result;
  }

  static UUID deterministic(String material) {
    return UUID.nameUUIDFromBytes(material.getBytes(StandardCharsets.UTF_8));
  }

  static String ident(BlockState state) {
    return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
  }

  String biome(long p) {
    return level.getBiome(BlockPos.of(p)).unwrapKey().orElseThrow().identifier().toString();
  }

  boolean perms(UUID owner, BlockPos pos) {
    for (var g : EngineModule.GUARDS) if (!g.allows(level, owner, pos)) return false;
    return true;
  }

  boolean actor(ServerPlayer p, BlockPos pos) {
    return p.level() == level
        && !p.isSpectator()
        && p.mayBuild()
        && p.mayInteract(level, pos)
        && p.isWithinBlockInteractionRange(pos, 1)
        && perms(p.getUUID(), pos);
  }

  boolean wand(ServerPlayer p) {
    return p.getMainHandItem().is(FrostRegistry.WAND) || p.getOffhandItem().is(FrostRegistry.WAND);
  }

  private static String action(ServerPlayer p, UUID op) {
    return p.getUUID() + "/" + op;
  }

  String seed(ServerPlayer p, UUID op, UUID escort, BlockPos pos) {
    if (level.dimension() != Level.OVERWORLD) return "UNSUITABLE_SITE";
    if (op == null || escort == null || pos == null) return "BAD_INPUT";
    String id = action(p, op), fp = "seed/" + escort + "/" + pos.asLong();
    if (!ready()) return waitReason();
    String lookup = observeOperation(id, fp);
    if (lookup != null) return lookup;
    if (recovered.contains(id)) {
      var prior = done.get(id);
      if (!fp.equals(prior.fingerprint())) return "CONFLICT";
      if (!isLoaded(pos.asLong())) return "UNLOADED";
      UUID key = deterministic(world + "/seed/" + escort);
      var live = cores.get(key);
      if (live != null && live.retired)
        return prior.result().isEmpty() ? "CONFLICT" : prior.result();
      if (level.getBlockEntity(pos) instanceof CoreEntity be
          && id.equals(be.seedReceipt())
          && key.equals(be.coreId())
          && p.getUUID().equals(be.owner())) {
        if (live == null) {
          cores.put(key, new CoreState(key, p.getUUID(), pos.asLong(), level.getGameTime()));
          causalEvent();
          markAreaDirty();
        }
        done.put(id, new Journal.Action(id, fp, "APPLIED", "OK"));
        applied.put(id, "OK");
        recovered.remove(id);
        return "OK";
      }
      return "CONFLICT";
    }
    if (ready()
        && done.containsKey(id)
        && done.get(id).state().equals("ACK")
        && done.get(id).result().equals("OK")) {
      var c = cores.get(deterministic(world + "/seed/" + escort));
      if (c != null
          && !c.retired
          && isLoaded(pos.asLong())
          && !(level.getBlockEntity(pos) instanceof CoreEntity be && id.equals(be.seedReceipt())))
        return "CONFLICT";
    }
    return mutate(
        id,
        fp,
        () -> {
          if (!actor(p, pos) || !wand(p)) return "DENIED";
          if (!isLoaded(pos.asLong())) return "UNLOADED";
          if (!state(pos.asLong()).isAir() || !level.getEntities(null, new AABB(pos)).isEmpty())
            return "UNSUITABLE_SITE";
          UUID key = deterministic(world + "/seed/" + escort);
          if (!claims.ready(pos.asLong())) return "WAITING_IO";
          if (cores.containsKey(key) || claims.containsKey(pos.asLong())) return "CONFLICT";
          if (!write(pos, FrostRegistry.CORE.defaultBlockState())) return "CONFLICT";
          if (!(level.getBlockEntity(pos) instanceof CoreEntity be))
            throw new IllegalStateException("Core block has no escrow entity");
          be.bind(key, p.getUUID(), id);
          var c = new CoreState(key, p.getUUID(), pos.asLong(), level.getGameTime());
          cores.put(key, c);
          causalEvent();
          markAreaDirty();
          return "OK";
        });
  }

  String dismantle(ServerPlayer p, UUID op, BlockPos pos) {
    if (op == null || pos == null) return "BAD_INPUT";
    String id = action(p, op);
    return mutate(
        id,
        "dismantle/" + pos.asLong(),
        () -> {
          if (!actor(p, pos) || !wand(p) || !p.isShiftKeyDown()) return "DENIED";
          if (!isLoaded(pos.asLong())) return "UNLOADED";
          if (!(level.getBlockEntity(pos) instanceof CoreEntity be) || be.coreId() == null)
            return "STALE";
          var c = cores.get(be.coreId());
          if (c == null || c.retired || !c.owner.equals(p.getUUID())) return "DENIED";
          var key = be.getItem(0).copy();
          var out = be.getItem(1).copy();
          be.clearContent();
          if (!write(pos, Blocks.AIR.defaultBlockState()))
            throw new IllegalStateException("Cannot remove confirmed core");
          // Never mint the core itself; release custody of only the two actual stored stacks.
          if (!key.isEmpty()) Block.popResource(level, pos, key);
          if (!out.isEmpty()) Block.popResource(level, pos, out);
          causalEvent();
          c.retired = true;
          c.rev++;
          c.seq++;
          c.claims.clear();
          claims.valid = false;
          c.restart();
          markAreaDirty();
          return "OK";
        });
  }

  boolean write(BlockPos pos, BlockState wanted) {
    if (mutating) throw new IllegalStateException("Nested biosphere world edit");
    mutating = true;
    try {
      return level.setBlock(
          pos,
          wanted,
          Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
    } finally {
      mutating = false;
    }
  }

  // No unearned route may be backdated across a real player/geometry event.
  private void causalEvent() {
    long now = level.getGameTime();
    for (var c : cores.values()) if (!c.retired) c.externalEvent(now);
  }

  String configure(ServerPlayer p, UUID op, UUID id, long rev, String terrain, String pool) {
    if (op == null || id == null || pool == null) return "BAD_INPUT";
    var c = cores.get(id);
    if (c == null) return "STALE";
    return mutate(
        action(p, op),
        "configure/" + id + "/" + rev + "/" + terrain + "/" + pool,
        () -> {
          String reason = control(p, c, rev);
          if (reason != null) return reason;
          var group = catalog.pools().get(pool);
          if (group == null || !group.terrain().equals(terrain)) return "BAD_INPUT";
          var entity = (CoreEntity) level.getBlockEntity(BlockPos.of(c.root));
          var item = entity.getItem(0);
          String key =
              item.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
          if (!key.isEmpty() && group.members().stream().noneMatch(m -> m.key().equals(key)))
            return "BAD_INPUT";
          if (!c.pool.equals(pool) || !c.key.equals(key)) {
            causalEvent();
            c.pool = pool;
            c.key = key;
            c.rev++;
            c.climateRev++;
            c.sealRev++;
            c.restart();
            targets.remove(c.id);
            markAreaDirty();
          }
          return "OK";
        });
  }

  private String control(ServerPlayer p, CoreState c, long rev) {
    if (c.retired || !c.owner.equals(p.getUUID())) return "DENIED";
    if (c.rev != rev) return "STALE";
    if (!rootLoaded(c)) return "UNLOADED";
    return actor(p, BlockPos.of(c.root)) ? null : "DENIED";
  }

  String enroll(ServerPlayer p, UUID op, UUID id, long rev, List<BiosphereApi.Consent> cells) {
    if (op == null || id == null || cells == null || cells.isEmpty() || cells.size() > 64)
      return "BAD_INPUT";
    var c = cores.get(id);
    if (c == null) return "STALE";
    var list = List.copyOf(cells);
    return mutate(
        action(p, op),
        "enroll/" + id + "/" + rev + "/" + list,
        () -> {
          String reason = control(p, c, rev);
          if (reason != null) return reason;
          var unique = new LongOpenHashSet();
          for (var cell : list) {
            long k = cell.pos().asLong();
            if (!unique.add(k) || offers.containsKey(k) || c.beds.containsKey(k)) return "CONFLICT";
            if (!isLoaded(k)) return "UNLOADED";
            if (!actor(p, cell.pos()) || !wand(p)) return "DENIED";
            if (!state(k).isAir()
                || !level.getEntities(null, new AABB(cell.pos())).isEmpty()
                || specialNear(c, k, cell.role() == BiosphereApi.Role.WATER_BED))
              return "UNSUITABLE_SITE";
          }
          for (var cell : list) {
            long k = cell.pos().asLong();
            String original = biome(k);
            if (cell.role() == BiosphereApi.Role.CLEARANCE) {
              c.beds.put(
                  k,
                  new CoreState.Bed(
                      "clearance", original, "minecraft:air", CoreState.Origin.ENROLLED, true));
              c.protectedEdits.remove(k);
            } else {
              offers.put(k, new Offer(p.getUUID(), id, cell.role(), c.loadedTick + 1200, original));
              touchedOffers.remove(k);
            }
          }
          c.rev++;
          c.seq++;
          markAreaDirty();
          return "OK";
        });
  }

  void placed(ServerPlayer player, BlockPos pos, BlockState actual) {
    long k = pos.asLong();
    explicitGrowthEdit(k);
    var o = offers.remove(k);
    if (o == null
        || !touchedOffers.remove(k)
        || !o.actor.equals(player.getUUID())
        || !actor(player, pos)) return;
    var c = cores.get(o.core);
    if (c == null || c.retired || c.loadedTick > o.expires || !isLoaded(k) || state(k) != actual)
      return;
    if (!(actual.is(Blocks.STONE)
        || actual.is(Blocks.DIRT)
        || actual.is(Blocks.COBBLESTONE)
        || actual.is(Blocks.DIORITE)
        || actual.is(Blocks.DEEPSLATE))) return;
    c.protectedEdits.remove(k);
    var bed =
        new CoreState.Bed(
            o.role.name().toLowerCase(Locale.ROOT),
            o.source,
            ident(actual),
            CoreState.Origin.ENROLLED,
            false);
    bed.slate = target(c).slate();
    c.beds.put(k, bed);
    c.seq++;
    markAreaDirty();
  }

  boolean specialNear(CoreState c, long p) {
    return specialNear(c, p, c.beds.get(p) != null && c.beds.get(p).role.equals("water_bed"));
  }

  boolean specialNear(CoreState c, long p, boolean ownWaterEdge) {
    for (int x = -1; x <= 1; x++)
      for (int y = -1; y <= 1; y++)
        for (int z = -1; z <= 1; z++) {
          long n = Wave.offset(p, x, y, z);
          if (!isLoaded(n)) return true;
          var s = state(n);
          var b = s.getBlock();
          if (s.hasBlockEntity()
              || s.is(FrostRegistry.SEALS)
              || s.isSignalSource()
              || s.hasAnalogOutputSignal()
              || b instanceof CraftingTableBlock
              || b instanceof net.minecraft.world.level.block.piston.PistonBaseBlock
              || b instanceof FallingBlock
              || s.is(Blocks.REDSTONE_WIRE)
              || b instanceof LiquidBlock && !ownWaterEdge
              || s.is(Blocks.MOVING_PISTON)
              || s.is(Blocks.PISTON_HEAD)
              || !s.getFluidState().isEmpty() && !ownWaterEdge) return true;
          if (c.protectedEdits.contains(n) || !perms(c.owner, BlockPos.of(n))) return true;
        }
    return false;
  }

  boolean eligible(CoreState c, long p, boolean paid) {
    var b = c.beds.get(p);
    return b != null
        && !c.retired
        && isLoaded(p)
        && !topologyDirty
        && claims.ready(p)
        && c.id.equals(claims.get(p))
        && c.rings[1].reached(p)
        && (!paid || c.rings[2].reached(p) && c.closure.includes(p))
        && b.origin != CoreState.Origin.PLAYER
        && b.origin != CoreState.Origin.UNKNOWN
        && b.state.equals(ident(state(p)))
        && !specialNear(c, p)
        && level.getEntities(null, new AABB(BlockPos.of(p))).isEmpty();
  }

  String eligibility(UUID id, BlockPos p, long rev) {
    var c = cores.get(id);
    if (c == null || rev != c.rev) return "STALE";
    if (!isLoaded(p.asLong())) return "UNLOADED";
    if (c.closure.state() != Closure.Seal.CLOSED) return "UNSEALED";
    if (!claims.ready(p.asLong())) return "WAITING_IO";
    return eligible(c, p.asLong(), true) ? "OK" : "UNSUITABLE_SITE";
  }

  String stone(ServerPlayer p, UUID op, UUID id, long rev, BlockPos pos, BiosphereApi.Stone mode) {
    var c = cores.get(id);
    if (c == null || op == null || pos == null || mode == null) return "BAD_INPUT";
    return mutate(
        action(p, op),
        "stone/" + id + "/" + rev + "/" + pos.asLong() + "/" + mode,
        () -> {
          if (c.retired || !p.getUUID().equals(c.owner) || !actor(p, pos)) return "DENIED";
          if (rev != c.rev) return "STALE";
          long k = pos.asLong();
          if (!isLoaded(k)) return "UNLOADED";
          if (!claims.ready(k)) return "WAITING_IO";
          if (!c.id.equals(claims.get(k)) || !c.rings[0].reached(k)) return "UNSUITABLE_SITE";
          return applyStone(c, k, mode);
        });
  }

  // Native array placement receipts share the existing world journal and its save fence.
  // Only an actual in-range owner can record a placement. The random instance is not an
  // authority by itself: the journal binds it to this dimension, position, owner and block.
  private final Map<String, Object> arrayWriting = new HashMap<>();

  private String arrayKey(StoneEntity a) {
    return "array-placement/" + a.placementInstance();
  }

  private String arrayFingerprint(StoneEntity a) {
    return level.dimension().identifier()
        + "/"
        + a.getBlockPos().asLong()
        + "/"
        + a.installer()
        + "/"
        + ident(a.getBlockState());
  }

  private boolean sameArray(StoneEntity a) {
    return a != null
        && a.getLevel() == level
        && !a.isRemoved()
        && a.installer() != null
        && level.hasChunkAt(a.getBlockPos())
        && level.getBlockEntity(a.getBlockPos()) == a;
  }

  private void arrayReceipt(StoneEntity a, String value) {
    String key = arrayKey(a), fp = arrayFingerprint(a);
    if (value.equals("OK") && arrayWriting.containsKey(key)) return;
    Object fence = new Object();
    arrayWriting.put(key, fence);
    journal
        .prepare(key, fp)
        .whenCompleteAsync(
            (previous, error) -> {
              if (!arrayWriting.remove(key, fence)) return;
              if (error != null) {
                broken = true;
                ConvertTable.LOGGER.error("Array placement journal failed", error);
                return;
              }
              if (!fp.equals(previous.fingerprint()) || previous.result().equals("REVOKED")) return;
              done.put(key, new Journal.Action(key, fp, "APPLIED", value));
              applied.put(key, value);
            },
            level.getServer());
  }

  private boolean arrayAllowed(StoneEntity a) {
    var pos = a.getBlockPos();
    var owner = a.installer();
    var srv = level.getServer();
    if (!level.getWorldBorder().isWithinBounds(pos) || !perms(owner, pos)) return false;
    var online = srv.getPlayerList().getPlayer(owner);
    if (online != null)
      return !online.isSpectator() && online.mayBuild() && online.mayInteract(level, pos);
    // No stand-in player. Recheck the same native dedicated spawn/whitelist rules for the
    // actual account whose placement was witnessed, even when that account is absent.
    if (srv instanceof net.minecraft.server.dedicated.DedicatedServer dedicated) {
      var id = new net.minecraft.server.players.NameAndId(owner, a.placementOwnerName());
      var pl = dedicated.getPlayerList();
      if (pl.getBans().isBanned(id) || !pl.isWhiteListed(id)) return false;
      var spawn = level.getRespawnData();
      int radius = dedicated.spawnProtectionRadius();
      if (level.dimension() == spawn.dimension()
          && radius > 0
          && !pl.getOps().isEmpty()
          && !pl.isOp(id)
          && Math.max(
                  Math.abs((long) pos.getX() - spawn.pos().getX()),
                  Math.abs((long) pos.getZ() - spawn.pos().getZ()))
              <= radius) return false;
    }
    return true;
  }

  String registerArray(StoneEntity a, ServerPlayer witness, UUID op, long rev, boolean removed) {
    if (removed) {
      if (a.getLevel() == level && a.installer() != null) arrayReceipt(a, "REVOKED");
      return "OK";
    }
    if (!sameArray(a)) return "DENIED";
    if (witness != null) {
      if (!witness.getUUID().equals(a.installer()) || !actor(witness, a.getBlockPos()))
        return "DENIED";
      arrayReceipt(a, "OK");
      return "WAITING_IO";
    }
    if (!ready()) return waitReason();
    UUID id = a.binding();
    if (op == null || id == null) return "DENIED";
    var c = cores.get(id);
    if (c == null || c.retired || !c.owner.equals(a.installer()) || !arrayAllowed(a))
      return "DENIED";
    String key = arrayKey(a), fp = arrayFingerprint(a);
    if (arrayWriting.containsKey(key)) return "WAITING_IO";
    String lookup = observeOperation(key, fp);
    if (lookup != null) return lookup;
    if (!done.get(key).result().equals("OK")) return "NO_PLACEMENT";
    long k = a.getBlockPos().asLong();
    var mode = a.placementIntent();
    return mutate(
        c.owner + "/" + op,
        "array-register/" + a.placementInstance() + "/" + id + "/" + rev + "/" + k + "/" + mode,
        () -> {
          if (rev != c.rev) return "STALE";
          if (!claims.ready(k)) return "WAITING_IO";
          var owner = claims.get(k);
          // The very socket holding the core's three restarted frontiers at zero may release
          // its own prior freeze. This admits no new device, claim, or frontier step.
          boolean releasing =
              mode == BiosphereApi.Stone.SLOW
                  && "FROZEN".equals(c.stones.get(k))
                  && (owner == null || c.id.equals(owner));
          if (!releasing && (topologyDirty || !c.id.equals(owner) || !c.rings[0].reached(k)))
            return "UNSUITABLE_SITE";
          if (mode.name().equals(c.stones.get(k))) return "OK";
          return applyStone(c, k, mode);
        });
  }

  private String applyStone(CoreState c, long k, BiosphereApi.Stone mode) {
    var required =
        switch (mode) {
          case LUX -> FrostRegistry.HASTE;
          case SLOW, FROZEN -> FrostRegistry.BRAKE;
          case WARD -> FrostRegistry.WARD;
          case HARVESTER -> FrostRegistry.HARVESTER;
          case OFF -> null;
        };
    if (required != null && !state(k).is(required)) return "UNSUITABLE_SITE";
    causalEvent();
    if (mode == BiosphereApi.Stone.OFF) c.stones.remove(k);
    else c.stones.put(k, mode.name());
    c.rev++;
    c.seq++;
    return "OK";
  }

  private NaturalGrowth growth;

  void naturalGrowth(BlockPos pos, BlockState observed, Runnable vanilla) {
    if (!loaded || cores.isEmpty() || growth != null) {
      vanilla.run();
      return;
    }
    long start = System.nanoTime();
    NaturalGrowth scope = growthAt(pos, observed);
    if (!EngineModule.measuring) EngineModule.externalNanos += System.nanoTime() - start;
    if (scope == null) {
      vanilla.run();
      return;
    }
    growth = scope;
    boolean completed = false;
    try {
      vanilla.run();
      completed = true;
    } finally {
      growth = null;
      long finish = System.nanoTime();
      try {
        finishNaturalGrowth(scope, completed);
      } finally {
        if (!EngineModule.measuring) EngineModule.externalNanos += System.nanoTime() - finish;
      }
    }
  }

  private NaturalGrowth growthAt(BlockPos pos, BlockState observed) {
    long root = pos.asLong();
    NaturalGrowth.Root primary = null;
    String original = null;
    for (var c : cores.values()) if (!c.retired) {
      var bed = c.beds.get(root);
      if (bed == null || bed.origin != CoreState.Origin.ECO || bed.cost <= 0
          || c.protectedEdits.contains(root)) continue;
      if (original == null) original = ident(observed);
      if (!bed.state.equals(original)) continue;
      if (primary != null) return null;
      primary = new NaturalGrowth.Root(c, bed, observed);
    }
    if (primary == null || !isLoaded(root) || level.getBlockState(pos) != observed) return null;
    String species = NaturalGrowth.species(observed);
    if (species == null) return null;
    var scope = new NaturalGrowth(pos, species, primary);
    var c = primary.owner();
    // Vanilla can consume a genuine 2x2 sapling cluster. Only preserve actual paid stems of
    // the same already-owned species, never grant new rights to a player's adjacent sapling.
    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
      if (dx == 0 && dz == 0) continue;
      var adjacent = pos.offset(dx, 0, dz);
      long k = adjacent.asLong();
      var bed = c.beds.get(k);
      if (bed == null || bed.cost <= 0 || bed.origin != CoreState.Origin.ECO
          || c.protectedEdits.contains(k) || !bed.state.equals(original) || !isLoaded(k)) continue;
      var actual = level.getBlockState(adjacent);
      if (actual.is(observed.getBlock())) scope.paid.put(k, new NaturalGrowth.Root(c, bed, actual));
    }
    return scope;
  }

  private boolean stillOwned(NaturalGrowth.Root r, long k) {
    return !r.owner().retired && r.owner().beds.get(k) == r.bed()
        && r.bed().origin == CoreState.Origin.ECO && r.bed().cost > 0
        && r.bed().state.equals(ident(r.start())) && !r.owner().protectedEdits.contains(k);
  }

  private void finishNaturalGrowth(NaturalGrowth scope, boolean completed) {
    long main = scope.center.asLong();
    var origin = scope.paid.get(main);
    var stem = scope.changes.get(main);
    var physical = isLoaded(main) ? level.getBlockState(scope.center) : null;
    boolean adult = completed && stem != null && physical != null
        && !scope.explicitEdits.contains(main) && stillOwned(origin, main)
        && scope.stem(physical) && scope.paidTransition(origin, stem, physical, true);
    for (var row : scope.changes.entrySet()) {
      long k = row.getKey();
      var edits = row.getValue();
      var retained = scope.paid.get(k);
      var at = edits.getFirst().pos();
      if (completed && !scope.explicitEdits.contains(k) && isLoaded(k)) {
        var result = level.getBlockState(at);
        if ((k == main || adult) && retained != null && stillOwned(retained, k)
            && scope.paidTransition(retained, edits, result, k == main)) {
          externalEdit(at, retained.start(), result, retained, false);
          continue;
        }
        if (adult && retained == null && scope.newTissue(edits, result)) {
          externalEdit(at, edits.getFirst().old(), result, null, true);
          continue;
        }
      }
      for (var edit : edits) externalEdit(edit.pos(), edit.old(), edit.now(), null, false);
    }
  }

  private void explicitGrowthEdit(long k) {
    if (growth == null) return;
    growth.explicitEdits.add(k);
    var edits = growth.changes.remove(k);
    if (edits != null) for (var edit : edits) externalEdit(edit.pos(), edit.old(), edit.now(), null, false);
  }

  void changed(BlockPos pos, BlockState old, BlockState now) {
    if (old != now) changedGeometry(pos);
    if (mutating || old == now) return;
    long k = pos.asLong();
    ground.edited(k);
    if (!loaded || cores.isEmpty()) return;
    if (growth != null && growth.capture(pos, old, now)) return;
    externalEdit(pos, old, now, null, false);
  }

  private void externalEdit(BlockPos pos, BlockState old, BlockState now,
      NaturalGrowth.Root retained, boolean newTreeTissue) {
    long k = pos.asLong();
    if (offers.containsKey(k)) {
      if (retained != null || newTreeTissue || !old.isAir() || !touchedOffers.add(k)) {
        offers.remove(k);
        touchedOffers.remove(k);
      }
    }
    boolean oldSeal = old.is(FrostRegistry.SEALS), newSeal = now.is(FrostRegistry.SEALS);
    for (var c : cores.values())
      if (!c.retired) {
        if (oldSeal != newSeal) {
          if (oldSeal && c.closure.state() == Closure.Seal.CLOSED) c.candidates.add(k);
          if (newSeal) c.candidates.remove(k);
          topologyDirty = true;
        }
        var b = c.beds.get(k);
        if (retained != null && c == retained.owner() && b == retained.bed()) {
          if (old != now) {
            b.revision++;
            b.state = ident(now);
            c.seq++;
            markAreaDirty();
          }
          continue;
        }
        if (retained != null || newTreeTissue) {
          if (b == null) continue; // Unenrolled native tree tissue is not a writable site.
          if (newTreeTissue && b.clear && b.cost == 0
              && b.origin == CoreState.Origin.ENROLLED && b.state.equals("minecraft:air")
              && !c.protectedEdits.contains(k)) {
            // The original empty-space-only consent cannot be used while physical tissue
            // occupies this cell; do not adopt or charge for an additional unearned block.
            b.revision++;
            c.seq++;
            markAreaDirty();
            continue;
          }
        }
        if (b != null) {
          if (b.cost > 0 && b.state.equals(ident(old)) && now.isAir())
            recentlyBroken.put(k, new Broken(c, b, b.state, b.cost, level.getGameTime()));
          b.revision++;
          b.origin = CoreState.Origin.PLAYER;
          b.ash = false;
          b.cost = 0;
          b.state = ident(now);
          c.seq++;
          markAreaDirty();
        }
        // Unknown external edits never acquire a bed or mint an ore. Any witnessed edit next to a
        // registered bed invalidates that support.
        if (!c.beds.isEmpty())
          for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
              for (int dz = -1; dz <= 1; dz++)
                if (c.beds.containsKey(Wave.offset(k, dx, dy, dz))) {
                  if (now.isAir()) c.protectedEdits.remove(k);
                  else c.protectedEdits.add(k);
                }
        if (c.stones.containsKey(k) && old.getBlock() != now.getBlock()) {
          c.stones.remove(k);
          c.seq++;
        }
      }
  }

  void playerHarvest(BlockPos pos, BlockState old) {
    explicitGrowthEdit(pos.asLong());
    var t = recentlyBroken.remove(pos.asLong());
    if (t == null || !t.expected.equals(ident(old))) return;
    var b = t.bed;
    b.origin = CoreState.Origin.HARVEST_VOID;
    b.state = "minecraft:air";
    b.revision++;
    t.core.book.harvested(t.cost);
    t.core.seq++;
    markAreaDirty();
  }

  void chunkChanged(int x, int z) {
    chunkCache.remove(ChunkPos.pack(x, z));
    if (!loaded || cores.isEmpty()) return;
    for (var c : cores.values())
      if (!c.retired
          && (c.rings[0].touchesChunk(x, z)
              || c.closure.touchesChunk(x, z)
              || !c.beds.isEmpty() && c.closure.state() == Closure.Seal.CLOSED)) {
        topologyDirty = true;
        break;
      }
  }

  private final FreshGround ground = new FreshGround(this);

  void chunkLoaded(LevelChunk chunk, boolean fresh) {
    clearGeometry();
    chunkCache.clear();
    chunkChanged(chunk.getPos().x(), chunk.getPos().z());
    ground.load(chunk, fresh);
  }

  void chunkUnloaded(int x, int z) {
    clearGeometry();
    chunkCache.clear();
    ground.unload(ChunkPos.pack(x, z));
    chunkChanged(x, z);
  }

  boolean topologyPending() {
    return topologyDirty;
  }

  void probeLeak(CoreState c) {
    if (c.probe == null) {
      var it = c.candidates.iterator();
      if (!it.hasNext()) return;
      long p = it.nextLong();
      it.remove();
      if (!c.testedHoles.add(p)) return;
      c.probe = new Closure.Aperture(c.root, p, this, 4096);
    }
    c.probe.step();
    if (c.probe.done) {
      if (c.probe.area > 0) c.leaks.put(c.probe.opening, c.probe.area);
      c.probe = null;
    }
  }

  void markAreaDirty() {
    areaDirty = true;
    scan = null;
  }

  private final class Scan {
    final Map<UUID, int[]> counts = new HashMap<>();
    final Map<UUID, Integer> ash = new HashMap<>();
    final Long2ObjectOpenHashMap<UUID> columns = new Long2ObjectOpenHashMap<>();
    final Iterator<CoreState> cs = cores.values().iterator();
    CoreState c;
    LongIterator beds;
    final Long2LongOpenHashMap chosen = new Long2LongOpenHashMap();

    boolean step() {
      while (beds == null || !beds.hasNext()) {
        if (!cs.hasNext()) return false;
        c = cs.next();
        if (c.retired || c.closure.state() != Closure.Seal.CLOSED) {
          beds = null;
          continue;
        }
        beds = c.beds.keySet().iterator();
        counts.put(c.id, new int[4]);
      }
      long p = beds.nextLong();
      var bed = c.beds.get(p);
      if (bed.clear
          || bed.origin == CoreState.Origin.PLAYER
          || bed.origin == CoreState.Origin.UNKNOWN
          || !c.rings[2].reached(p)
          || !c.closure.includes(p)
          || !isLoaded(p)
          || !bed.state.equals(ident(state(p)))
          || specialNear(c, p)) return true;
      long col = ChunkPos.pack(BlockPos.getX(p), BlockPos.getZ(p));
      UUID owner = columns.get(col);
      if (owner != null && !owner.equals(c.id)) return true;
      if (owner != null) {
        long other = chosen.get(col);
        if (BlockPos.getY(other) >= BlockPos.getY(p)) return true;
        var prev = c.beds.get(other);
        counts.get(c.id)[Book.FAMILIES.indexOf(prev.slate)]--;
        if (prev.ash) ash.merge(c.id, -1, Integer::sum);
      }
      columns.put(col, c.id);
      chosen.put(col, p);
      counts.get(c.id)[Book.FAMILIES.indexOf(bed.slate)]++;
      if (bed.ash) ash.merge(c.id, 1, Integer::sum);
      return true;
    }
  }

  private Scan scan;

  private void scanOne() {
    if (scan == null) scan = new Scan();
    if (!scan.step()) {
      areas.clear();
      areas.putAll(scan.counts);
      ashes.clear();
      ashes.putAll(scan.ash);
      colOwner.clear();
      colOwner.putAll(scan.columns);
      certifiedBeds.clear();
      certifiedBeds.putAll(scan.chosen);
      areaDirty = false;
      scan = null;
    }
  }

  private final Map<UUID, Integer> ringTurns = new HashMap<>();
  // Single-server-thread work scratch, reused only for one complete synchronous scheduling pass.
  private final ArrayList<CoreState> liveWork = new ArrayList<>();
  private int[] usedWork = new int[0];

  private boolean step(CoreState c, int ring, List<CoreState> live, EngineModule.TickBudget budget) {
    var w = c.rings[ring];
    int limit = c.limit(ring);
    if (w.head() > limit || everColdClaims && !claims.neighborhood(w.nextPosition(limit)))
      return false;
    workingCore = c;
    workingRing = ring;
    workingPeers = live;
    int r = w.stepBudgeted(limit, openForCurrent, commitForCurrent, budget);
    // A competing site was rotated, or an exact held proof used a bounded slice without
    // dispatch. Both charge a real scheduling attempt; neither fabricates a frontier commit.
    return r != 0 && r != -2;
  }

  // The scheduler is single-threaded. Reuse these capture-free hot delegates for every primitive
  // pop.
  private CoreState workingCore;
  private int workingRing;
  private List<CoreState> workingPeers;

  // A 3x3x3 expansion can touch at most two sections on each axis. The actual section
  // references and original ownership words are reused only within its synchronous,
  // nonmutating neighbor walk, never across a commit or physics event.
  private static final class ExpansionSection {
    long generation;
    SectionRead read;
    long[][] words;
    boolean ownerReady, hasForeign;
  }

  private final ExpansionSection[] expansion = new ExpansionSection[8];
  private long expansionGeneration;
  private int expansionX, expansionY, expansionZ;

  private void beginLocalExpansion(long center) {
    if (++expansionGeneration == 0) {
      Arrays.fill(expansion, null);
      expansionGeneration = 1;
    }
    expansionX = (BlockPos.getX(center) - 1) >> 4;
    expansionY = (BlockPos.getY(center) - 1) >> 4;
    expansionZ = (BlockPos.getZ(center) - 1) >> 4;
  }

  private Wave.Cell localExpansionCell(long p) {
    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
    if (y < level.getMinY() || y > level.getMaxY()) return Wave.Cell.UNKNOWN;
    int dx = (x >> 4) - expansionX, dy = (y >> 4) - expansionY, dz = (z >> 4) - expansionZ;
    if ((dx | dy | dz) < 0 || dx > 1 || dy > 1 || dz > 1)
      throw new IllegalStateException("Wave used a nonadjacent expansion reference");
    int slot = (dx << 2) | (dy << 1) | dz;
    var s = expansion[slot];
    if (s == null) expansion[slot] = s = new ExpansionSection();
    if (s.generation != expansionGeneration) {
      s.generation = expansionGeneration;
      s.read = geometry(p);
      s.ownerReady = false;
      s.words = null;
    }
    var read = s.read;
    if (read.sec == null
        || !read.inside && !level.getWorldBorder().isWithinBounds(x + .5, z + .5))
      return Wave.Cell.UNKNOWN;
    if (!read.noSeals
        && read.sec.getBlockState(x & 15, y & 15, z & 15).is(FrostRegistry.SEALS))
      return Wave.Cell.WALL;
    // Just like openForCurrent.at, ownership is queried only after a real physical PASS.
    if (!s.ownerReady) {
      s.words = claims.sectionWords(Wave.section(p));
      s.hasForeign = claims.anyForeign(s.words, workingCore);
      s.ownerReady = true;
    }
    if (!s.hasForeign) return Wave.Cell.PASS;
    // Preserve the original first-UUID ownership lookup, including any anomalously overlapping
    // serialized claims. A foreign mask alone would change that decision.
    var who = claims.owner(s.words, (x & 15) | ((z & 15) << 4) | ((y & 15) << 8));
    return who == null || who.equals(workingCore.id) ? Wave.Cell.PASS : Wave.Cell.FOREIGN;
  }

  private final Wave.Space openForCurrent =
      new Wave.Space() {
        @Override
        public Wave.Cell at(long p) {
          var x = Ecosystem.this.at(p);
          if (x != Wave.Cell.PASS) return x;
          var who = claims.get(p);
          return who == null || who.equals(workingCore.id) ? x : Wave.Cell.FOREIGN;
        }

        @Override
        public boolean stableDuringExpansion() {
          return true;
        }

        @Override
        public void beginExpansion(long center) {
          beginLocalExpansion(center);
        }

        @Override
        public Wave.Cell atNeighbor(long p) {
          return localExpansionCell(p);
        }
      };
  private final Wave.Visit commitForCurrent = this::visitCurrent;

  private boolean visitCurrent(long p, int d) {
    var c = workingCore;
    int ring = workingRing;
    var live = workingPeers;
    if (ring > 0 && (!c.rings[ring - 1].reached(p) || !c.id.equals(claims.get(p)))) return false;
    if (ring == 0) {
      var old = claims.get(p);
      if (old == null && p != c.root && !canArriveFirst(c, p, d, live)) return false;
      var owner = old == null ? claims.putIfAbsent(p, c.id) : old;
      if (owner != null && !owner.equals(c.id)) return false;

      biomes.queue(c, p, target(c).biome());
      if (c.closure.state() == Closure.Seal.OPEN
          && !c.testedHoles.contains(p)
          && c.candidates.size() < 32
          && Closure.neck(p, this)) c.candidates.add(p);
    }
    if (ring >= 1 && !c.beds.containsKey(p)) {
      var witness = ground.at(p);
      if (witness != null && witness.block().equals(ident(state(p))) && !specialNear(c, p)) {
        var bed =
            new CoreState.Bed(
                witness.role(), witness.biome(), witness.block(), CoreState.Origin.WORLDGEN, false);
        bed.slate = target(c).slate();
        c.beds.put(p, bed);
        markAreaDirty();
      }
    }
    if (c.beds.containsKey(p)) {
      if (ring == 2) markAreaDirty();
      if (ring >= 1) habitat.touch(c, p);
    }
    c.frontierCommits++;
    c.seq++;
    return true;
  }

  /**
   * Competition is decided by the least eligible arrival, then true route length, then unsigned
   * UUID; not by RR order.
   */
  static int lowerBound(long root, long p) {
    return lowerBoundDelta(
        Math.abs(BlockPos.getX(root) - BlockPos.getX(p)),
        Math.abs(BlockPos.getY(root) - BlockPos.getY(p)),
        Math.abs(BlockPos.getZ(root) - BlockPos.getZ(p)));
  }

  static int lowerBoundDelta(int x, int y, int z) {
    int lo = Math.min(x, Math.min(y, z)),
        hi = Math.max(x, Math.max(y, z)),
        mid = x + y + z - lo - hi;
    return Math.toIntExact(Math.min(Integer.MAX_VALUE - 1L, 10L * hi + 4L * mid + 3L * lo));
  }

  private boolean canArriveFirst(CoreState current, long p, int d, List<CoreState> live) {
    long mine = current.arrival(d);
    boolean insideCurrentClosed = current.closure.state() == Closure.Seal.CLOSED
        && current.closure.includes(p);
    for (int i = 0; i < live.size(); i++) {
      var other = live.get(i);
      if (other == current || other.tempo() == 0) continue;
      if (insideCurrentClosed && !current.closure.includes(other.root)
          || other.closure.state() == Closure.Seal.CLOSED && !other.closure.includes(p)) continue;
      int head = other.rings[0].head();
      if (head == Integer.MAX_VALUE) continue;
      int min = Math.max(lowerBound(other.root, p), head);
      long theirs = other.prospectiveArrival(min);
      if (theirs < mine
          || theirs == mine
              && (min < d || min == d && UUID_ORDER.compare(other.id, current.id) < 0)) {
        // A slower CPU slice is not proof that a real competing path lost. Projection can
        // only DELAY a disputed site; it never authorizes this other root to write a cell.
        int cap = other.distanceByEpoch(mine);
        if (min > cap) continue;
        min = Math.max(min, other.rings[0].contenderBound(p, head, cap));
        if (min > cap) continue;
        theirs = other.prospectiveArrival(min);
        if (theirs < mine
            || theirs == mine
                && (min < d || min == d && UUID_ORDER.compare(other.id, current.id) < 0))
          return false;
      }
    }
    return true;
  }

  void work(EngineModule.TickBudget b) {
    if (!b.time() || !ready()) return;
    long t0 = System.nanoTime();
    habitat.publish(b);
    long t1 = System.nanoTime();
    biomes.network(this, b);
    long t2 = System.nanoTime();
    biomes.flushOne(this, b);
    long t3 = System.nanoTime();
    b.habitatNs += t1 - t0;
    b.networkNs += t2 - t1;
    b.sectionNs += t3 - t2;
    liveWork.clear();
    for (var c : cores.values()) if (!c.retired && rootLoaded(c)) liveWork.add(c);
    var live = liveWork;
    if (live.isEmpty()) return;
    int perCore = live.size() == 1 ? 256 : 128;
    if (usedWork.length < live.size()) usedWork = new int[live.size()];
    else Arrays.fill(usedWork, 0, live.size(), 0);
    int[] usedBy = usedWork;
    // Partition a small, actual charged share for certifying loaded habitat. The only proof
    // still consists of SIX checked real faces per dequeue. Its work is bounded by the same
    // deadline, 256-pop ceiling and per-core deficit as the ordinary expansion.
    for (int k = 0; k < live.size() && !memoryStopped && b.pop(); k++) {
      int ci = Math.floorMod(turn + k, live.size());
      var c = live.get(ci);
      int slices = 0;
      while (slices < 32 && c.closure.pending() && b.pop()) {
        c.closure.step(this);
        usedBy[ci]++;
        b.pops++;
        slices++;
      }
      if (slices > 0 && c.closure.state() != Closure.Seal.UNKNOWN) {
        if (c.reason.equals("RECHECKING")) c.reason = "OK";
        markAreaDirty();
      }
    }
    for (int round = 0; round < 32 && b.pop(); round++) {
      boolean any = false;
      for (int n = 0; n < live.size() && b.pop(); n++) {
        int ci = Math.floorMod(turn + n, live.size());
        var c = live.get(ci);
        int max = Math.min(16, perCore - usedBy[ci]), used = 0;
        if (max <= 0) continue;
        if (round == 0) habitat.maintain(c, b);
        int index = ringTurns.getOrDefault(c.id, 0);
        while (used < max && b.pop()) {
          if (c.closure.state() == Closure.Seal.OPEN
              && (c.probe != null || !c.candidates.isEmpty())
              && ((used & 3) == 2)) {
            probeLeak(c);
            b.pops++;
            used++;
            continue;
          }
          if (areaDirty && ((used & 3) == 0)) {
            scanOne();
            b.pops++;
            used++;
            continue;
          }
          if (!memoryStopped && c.closure.pending() && ((used & 3) <= 1)) {
            var before = c.closure.state();
            c.closure.step(this);
            if (before != c.closure.state()) {
              markAreaDirty();
              if (c.reason.equals("RECHECKING")) c.reason = "OK";
            }
            b.pops++;
            used++;
            continue;
          }
          boolean did = false;
          for (int j = 0; j < 3; j++) {
            int ring = Math.floorMod(index++, 3);
            if (!memoryStopped && c.tempo() > 0 && step(c, ring, live, b)) {
              did = true;
              break;
            }
          }
          if (!did && !memoryStopped && c.closure.pending()) {
            c.closure.step(this);
            if (c.closure.state() != Closure.Seal.UNKNOWN) markAreaDirty();
            did = true;
          }
          if (!did && areaDirty) {
            scanOne();
            did = true;
          }
          if (!did
              && c.closure.state() == Closure.Seal.OPEN
              && (c.probe != null || !c.candidates.isEmpty())) {
            probeLeak(c);
            did = true;
          }
          if (!did) break;
          b.pops++;
          used++;
          if ((b.pops & 15) == 0) {
            memory = 0;
            for (var q : live) {
              for (var ring : q.rings) memory += ring.bytes();
              memory += q.closure.bytes() + q.claims.bytes();
            }
            memoryStopped = memory >= 64L * 1024 * 1024 - 65536;
            if (memoryStopped || journal.queuedBytes.get() >= Journal.MAX_QUEUE) {
              c.reason = "WAITING_IO";
              break;
            }
          }
        }
        ringTurns.put(c.id, index);
        usedBy[ci] += used;
        any |= used != 0;
      }
      if (!any) break;
    }
    turn++;
    if (b.time()) {
      long t = System.nanoTime();
      biomes.flushOne(this, b);
      b.sectionNs += System.nanoTime() - t;
    }
    if (b.time())
      for (var c : live) {
        if (!b.time()) break;
        habitat.maintain(c, b);
      }
  }

  BiosphereApi.Telemetry telemetry(UUID id) {
    var c = cores.get(id);
    return new BiosphereApi.Telemetry(
        biomes.changed,
        biomes.sent,
        biomes.bytes,
        memory,
        journal.queuedBytes.get(),
        c == null ? 0 : Arrays.stream(c.rings).mapToInt(Wave::parkedSections).sum(),
        memoryStopped || journal.queuedBytes.get() >= Journal.MAX_QUEUE,
        biomes.oldest());
  }

  /** Peek only. Do not finish journal loading, warm cold pages, or run a topology rebuild for a lens. */
  boolean observationReady() {
    return loaded && !broken && journal.fault == null && !topologyDirty;
  }

  CoreState stored(UUID id) {
    return cores.get(id);
  }

  Optional<BiosphereApi.Snapshot> inspect(UUID id) {
    if (!ready()) return Optional.empty();
    var c = cores.get(id);
    if (c == null) return Optional.empty();
    boolean live = rootLoaded(c);
    int a = areaDirty ? 0 : Arrays.stream(areas.getOrDefault(id, new int[4])).sum();
    String phase =
        c.retired
            ? "RETIRED"
            : !live
                ? "SUSPENDED"
                : c.book.dormant
                    ? "DORMANT"
                    : c.book.capacity.signum() == 0
                        ? "SPROUTING"
                        : c.book.balance.compareTo(c.book.capacity.multiply(new BigDecimal("0.70")))
                                < 0
                            ? "STRAINED"
                            : "HEALTHY";
    return Optional.of(
        new BiosphereApi.Snapshot(
            world,
            level.dimension().identifier().toString(),
            id,
            c.rev,
            c.climateRev,
            c.sealRev,
            c.seq,
            c.loadedTick,
            phase,
            topologyDirty ? "UNKNOWN" : c.closure.state().name(),
            List.of(c.rings[0].depth, c.rings[1].depth, c.rings[2].depth),
            a,
            c.book.balance.toPlainString(),
            c.book.stock.toPlainString(),
            c.pool,
            c.key,
            target(c).biome(),
            !live
                ? "UNLOADED"
                : memoryStopped
                    ? "WAITING_IO"
                    : c.reason.equals("RECHECKING") && c.closure.state() != Closure.Seal.UNKNOWN
                        ? "OK"
                        : c.reason,
            c.frontierCommits,
            c.lastObserved < 0 ? -1 : Math.max(0, level.getGameTime() - c.lastObserved),
            c.stones.long2ObjectEntrySet().stream()
                .collect(
                    java.util.stream.Collectors.toUnmodifiableMap(
                        x -> BlockPos.of(x.getLongKey()),
                        x -> BiosphereApi.Stone.valueOf(x.getValue()))),
            c.keySlot,
            c.outputSlot,
            catalog.pools().get(c.pool).terrain()));
  }

  Optional<BiosphereApi.Survey> survey(UUID id) {
    return inspect(id)
        .map(
            view -> {
              var c = cores.get(id);
              var holes = new HashMap<BlockPos, Integer>();
              for (var it : c.leaks.long2IntEntrySet())
                holes.put(BlockPos.of(it.getLongKey()), it.getIntValue());
              return new BiosphereApi.Survey(
                  view,
                  Map.copyOf(holes),
                  Arrays.stream(c.rings).mapToInt(Wave::parkedSections).sum());
            });
  }

  void changedHabitat(CoreState c, CoreState.Bed bed, String family) {
    bed.slate = family;
    c.seq++;
    markAreaDirty();
  }

  void funded(CoreState c) {
    if (c.key.isEmpty()) {
      c.cursors.merge(c.pool, 1L, Long::sum);
      targets.remove(c.id);
    }
  }

  String harvest(
      UUID machine,
      UUID op,
      UUID core,
      BlockPos src,
      BlockPos device,
      ItemStack sample,
      BiosphereApi.HarvestSink sink) {
    return habitat.harvest(cores.get(core), machine, op, src, device, sample, sink);
  }
}
