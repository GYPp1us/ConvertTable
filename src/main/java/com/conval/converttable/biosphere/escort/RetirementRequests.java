package com.conval.converttable.biosphere.escort;

import com.example.converttable.ConvertTable;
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

/** Keeps in-flight engine operations stable across reconnects, not copies of core inventories. */
final class RetirementRequests extends SavedData {
    record Request(UUID operation, BlockPos root) {
        static final Codec<Request> CODEC =
                RecordCodecBuilder.create(
                        i ->
                                i.group(
                                                UUIDUtil.CODEC
                                                        .fieldOf("operation")
                                                        .forGetter(Request::operation),
                                                BlockPos.CODEC
                                                        .fieldOf("root")
                                                        .forGetter(Request::root))
                                        .apply(i, Request::new));
    }

    static final SavedDataType<RetirementRequests> TYPE =
            new SavedDataType<>(
                    ConvertTable.id("snow_altar_retire"),
                    () -> new RetirementRequests(Map.of()),
                    Codec.unboundedMap(UUIDUtil.STRING_CODEC, Request.CODEC)
                            .xmap(RetirementRequests::new, v -> v.requests),
                    null);
    final Map<UUID, Request> requests;

    private RetirementRequests(Map<UUID, Request> data) {
        requests = new HashMap<>(data);
    }

    static RetirementRequests of(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(TYPE);
    }

    Request acquire(UUID actor, BlockPos p) {
        var old = requests.get(actor);
        if (old != null) return old.root.equals(p) ? old : null;
        var next = new Request(UUID.randomUUID(), p.immutable());
        requests.put(actor, next);
        setDirty();
        return next;
    }

    void finish(UUID actor) {
        if (requests.remove(actor) != null) setDirty();
    }
}
