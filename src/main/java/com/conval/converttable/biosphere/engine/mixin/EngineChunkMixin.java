package com.conval.converttable.biosphere.engine.mixin;

import com.conval.converttable.biosphere.engine.EngineModule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class EngineChunkMixin {
  @Inject(method = "setBlockState", at = @At("RETURN"))
  private void biosphere$onEdit(
      BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> result) {
    var old = result.getReturnValue();
    if (old != null) EngineModule.changed(((LevelChunk) (Object) this).getLevel(), pos, old, state);
  }
}
