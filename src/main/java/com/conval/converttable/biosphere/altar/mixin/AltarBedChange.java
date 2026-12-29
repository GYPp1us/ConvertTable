package com.conval.converttable.biosphere.altar.mixin;

import com.conval.converttable.biosphere.altar.AltarBindings;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replacing a used bed in *one* tick must not mint its frost back (pistons, commands and other mods
 * too).
 */
@Mixin(LevelChunk.class)
abstract class AltarBedChange {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void altar$lostDiorite(
            BlockPos pos, BlockState next, int flags, CallbackInfoReturnable<BlockState> cb) {
        var old = cb.getReturnValue();
        if (old == null || !old.is(Blocks.DIORITE) || next.is(Blocks.DIORITE)) return;
        var level = ((LevelChunk) (Object) this).getLevel();
        if (level instanceof ServerLevel l) AltarBindings.lostDiorite(l, pos);
    }
}
