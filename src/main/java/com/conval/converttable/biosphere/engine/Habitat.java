package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import com.example.converttable.ConvertTable;
import com.google.gson.*;
import it.unimi.dsi.fastutil.longs.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Propose on detached memory; only the server thread may compare, charge and edit explicit eligible
 * beds.
 */
final class Habitat {
  private enum Kind {
    TRANSITION,
    WITHER,
    REPAIR,
    ORDINARY,
    ORE,
    TREE
  }

  private record Pioneer(BlockState block, boolean clearance) {}

  private record Task(
      CoreState c,
      long position,
      long seal,
      long climate,
      long bedRev,
      String target,
      String slate,
      String op,
      int price,
      Kind kind,
      Map<Long, Long> revisions,
      CompletableFuture<DetachedFeatures.Shape> future) {}

  private final Ecosystem env;
  private final ExecutorService planner =
      Executors.newSingleThreadExecutor(
          r -> {
            var t = new Thread(r, "Snowline detached terrain");
            t.setDaemon(true);
            return t;
          });
  private final Map<UUID, LongLinkedOpenHashSet> rotation = new HashMap<>();
  private final Map<String, Pioneer> pioneers = new HashMap<>();
  private final Set<String> rejected = new HashSet<>();
  private final Map<UUID, Integer> turn = new HashMap<>();
  private final Set<String> logged = new HashSet<>();
  private Task job;

  Habitat(Ecosystem e) {
    env = e;
    load();
  }

  void load() {
    try (var in =
        env.level
            .getServer()
            .getResourceManager()
            .openAsReader(ConvertTable.id("biosphere/pioneers.json"))) {
      var root = JsonParser.parseReader(in).getAsJsonObject();
      if (root.get("schema").getAsInt() != 1)
        throw new IllegalStateException("Unknown pioneer schema");
      var rows = new HashMap<String, Pioneer>();
      for (var it : root.getAsJsonObject("biomes").entrySet()) {
        var row = it.getValue().getAsJsonObject();
        var b =
            BuiltInRegistries.BLOCK
                .get(Identifier.parse(row.get("block").getAsString()))
                .orElseThrow()
                .value();
        if (b == Blocks.AIR || b.defaultBlockState().hasBlockEntity())
          throw new IllegalStateException("Unsafe pioneer " + b);
        rows.put(
            it.getKey(),
            new Pioneer(b.defaultBlockState(), "clear".equals(row.get("site").getAsString())));
      }
      if (rows.size() < 57) throw new IllegalStateException("Missing pioneers");
      pioneers.clear();
      pioneers.putAll(rows);
    } catch (Exception ex) {
      throw new IllegalStateException("Invalid biosphere pioneers", ex);
    }
  }

  void close() {
    planner.shutdownNow();
  }

  void touch(CoreState c, long p) {
    rotation.computeIfAbsent(c.id, i -> new LongLinkedOpenHashSet()).add(p);
  }

  private final Map<UUID, Map<ClimateCatalog.Ore, Long>> anchors = new HashMap<>();

  private boolean exposed(BlockPos p) {
    boolean air = false, mineral = false;
    for (var dir : Direction.values()) {
      var n = p.relative(dir);
      if (!env.isLoaded(n.asLong())) return false;
      var s = env.state(n.asLong());
      air |= s.isAir();
      mineral |=
          s.is(Blocks.AMETHYST_BLOCK) || s.is(Blocks.BUDDING_AMETHYST) || s.is(Blocks.CALCITE);
    }
    return air && mineral;
  }

  private boolean anchor(CoreState c, ClimateCatalog.Ore row, long p) {
    var bed = c.beds.get(p);
    int y = BlockPos.getY(p);
    if (bed == null
        || bed.cost != 0
        || bed.ash
        || bed.clear
        || y < row.minY()
        || y > row.maxY()
        || !env.isLoaded(p)
        || !("host".equals(bed.role) || "deep_host".equals(bed.role))) return false;
    if (row.host().equals("exposed_geode")) return exposed(BlockPos.of(p));
    return env.state(p).is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
        && (!row.host().equals("deep_stone") || bed.role.equals("deep_host"));
  }

  private void rememberAnchor(CoreState c, long pos, String biome) {
    var bed = c.beds.get(pos);
    if (!("host".equals(bed.role) || "deep_host".equals(bed.role))) return;
    var known = anchors.computeIfAbsent(c.id, k -> new HashMap<>());
    for (var row : env.catalog.ores())
      if (row.biome().equals(biome) && anchor(c, row, pos)) known.put(row, pos);
  }

  ClimateCatalog.Ore ore(CoreState c) {
    var known = anchors.get(c.id);
    if (known == null || known.isEmpty()) return null;
    String biome = env.target(c).biome();
    var eligible = new ArrayList<ClimateCatalog.Ore>();
    for (var row : env.catalog.ores()) {
      var p = known.get(row);
      if (p != null && row.biome().equals(biome) && anchor(c, row, p) && env.eligible(c, p, true))
        eligible.add(row);
    }
    return eligible.isEmpty()
        ? null
        : eligible.get(Math.floorMod(turn.getOrDefault(c.id, 0), eligible.size()));
  }

  private void warnOnce(String why) {
    if (logged.add(why)) ConvertTable.LOGGER.info("Biosphere excluded proposal: {}", why);
  }

  void maintain(CoreState c, EngineModule.TickBudget b) {
    if (!b.time() || env.topologyPending()) return;
    if (c.book.everFunded && c.closure.state() == Closure.Seal.CLOSED && !c.book.dormant) issue(c);
    if (job != null || c.beds.isEmpty()) return;
    var order = rotation.computeIfAbsent(c.id, i -> new LongLinkedOpenHashSet(c.beds.keySet()));
    if (order.isEmpty()) return;
    long p = order.removeFirstLong();
    order.add(p);
    var bed = c.beds.get(p);
    if (bed == null || !env.eligible(c, p, false) || p == c.root) return;
    var member = env.target(c);
    boolean closed = c.closure.includes(p);
    String to =
        env.catalog.transition(bed.initialBiome, member.biome(), bed.role, bed.state, closed);
    if (!bed.clear
        && !bed.ash
        && bed.cost == 0
        && (bed.origin == CoreState.Origin.ENROLLED || bed.origin == CoreState.Origin.WORLDGEN)
        && to != null) {
      var next = block(to);
      if (next != null) {
        direct(c, p, bed, member, Kind.TRANSITION, next, 0);
        return;
      }
    }
    if (!closed || !env.eligible(c, p, true)) return;
    if (c.book.dormant) {
      if (c.book.ashDemand.compareTo(BigDecimal.ONE) >= 0 && !bed.ash && !bed.clear) {
        direct(c, p, bed, member, Kind.WITHER, FrostRegistry.ASH.defaultBlockState(), 0);
      }
      return;
    }
    if (bed.ash) {
      if (c.loadedTick - bed.ashSince >= 2400 && c.book.repair.compareTo(BigDecimal.ONE) >= 0) {
        var s = block(bed.original);
        if (s != null) direct(c, p, bed, member, Kind.REPAIR, s, 0);
      }
      return;
    }
    if (bed.cost > 0) return;
    rememberAnchor(c, p, member.biome());
    var o = ore(c);
    if (o != null
        && !bed.clear
        && c.book.ore.compareTo(BigDecimal.valueOf(o.cost())) >= 0
        && o.minY() <= BlockPos.getY(p)
        && BlockPos.getY(p) <= o.maxY()
        && ("host".equals(bed.role) || "deep_host".equals(bed.role))) {
      if (o.host().equals("exposed_geode") && exposed(BlockPos.of(p))) {
        var solid =
            o.harvest().equals("minecraft:calcite") ? Blocks.CALCITE : Blocks.AMETHYST_CLUSTER;
        var loc = BlockPos.of(p);
        if (solid.defaultBlockState().canSurvive(env.level, loc)) {
          start(
              c,
              p,
              bed,
              member,
              Kind.ORE,
              o.cost(),
              () ->
                  new DetachedFeatures.Shape(
                      Map.of(loc, solid.defaultBlockState()), List.of(), true));
          return;
        }
      }
      if (o.feature().contains("ore_")
          && env.state(p).is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)) {
        var f = feature(o.feature());
        var gen = env.level.getChunkSource().getGenerator();
        var palettes = PalettedContainerFactory.create(env.level.registryAccess());
        var seed =
            DetachedFeatures.seed(
                env.level.getSeed(), env.level.dimension().identifier().toString(), p, o.feature());
        var host = env.state(p);
        BlockPos a = BlockPos.of(p);
        start(
            c,
            p,
            bed,
            member,
            Kind.ORE,
            o.cost(),
            () -> DetachedFeatures.ore(f, gen, palettes, a, host, seed));
        return;
      }
    }
    if (c.book.regen.compareTo(BigDecimal.ONE) < 0) return;
    var nativePioneer = pioneers.get(member.biome());
    if (nativePioneer == null
        || nativePioneer.clearance() != bed.clear && bed.origin != CoreState.Origin.HARVEST_VOID)
      return;
    var proposed =
        bed.origin == CoreState.Origin.HARVEST_VOID && !bed.original.equals("minecraft:air")
            ? block(bed.original)
            : nativePioneer.block();
    if (proposed == null || env.state(p) == proposed) return;
    var a = BlockPos.of(p);
    if (!proposed.canSurvive(env.level, a)
        || proposed.getBlock() instanceof FallingBlock
            && !env.level.getBlockState(a.below()).isFaceSturdy(env.level, a.below(), Direction.UP))
      return;
    var site = env.catalog.pools().get(c.pool).site();
    if ((site.equals("wet") || site.equals("bank") && !member.biome().endsWith("mushroom_fields"))
        && !hasWater(a)) return;
    var gen = env.level.getChunkSource().getGenerator();
    var rng = env.level.getChunkSource().randomState();
    var height = LevelHeightAccessor.create(env.level.getMinY(), env.level.getHeight());
    var dimension = env.level.dimension().identifier().toString();
    long worldSeed = env.level.getSeed();
    boolean tree =
        bed.clear
            && member.slate().equals("wood")
            && c.book.regen.intValue() >= 8
            && !rejected.contains(c.id + "/" + p + "/tree/" + c.sealRev);
    var treeFeature = tree ? feature("minecraft:oak") : null;
    final int ceiling = roof(c, p);
    final String row = member.biome();
    var permittedHeights = new HashSet<Integer>();
    for (int dy = -2; dy <= 2; dy++) {
      long np = Wave.offset(p, 0, dy, 0);
      var nb = c.beds.get(np);
      if (nb != null
          && env.eligible(c, np, true)
          && env.state(np) != proposed
          && nb.cost == 0
          && (!nativePioneer.clearance() || nb.clear)) permittedHeights.add(dy);
    }
    start(
        c,
        p,
        bed,
        member,
        tree ? Kind.TREE : Kind.ORDINARY,
        1,
        () -> {
          if (tree)
            return DetachedFeatures.tree(
                treeFeature, gen, a, DetachedFeatures.seed(worldSeed, dimension, p, "oak"));
          int x = a.getX(),
              z = a.getZ(),
              cx = Math.floorDiv(x, 48) * 48 + 24,
              cz = Math.floorDiv(z, 48) * 48 + 24;
          int nativeY = DetachedFeatures.top(gen, rng, height, x, z),
              center = DetachedFeatures.top(gen, rng, height, cx, cz);
          int dy = DetachedFeatures.offset(x, z, nativeY, center, a.getY(), ceiling);
          BlockPos pos = a.offset(0, permittedHeights.contains(dy) ? dy : 0, 0);
          return new DetachedFeatures.Shape(Map.of(pos, proposed), List.of(), false);
        });
  }

  private boolean hasWater(BlockPos a) {
    for (var d : Direction.values()) {
      var q = a.relative(d);
      if (env.isLoaded(q.asLong())
          && env.state(q.asLong()).getFluidState().is(net.minecraft.tags.FluidTags.WATER))
        return true;
    }
    return false;
  }

  private int roof(CoreState c, long p) {
    int y = BlockPos.getY(p);
    for (int i = 1; i <= 4; i++) {
      long n = Wave.offset(p, 0, i, 0);
      if (!env.isLoaded(n) || !env.state(n).isAir()) return y + i;
    }
    return y + 5;
  }

  private Feature feature(String id) {
    return env.level
        .registryAccess()
        .lookupOrThrow(Registries.FEATURE)
        .getOrThrow(ResourceKey.create(Registries.FEATURE, Identifier.parse(id)))
        .value();
  }

  private static BlockState block(String id) {
    return BuiltInRegistries.BLOCK
        .get(Identifier.parse(id))
        .map(h -> h.value().defaultBlockState())
        .orElse(null);
  }

  private void direct(
      CoreState c,
      long p,
      CoreState.Bed bed,
      ClimateCatalog.Member m,
      Kind k,
      BlockState state,
      int cost) {
    start(
        c,
        p,
        bed,
        m,
        k,
        cost,
        () -> new DetachedFeatures.Shape(Map.of(BlockPos.of(p), state), List.of(), false));
  }

  private void start(
      CoreState c,
      long p,
      CoreState.Bed bed,
      ClimateCatalog.Member m,
      Kind k,
      int cost,
      java.util.function.Supplier<DetachedFeatures.Shape> plan) {
    var revs = new HashMap<Long, Long>();
    if (k == Kind.TREE || k == Kind.ORE) {
      for (var entry : c.beds.long2ObjectEntrySet()) {
        long n = entry.getLongKey();
        if (Math.abs(BlockPos.getX(n) - BlockPos.getX(p)) <= 16
            && Math.abs(BlockPos.getZ(n) - BlockPos.getZ(p)) <= 16
            && Math.abs(BlockPos.getY(n) - BlockPos.getY(p)) <= 16)
          revs.put(n, entry.getValue().revision);
      }
    } else
      for (int dy = -2; dy <= 2; dy++) {
        long n = Wave.offset(p, 0, dy, 0);
        var nb = c.beds.get(n);
        if (nb != null) revs.put(n, nb.revision);
      }
    String op =
        "site/"
            + c.id
            + "/"
            + p
            + "/"
            + c.sealRev
            + "/"
            + bed.revision
            + "/"
            + c.book.minutes
            + "/"
            + k;
    job =
        new Task(
            c,
            p,
            c.sealRev,
            c.climateRev,
            bed.revision,
            m.biome(),
            m.slate(),
            op,
            cost,
            k,
            Map.copyOf(revs),
            CompletableFuture.supplyAsync(plan, planner));
  }

  void publish(EngineModule.TickBudget b) {
    var t = job;
    if (t == null || !t.future.isDone() || !b.time()) return;
    var c = t.c;
    if (c.retired || env.topologyPending() || t.seal != c.sealRev || t.climate != c.climateRev) {
      job = null;
      return;
    }
    DetachedFeatures.Shape shape;
    try {
      shape = t.future.join();
    } catch (CompletionException e) {
      if (e.getCause() instanceof DetachedFeatures.Unsupported why) {
        c.reason = "UNSUITABLE_SITE";
        warnOnce(why.getMessage());
        if (t.kind == Kind.TREE) rejected.add(c.id + "/" + t.position + "/tree/" + c.sealRev);
        job = null;
        return;
      }
      throw e;
    }
    if (shape.blocks().isEmpty()) {
      job = null;
      return;
    }
    String result =
        env.mutate(
            t.op,
            t.op + "/" + t.target,
            () -> {
              var good = new ArrayList<Map.Entry<BlockPos, BlockState>>();
              for (var row : shape.blocks().entrySet()) {
                long n = row.getKey().asLong();
                CoreState.Bed bed = c.beds.get(n);
                Long expected = t.revisions.get(n);
                if (bed == null
                    || expected == null
                    || bed.revision != expected
                    || !env.eligible(c, n, t.kind != Kind.TRANSITION)
                    || row.getValue().hasBlockEntity()
                    || !row.getValue().getFluidState().isEmpty()) continue;
                if (t.kind == Kind.ORE
                    && row.getValue().is(Blocks.AMETHYST_CLUSTER)
                    && (!exposed(row.getKey())
                        || !row.getValue().canSurvive(env.level, row.getKey()))) continue;
                if (row.getValue().getBlock() instanceof FallingBlock
                    && !env.level
                        .getBlockState(row.getKey().below())
                        .isFaceSturdy(env.level, row.getKey().below(), Direction.UP)) continue;
                if (t.kind == Kind.TREE && !bed.clear && !row.getValue().is(Blocks.DIRT)) continue;
                if (t.kind == Kind.ORE && (bed.clear || bed.cost != 0 || bed.ash)
                    || t.kind == Kind.ORDINARY && (bed.cost != 0 || bed.ash)) continue;
                if (env.state(n) == row.getValue()) {
                  if (t.kind != Kind.TREE) continue;
                } else if (t.kind == Kind.ORDINARY
                    && !row.getValue().canSurvive(env.level, row.getKey())) continue;
                good.add(row);
              }
              if (shape.vein()) {
                if (good.size() * 10 < shape.blocks().size() * 7) return "UNSUITABLE_SITE";
                int can =
                    Math.min(
                        64 - b.writes,
                        c.book.ore.divideToIntegralValue(BigDecimal.valueOf(t.price)).intValue());
                if (can <= 0) return "OVER_CAP";
                if (good.size() > can) good.subList(can, good.size()).clear();
              } else if (good.size() != shape.blocks().size() || good.size() > 64)
                return "UNSUITABLE_SITE";
              if (good.isEmpty()) return "UNSUITABLE_SITE";
              if (good.size() + b.writes > 64) return "WAITING_IO";
              int charged = t.price * good.size();
              if ((t.kind == Kind.ORDINARY || t.kind == Kind.TREE)
                  && c.book.regen.compareTo(BigDecimal.valueOf(charged)) < 0) return "OVER_CAP";
              for (var row : good) {
                long n = row.getKey().asLong();
                var bed = c.beds.get(n);
                if (env.state(n) == row.getValue()) continue;
                String prior = bed.state;
                if (!env.write(row.getKey(), row.getValue()))
                  throw new IllegalStateException(
                      "Validated habitat edit failed at " + row.getKey());
                b.writes++;
                bed.revision++;
                bed.state = Ecosystem.ident(row.getValue());
                bed.origin = CoreState.Origin.ECO;
                if (row.getValue().is(FrostRegistry.ASH)) {
                  bed.ash = true;
                  bed.ashSince = c.loadedTick;
                  bed.original = prior;
                  if (t.kind == Kind.WITHER)
                    c.book.ashDemand = c.book.ashDemand.subtract(BigDecimal.ONE);
                  bed.cost = 0;
                } else if (t.kind == Kind.REPAIR) {
                  bed.ash = false;
                  c.book.repair = c.book.repair.subtract(BigDecimal.ONE);
                  bed.ashSince = -1;
                } else if (t.price > 0) {
                  c.book.paid(t.price, shape.vein());
                  bed.original = bed.state;
                  bed.cost = t.price;
                  env.changedHabitat(c, bed, t.slate);
                }
                // The census also supplies the ash fraction to the loaded-time ledger. Free
                // transitions, withering and repair change the same physical/recorded bed.
                env.markAreaDirty();
              }
              for (var effect : shape.effects())
                if (c.beds.containsKey(effect.pos().asLong())
                    && env.state(effect.pos().asLong()).getBlock() == effect.block())
                  env.level.scheduleTick(effect.pos(), effect.block(), effect.delay());
              if (t.price > 0) {
                env.funded(c);
                if (shape.vein()) turn.merge(c.id, 1, Integer::sum);
              }
              c.seq++;
              return "OK";
            });
    if (!result.equals("WAITING_IO")) {
      if (t.kind == Kind.TREE && !result.equals("OK"))
        rejected.add(c.id + "/" + t.position + "/tree/" + c.sealRev);
      c.reason = result;
      job = null;
    }
  }

  private void issue(CoreState c) {
    for (int i = 0; i < 4; i++)
      if (c.book.slates[i].compareTo(Book.SIXTEEN) >= 0) {
        var stack =
            new ItemStack(
                BuiltInRegistries.ITEM
                    .get(Identifier.parse(env.catalog.slates().get(Book.FAMILIES.get(i))))
                    .orElseThrow()
                    .value());
        var physical = env.level.getBlockEntity(BlockPos.of(c.root));
        if (!(physical instanceof CoreEntity be)) return;
        var in = be.getItem(1);
        if (!in.isEmpty()
            && (!ItemStack.isSameItemSameComponents(in, stack)
                || in.getCount() >= in.getMaxStackSize())) {
          c.reason = "OUTPUT_FULL";
          c.book.outputBlocked = true;
          for (int j = 0; j < 4; j++) c.book.slates[j] = c.book.slates[j].min(Book.SIXTEEN);
          continue;
        }
        final int f = i;
        c.book.outputBlocked = false;
        String ticket = "slate/" + c.id + "/" + f + "/" + c.book.issued[f];
        String result =
            env.mutate(
                ticket,
                ticket,
                () -> {
                  if (!be.issue(stack, ticket)) return "OUTPUT_FULL";
                  c.book.slates[f] = c.book.slates[f].subtract(Book.SIXTEEN);
                  c.book.issued[f]++;
                  c.seq++;
                  return "OK";
                });
        if (!result.equals("WAITING_IO")) c.reason = result;
        return;
      }
  }

  String harvest(
      CoreState c,
      UUID machine,
      UUID op,
      BlockPos p,
      BlockPos device,
      ItemStack sample,
      BiosphereApi.HarvestSink sink) {
    if (c == null
        || machine == null
        || op == null
        || sample == null
        || sample.isEmpty()
        || p == null
        || device == null
        || sink == null) return "BAD_INPUT";
    String sk = BuiltInRegistries.ITEM.getKey(sample.getItem()) + "/" + sample.getComponents();
    String ticket = machine + "/" + op;
    return env.mutate(
        ticket,
        "harvest/" + c.id + "/" + p.asLong() + "/" + device.asLong() + "/" + sk,
        () -> {
          if (c.retired
              || !"HARVESTER".equals(c.stones.get(device.asLong()))
              || !env.isLoaded(device.asLong())
              || !env.state(device.asLong()).is(FrostRegistry.HARVESTER)
              || !env.eligible(c, p.asLong(), true)) return "DENIED";
          var bed = c.beds.get(p.asLong());
          if (bed.cost < 1 || bed.ash || bed.origin != CoreState.Origin.ECO)
            return "UNSUITABLE_SITE";
          long tick = c.loadedTick;
          var prev = c.meters.get(machine);
          long saved =
              prev == null || !prev.sample().equals(sk)
                  ? 0
                  : prev.units() + 4 * Math.max(0, tick - prev.seen());
          long units = Math.min(Math.max(4, bed.cost) * 1200L, saved);
          c.meters.put(machine, new CoreState.Meter(sk, tick, units));
          if (units < bed.cost * 1200L) return "OVER_CAP";
          var tool = new ItemStack(Items.DIAMOND_PICKAXE);
          var drops = Block.getDrops(env.state(p.asLong()), env.level, p, null, null, tool);
          if (drops.size() != 1 || !ItemStack.isSameItemSameComponents(sample, drops.getFirst()))
            return "UNSUITABLE_SITE";
          if (!sink.accept(drops.getFirst().copy(), ticket)) return "OUTPUT_FULL";
          if (!env.write(p, Blocks.AIR.defaultBlockState()))
            throw new IllegalStateException(
                "Harvest receiver accepted but site changed; reconcile " + ticket);
          c.meters.put(machine, new CoreState.Meter(sk, tick, units - bed.cost * 1200L));
          c.book.harvested(bed.cost);
          bed.cost = 0;
          bed.revision++;
          bed.origin = CoreState.Origin.HARVEST_VOID;
          bed.state = "minecraft:air";
          c.seq++;
          env.markAreaDirty();
          return "OK";
        });
  }
}
