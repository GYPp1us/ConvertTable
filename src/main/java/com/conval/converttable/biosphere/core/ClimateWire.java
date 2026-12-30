package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.*;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A menu receives its actual server's catalogue on open. Subsequent updates only carry the visible
 * fields. Inventory custody and item component synchronization stay with the vanilla container.
 */
public final class ClimateWire {
  private ClimateWire() {}

  public record Member(String item, String biome) {}

  public record Pool(String id, String terrain, List<Member> members) {
    public boolean accepts(String id) {
      return members.stream().anyMatch(m -> m.item.equals(id));
    }
  }

  public record Catalog(List<Pool> pools) {
    public static Catalog from(ClimateCatalog source) {
      return new Catalog(
          source.pools().entrySet().stream()
              .map(
                  e ->
                      new Pool(
                          e.getKey(),
                          e.getValue().terrain(),
                          e.getValue().members().stream()
                              .map(m -> new Member(m.key(), m.biome()))
                              .toList()))
              .toList());
    }

    public Pool pool(String id) {
      return pools.stream().filter(x -> x.id.equals(id)).findFirst().orElse(null);
    }

    private static final List<String> DEFAULT_ORDER = List.of("low", "high", "water", "cave");

    public List<String> terrains() {
      return pools.stream()
          .map(Pool::terrain)
          .distinct()
          .sorted(
              Comparator.<String>comparingInt(
                      x -> {
                        int i = DEFAULT_ORDER.indexOf(x);
                        return i < 0 ? Integer.MAX_VALUE : i;
                      })
                  .thenComparing(Comparator.naturalOrder()))
          .toList();
    }

    public String step(String current, boolean terrain, int dir) {
      Pool c = pool(current);
      if (c == null || Math.abs(dir) != 1) return current;
      if (terrain) {
        var t = terrains();
        String next = t.get(Math.floorMod(t.indexOf(c.terrain) + dir, t.size()));
        return pools.stream().filter(p -> p.terrain.equals(next)).findFirst().orElseThrow().id;
      }
      var options = pools.stream().filter(p -> p.terrain.equals(c.terrain)).toList();
      return options.get(Math.floorMod(options.indexOf(c) + dir, options.size())).id;
    }
  }

  public record View(
      long revision,
      String pool,
      String biome,
      String key,
      String phase,
      String seal,
      String reason,
      int outer,
      int middle,
      int inner,
      int stones,
      boolean writable,
      String feedback) {
    public static View unavailable(String reason) {
      return new View(-1, "", "", "", "SUSPENDED", "UNKNOWN", reason, 0, 0, 0, 0, false, "");
    }

    static View from(BiosphereApi.Snapshot s, boolean write, String feedback) {
      int stones = 0;
      for (var v : s.appliedStones().values())
        stones |=
            switch (v) {
              case LUX -> 1;
              case SLOW -> 2;
              case FROZEN -> 2 | 16;
              case WARD -> 4;
              case HARVESTER -> 8;
              case OFF -> 0;
            };
      var d = s.distances();
      return new View(
          s.revision(),
          s.pool(),
          s.target(),
          s.key(),
          s.phase(),
          s.seal(),
          s.reason(),
          d.get(0),
          d.get(1),
          d.get(2),
          stones,
          write,
          feedback);
    }

    void write(RegistryFriendlyByteBuf b) {
      b.writeLong(revision);
      for (var s : List.of(pool, biome, key, phase, seal, reason)) b.writeUtf(s, 192);
      b.writeVarInt(outer);
      b.writeVarInt(middle);
      b.writeVarInt(inner);
      b.writeVarInt(stones);
      b.writeBoolean(writable);
      b.writeUtf(feedback, 96);
    }

    static View read(RegistryFriendlyByteBuf b) {
      return new View(
          b.readLong(),
          b.readUtf(192),
          b.readUtf(192),
          b.readUtf(192),
          b.readUtf(192),
          b.readUtf(192),
          b.readUtf(192),
          b.readVarInt(),
          b.readVarInt(),
          b.readVarInt(),
          b.readVarInt(),
          b.readBoolean(),
          b.readUtf(96));
    }
  }

  public record Opening(UUID nonce, UUID core, BlockPos pos, Catalog book, View view) {
    public static final StreamCodec<RegistryFriendlyByteBuf, Opening> CODEC =
        new StreamCodec<>() {
          public void encode(RegistryFriendlyByteBuf b, Opening p) {
            b.writeUUID(p.nonce);
            b.writeUUID(p.core);
            b.writeBlockPos(p.pos);
            b.writeVarInt(p.book.pools.size());
            for (var v : p.book.pools) {
              b.writeUtf(v.id, 192);
              b.writeUtf(v.terrain, 192);
              b.writeVarInt(v.members.size());
              for (var m : v.members) {
                b.writeUtf(m.item, 192);
                b.writeUtf(m.biome, 192);
              }
            }
            p.view.write(b);
          }

          public Opening decode(RegistryFriendlyByteBuf b) {
            UUID nonce = b.readUUID(), core = b.readUUID();
            var pos = b.readBlockPos();
            List<Pool> pools = new ArrayList<>();
            int n = bounded(b.readVarInt(), 1, 512);
            for (int i = 0; i < n; i++) {
              String id = b.readUtf(192), terrain = b.readUtf(192);
              List<Member> members = new ArrayList<>();
              int k = bounded(b.readVarInt(), 1, 256);
              for (int j = 0; j < k; j++) members.add(new Member(b.readUtf(192), b.readUtf(192)));
              pools.add(new Pool(id, terrain, List.copyOf(members)));
            }
            return new Opening(nonce, core, pos, new Catalog(List.copyOf(pools)), View.read(b));
          }
        };
  }

  private static int bounded(int n, int min, int max) {
    if (n < min || n > max)
      throw new IllegalArgumentException("Invalid climate catalogue length: " + n);
    return n;
  }

  public enum Action {
    SET_POOL,
    ENROLL
  }

  public record Request(
      int window,
      UUID nonce,
      int counter,
      long revision,
      Action action,
      String option,
      BlockPos bed)
      implements CustomPacketPayload {
    public static final Type<Request> TYPE = new Type<>(ConvertTable.id("climate_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
        new StreamCodec<>() {
          public void encode(RegistryFriendlyByteBuf b, Request p) {
            b.writeVarInt(p.window);
            b.writeUUID(p.nonce);
            b.writeVarInt(p.counter);
            b.writeLong(p.revision);
            b.writeEnum(p.action);
            b.writeUtf(p.option, 192);
            b.writeBlockPos(p.bed);
          }

          public Request decode(RegistryFriendlyByteBuf b) {
            return new Request(
                b.readVarInt(),
                b.readUUID(),
                b.readVarInt(),
                b.readLong(),
                b.readEnum(Action.class),
                b.readUtf(192),
                b.readBlockPos());
          }
        };

    public Type<Request> type() {
      return TYPE;
    }
  }

  public record Update(int window, UUID nonce, long serial, View view)
      implements CustomPacketPayload {
    public static final Type<Update> TYPE = new Type<>(ConvertTable.id("climate_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC =
        new StreamCodec<>() {
          public void encode(RegistryFriendlyByteBuf b, Update p) {
            b.writeVarInt(p.window);
            b.writeUUID(p.nonce);
            b.writeLong(p.serial);
            p.view.write(b);
          }

          public Update decode(RegistryFriendlyByteBuf b) {
            return new Update(b.readVarInt(), b.readUUID(), b.readLong(), View.read(b));
          }
        };

    public Type<Update> type() {
      return TYPE;
    }
  }
}
