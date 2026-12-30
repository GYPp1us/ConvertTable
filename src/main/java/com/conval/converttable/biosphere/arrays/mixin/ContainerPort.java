package com.conval.converttable.biosphere.arrays.mixin;

import com.conval.converttable.biosphere.arrays.StoneEntity;
import com.example.converttable.ContainerLinks;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ContainerLinks.class, remap = false)
abstract class ContainerPort {
  @Inject(
      method =
          "resolve(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lcom/example/converttable/ContainerLinks$Entry;",
      at = @At("HEAD"),
      cancellable = true)
  private static void array$notStorage(
      Level level, BlockPos pos, Direction side, CallbackInfoReturnable<ContainerLinks.Entry> out) {
    if (level != null && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof StoneEntity)
      out.setReturnValue(null);
  }
}
