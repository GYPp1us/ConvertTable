package com.conval.converttable.biosphere.engine.mixin;

import com.conval.converttable.biosphere.engine.EngineModule;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class EnginePlacementMixin {
  @Inject(method = "placeBlock", at = @At("RETURN"))
  private void biosphere$actualPlacement(
      BlockPlaceContext c, BlockState state, CallbackInfoReturnable<Boolean> r) {
    if (r.getReturnValueZ() && c.getPlayer() instanceof ServerPlayer p)
      EngineModule.placed(p, c.getClickedPos(), state);
  }
}
