package com.conval.converttable.biosphere.escort;

import com.conval.converttable.biosphere.registry.KeyCatalog;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** World-wide reservations survive *unloaded* entities and disconnects. Never tickets a chunk. */
public final class EscortLedger extends SavedData {
    public record Bond(UUID spirit, String dimension, BlockPos last, boolean settled) {
        static final Codec<Bond> CODEC =
                RecordCodecBuilder.create(
                        i ->
                                i.group(
                                                UUIDUtil.CODEC
                                                                .fieldOf("spirit")
                                                                .forGetter(Bond::spirit),
                                                        Codec.STRING
                                                                .fieldOf("dimension")
                                                                .forGetter(Bond::dimension),
                                                BlockPos.CODEC
                                                                .fieldOf("last")
                                                                .forGetter(Bond::last),
                                                        Codec.BOOL
                                                                .fieldOf("settled")
                                                                .forGetter(Bond::settled))
                                        .apply(i, Bond::new));
    }

    private static final SavedDataType<EscortLedger> TYPE =
            new SavedDataType<>(
                    KeyCatalog.ADVENTUS_FAEDA.id(),
                    () -> new EscortLedger(Map.of()),
                    Codec.unboundedMap(UUIDUtil.STRING_CODEC, Bond.CODEC)
                            .xmap(EscortLedger::new, e -> e.bonds),
                    null);
    private final Map<UUID, Bond> bonds;

    private EscortLedger(Map<UUID, Bond> data) {
        bonds = new HashMap<>(data);
    }

    public static EscortLedger of(ServerLevel l) {
        return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Bond active(UUID owner) {
        var b = bonds.get(owner);
        return b == null || b.settled ? null : b;
    }

    public boolean spawn(ServerLevel l, EscortSpirit e, UUID actor) {
        if (active(actor) != null) return false;
        var old = bonds.get(actor);
        bonds.put(
                actor,
                new Bond(
                        e.getUUID(),
                        l.dimension().identifier().toString(),
                        e.blockPosition(),
                        false));
        setDirty();
        if (l.addFreshEntity(e)) return true;
        if (old == null) bonds.remove(actor);
        else bonds.put(actor, old);
        setDirty();
        return false;
    }

    boolean observe(ServerLevel l, EscortSpirit s, UUID actor) {
        var b = bonds.get(actor);
        var p = s.blockPosition();
        if (b != null && (!b.spirit.equals(s.getUUID()) || b.settled)) return false;
        if (b == null
                || !b.dimension.equals(l.dimension().identifier().toString())
                || b.last.distSqr(p) >= 64) {
            bonds.put(
                    actor, new Bond(s.getUUID(), l.dimension().identifier().toString(), p, false));
            setDirty();
        }
        return true;
    }

    void settle(ServerLevel l, EscortSpirit s) {
        var b = active(s.owner());
        if (b == null || !b.spirit.equals(s.getUUID()))
            throw new IllegalStateException("Escort ownership changed while settling");
        bonds.put(
                s.owner(),
                new Bond(
                        s.getUUID(),
                        l.dimension().identifier().toString(),
                        s.blockPosition(),
                        true));
        setDirty();
        s.discard();
    }
}
