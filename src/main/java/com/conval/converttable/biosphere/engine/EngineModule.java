package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import com.example.converttable.ConvertTable;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public final class EngineModule implements ModInitializer {
  static BlockEntityType<CoreEntity> CORE_TYPE;
  static final List<BiosphereApi.Permission> GUARDS = new CopyOnWriteArrayList<>();
  private static final Map<ServerLevel, Ecosystem> LEVELS = new IdentityHashMap<>();

  static Ecosystem level(ServerLevel level) {
    if (!level.getServer().isSameThread())
      throw new IllegalStateException("Biosphere API requires server thread");
    return LEVELS.computeIfAbsent(level, Ecosystem::new);
  }

  /** Unlike level(), an observation can never open storage for a new dimension. */
  static Ecosystem observed(ServerLevel level) {
    if (!level.getServer().isSameThread())
      throw new IllegalStateException("Contour queries require the server thread");
    return LEVELS.get(level);
  }

  @Override
  public void onInitialize() {
    CORE_TYPE =
        Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ConvertTable.id("origo_bjorda"),
            new BlockEntityType<>(CoreEntity::new, Set.of(FrostRegistry.CORE)));
    ServerLifecycleEvents.SERVER_STARTED.register(
        s -> {
          for (var l : s.getAllLevels()) level(l);
        });
    ServerTickEvents.END_SERVER_TICK.register(EngineModule::tick);
    SurveyContours.register();
    ServerLifecycleEvents.END_DATA_PACK_RELOAD.register(
        (s, m, ok) -> {
          if (ok) for (var l : s.getAllLevels()) level(l).reload();
        });
    ServerLifecycleEvents.AFTER_SAVE.register(
        (s, flush, force) -> {
          long mark = System.nanoTime();
          try {
            for (var e : List.copyOf(LEVELS.values())) if (e.level.getServer() == s) e.save(flush);
          } finally {
            if (!measuring) externalNanos += System.nanoTime() - mark;
          }
        });
    ServerLifecycleEvents.SERVER_STOPPED.register(
        s -> {
          for (var it = LEVELS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getKey().getServer() == s) {
              e.getValue().close();
              it.remove();
            }
          }
        });
    ServerChunkEvents.CHUNK_LOAD.register(
        (l, c, generated) -> {
          var e = LEVELS.get(l);
          if (e != null) {
            long mark = System.nanoTime();
            try {
              e.chunkLoaded(c, generated);
            } finally {
              if (!measuring) externalNanos += System.nanoTime() - mark;
            }
          }
        });
    ServerChunkEvents.CHUNK_UNLOAD.register(
        (l, c) -> {
          var e = LEVELS.get(l);
          if (e != null) {
            long mark = System.nanoTime();
            try {
              e.chunkUnloaded(c.getPos().x(), c.getPos().z());
            } finally {
              if (!measuring) externalNanos += System.nanoTime() - mark;
            }
          }
        });
    PlayerBlockBreakEvents.BEFORE.register((l, p, pos, st, be) -> !st.is(FrostRegistry.CORE));
    PlayerBlockBreakEvents.AFTER.register(
        (l, p, pos, st, be) -> {
          if (l instanceof ServerLevel s) {
            var e = LEVELS.get(s);
            if (e != null) e.playerHarvest(pos, st);
          }
        });
  }

  public static void naturalGrowth(ServerLevel level, BlockPos pos, BlockState state, Runnable vanilla) {
    var e = LEVELS.get(level);
    if (e == null) vanilla.run();
    else e.naturalGrowth(pos, state, vanilla);
  }

  public static void changed(Level l, BlockPos p, BlockState old, BlockState now) {
    if (l instanceof ServerLevel s) {
      var e = LEVELS.get(s);
      if (e != null) {
        long mark = System.nanoTime();
        try {
          e.changed(p, old, now);
        } finally {
          if (!measuring) externalNanos += System.nanoTime() - mark;
        }
      }
    }
  }

  public static void placed(ServerPlayer player, BlockPos pos, BlockState state) {
    level(player.level()).placed(player, pos, state);
  }

  static long lastCost, externalNanos;
  static BiosphereApi.TickTimes detail = new BiosphereApi.TickTimes(0, 0, 0, 0, 0, 0);
  static boolean measuring;
  static int rr;

  private static void tick(MinecraftServer server) {
    long started = System.nanoTime();
    measuring = true;
    long[] last = server.getTickTimesNanos();
    int i = Math.floorMod(server.getTickCount() - 1, last.length);
    var budget =
        new TickBudget(started - Math.min(externalNanos, 1_000_000_000L), last[i] >= 45_000_000L);
    var all = server.getAllLevels();
    for (var l : all) {
      var e = LEVELS.get(l);
      if (e != null)
        try {
          e.begin(budget);
        } catch (RuntimeException bad) {
          e.suspend(bad);
        }
    }
    long prelude = System.nanoTime() - started;
    var active = new ArrayList<Ecosystem>(LEVELS.size());
    for (var e : LEVELS.values()) if (e.level.getServer() == server && e.active()) active.add(e);
    if (!budget.paused && !active.isEmpty()) {
      for (int n = 0; n < active.size() && budget.time(); n++) {
        var e = active.get(Math.floorMod(rr + n, active.size()));
        try {
          e.work(budget);
        } catch (RuntimeException bad) {
          e.suspend(bad);
        }
      }
      rr++;
    }
    lastCost = System.nanoTime() - started + externalNanos;
    detail =
        new BiosphereApi.TickTimes(
            externalNanos,
            prelude,
            budget.networkNs,
            budget.sectionNs,
            budget.habitatNs,
            Math.max(
                0,
                lastCost
                    - externalNanos
                    - prelude
                    - budget.networkNs
                    - budget.sectionNs
                    - budget.habitatNs));
    externalNanos = 0;
    measuring = false;
  }

  static final class TickBudget implements java.util.function.BooleanSupplier {
    final long start;
    final boolean paused;
    int pops, writes, sections, columns;
    long networkBytes, networkNs, sectionNs, habitatNs;

    TickBudget(long start, boolean paused) {
      this.start = start;
      this.paused = paused;
    }

    boolean time() {
      return !paused && System.nanoTime() - start < 475_000;
    }

    @Override
    public boolean getAsBoolean() {
      return time();
    }

    boolean fits(long estimated) {
      return time() && System.nanoTime() - start + estimated < 1_000_000L;
    }

    boolean pop() {
      return pops < 256 && time();
    }
  }
}
