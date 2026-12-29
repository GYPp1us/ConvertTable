package com.conval.converttable.biosphere.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

public final class AltarAccess {
    public static Component text(String key, Object... args) {
        return Component.translatable("altar.convert_table." + key, args);
    }

    public static Component summit(Summit.View v) {
        return text("summit." + v.state().name().toLowerCase(Locale.ROOT), v.detail());
    }

    public static boolean mayAct(ServerPlayer p, ServerLevel l, BlockPos at) {
        return p.level() == l
                && !p.isSpectator()
                && p.isAlive()
                && p.mayBuild()
                && l.hasChunkAt(at)
                && l.isInWorldBounds(at)
                && l.getWorldBorder().isWithinBounds(at)
                && p.isWithinBlockInteractionRange(at, 0)
                && p.mayInteract(l, at);
    }

    private AltarAccess() {}
}
