package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.core.mixin.CatalogBands;
import com.conval.converttable.biosphere.engine.*;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;

public final class ArmillaryState {
  public enum Pose {
    IDLE,
    EXPANDING,
    STABLE,
    WITHERING
  }

  public enum Hue {
    COLD,
    TEMPERATE,
    HOT
  }

  public record Appearance(Pose pose, Hue hue) {
    public String resource() {
      return pose == Pose.EXPANDING
          ? "expanding_" + hue.name().toLowerCase(Locale.ROOT)
          : pose.name().toLowerCase(Locale.ROOT);
    }

    double speed() {
      return switch (pose) {
        case IDLE -> 0;
        case EXPANDING -> .78;
        case STABLE -> .18;
        case WITHERING -> .025;
      };
    }
  }

  public static Pose pose(String phase, boolean advancing) {
    return switch (phase) {
      case "DORMANT" -> Pose.WITHERING;
      case "SUSPENDED", "RETIRED" -> Pose.IDLE;
      case "SPROUTING" -> Pose.EXPANDING;
      case "HEALTHY", "STRAINED" -> advancing ? Pose.EXPANDING : Pose.STABLE;
      default -> Pose.IDLE;
    };
  }

  public record Motion(long tick, double angle, double before, double after) {
    static final int RAMP = 24;

    public double speedAt(double t) {
      double u = Math.clamp((t - tick) / RAMP, 0, 1);
      return before + (after - before) * u * u * (3 - 2 * u);
    }

    public double angleAt(double t) {
      double dt = Math.max(0, t - tick), u = Math.min(1, dt / RAMP);
      return angle
          + before * (u * RAMP)
          + (after - before) * RAMP * (u * u * u - .5 * u * u * u * u)
          + after * Math.max(0, dt - RAMP);
    }

    public Motion to(long now, double speed) {
      return new Motion(now, angleAt(now) % 360, speedAt(now), speed);
    }
  }

  public record Signal(
      String dimension, BlockPos pos, UUID core, Appearance style, Motion motion, long sampleTick)
      implements CustomPacketPayload {
    public static final Type<Signal> TYPE = new Type<>(ConvertTable.id("armillary_pose"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Signal> CODEC =
        new StreamCodec<>() {
          public void encode(RegistryFriendlyByteBuf b, Signal p) {
            b.writeUtf(p.dimension, 192);
            b.writeBlockPos(p.pos);
            b.writeUUID(p.core);
            b.writeEnum(p.style.pose);
            b.writeEnum(p.style.hue);
            b.writeLong(p.motion.tick);
            b.writeDouble(p.motion.angle);
            b.writeDouble(p.motion.before);
            b.writeDouble(p.motion.after);
            b.writeLong(p.sampleTick);
          }

          public Signal decode(RegistryFriendlyByteBuf b) {
            return new Signal(
                b.readUtf(192),
                b.readBlockPos(),
                b.readUUID(),
                new Appearance(b.readEnum(Pose.class), b.readEnum(Hue.class)),
                new Motion(b.readLong(), b.readDouble(), b.readDouble(), b.readDouble()),
                b.readLong());
          }
        };

    public Type<Signal> type() {
      return TYPE;
    }
  }

  private static final class Tracked {
    Appearance current = new Appearance(Pose.IDLE, Hue.TEMPERATE);
    Motion motion = new Motion(0, 0, 0, 0);
    Set<UUID> viewers = Set.of();
    long commits = -1;
    long lastAdvance = Long.MIN_VALUE;
  }

  private static final Map<ServerLevel, Map<CoreEntity, Tracked>> LEVELS = new IdentityHashMap<>();

  static void register() {
    ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(
        (be, l) -> {
          if (be instanceof CoreEntity c)
            LEVELS.computeIfAbsent(l, x -> new IdentityHashMap<>()).put(c, new Tracked());
        });
    ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register(
        (be, l) -> {
          var t = LEVELS.get(l);
          if (t != null) {
            t.remove(be);
            if (t.isEmpty()) LEVELS.remove(l);
          }
        });
    ServerLifecycleEvents.SERVER_STOPPED.register(server -> LEVELS.clear());
    ServerTickEvents.END_LEVEL_TICK.register(
        l -> {
          var data = LEVELS.get(l);
          if (data == null) return;
          long now = l.getGameTime();
          for (var entry : data.entrySet()) {
            var c = entry.getKey();
            if (c.coreId() == null
                || c.isRemoved()
                || Math.floorMod(now + c.getBlockPos().asLong(), 10L) != 0) continue;
            var t = entry.getValue();
            var viewers = PlayerLookup.tracking(c);
            if (viewers.isEmpty()) {
              t.viewers = Set.of();
              t.commits = -1;
              t.lastAdvance = Long.MIN_VALUE;
              continue;
            }
            var snapshot = BiosphereApi.inspect(l, c.coreId());
            var style = new Appearance(Pose.IDLE, Hue.TEMPERATE);
            if (snapshot.isPresent()) {
              var s = snapshot.get();
              if (t.commits >= 0 && s.frontierCommits() > t.commits) t.lastAdvance = now;
              // A 3s grace bridges budgeted wave slices; a frozen front is stationary immediately.
              boolean advance =
                  t.lastAdvance != Long.MIN_VALUE
                      && now - t.lastAdvance <= 60
                      && !s.appliedStones().containsValue(BiosphereApi.Stone.FROZEN);
              t.commits = s.frontierCommits();
              var book = BiosphereApi.catalog(l);
              var member = book.biomes().get(s.target());
              Hue hue = Hue.TEMPERATE;
              if (member != null) {
                var band =
                    ((CatalogBands) (Object) book)
                        .climates()
                        .get(member.family())
                        .bands()
                        .getFirst();
                hue =
                    switch (band) {
                      case "hot" -> Hue.HOT;
                      case "cold" -> Hue.COLD;
                      default -> Hue.TEMPERATE;
                    };
              }
              style = new Appearance(pose(s.phase(), advance), hue);
            }
            boolean changed = !style.equals(t.current);
            if (changed) {
              t.motion = t.motion.to(now, style.speed());
              t.current = style;
            }
            var signal =
                new Signal(
                    l.dimension().identifier().toString(),
                    c.getBlockPos(),
                    c.coreId(),
                    style,
                    t.motion,
                    now);
            Set<UUID> next = new HashSet<>();
            for (var p : viewers) {
              if (ServerPlayNetworking.canSend(p, Signal.TYPE)) {
                next.add(p.getUUID());
                if (changed || !t.viewers.contains(p.getUUID()))
                  ServerPlayNetworking.send(p, signal);
              }
            }
            t.viewers = next;
          }
        });
  }

  private ArmillaryState() {}
}
