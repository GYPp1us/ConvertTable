package com.conval.converttable.biosphere.altar;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;

import java.util.UUID;

/**
 * Original physical output is remembered even after pickup; a receipt never mints a replacement.
 */
public record RitualReceipt(
        UUID operation, UUID actor, long inputRevision, String rite, String product, UUID entity) {
    static final Codec<RitualReceipt> CODEC =
            RecordCodecBuilder.create(
                    i ->
                            i.group(
                                            UUIDUtil.CODEC
                                                            .fieldOf("operation")
                                                            .forGetter(RitualReceipt::operation),
                                                    UUIDUtil.CODEC
                                                            .fieldOf("actor")
                                                            .forGetter(RitualReceipt::actor),
                                            Codec.LONG
                                                            .fieldOf("revision")
                                                            .forGetter(
                                                                    RitualReceipt::inputRevision),
                                                    Codec.STRING
                                                            .fieldOf("rite")
                                                            .forGetter(RitualReceipt::rite),
                                            Codec.STRING
                                                            .fieldOf("product")
                                                            .forGetter(RitualReceipt::product),
                                                    UUIDUtil.CODEC
                                                            .fieldOf("entity")
                                                            .forGetter(RitualReceipt::entity))
                                    .apply(i, RitualReceipt::new));
}
