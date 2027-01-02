package com.conval.converttable.biosphere.engine.mixin;

import com.conval.converttable.biosphere.engine.EngineModule;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class EngineNaturalGrowthMixin {
  @WrapOperation(method = "randomTick", at = @At(value = "INVOKE", target =
      "Lnet/minecraft/world/level/block/Block;randomTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
  private void biosphere$naturalGrowth(Block block, BlockState state, ServerLevel level,
      BlockPos pos, RandomSource random, Operation<Void> next) {
    if (block instanceof SaplingBlock)
      EngineModule.naturalGrowth(level, pos, state, () -> next.call(block, state, level, pos, random));
    else next.call(block, state, level, pos, random);
  }
}
