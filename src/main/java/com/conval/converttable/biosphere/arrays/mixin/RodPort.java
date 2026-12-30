package com.conval.converttable.biosphere.arrays.mixin;

import com.conval.converttable.biosphere.arrays.HarvestEntity;
import com.example.converttable.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Extend the existing rod, including storage-first binding. There is no second rod or protocol. */
@Mixin(value = ConnectionRod.class, remap = false)
abstract class RodPort {
  @Inject(method = "links", at = @At("HEAD"), cancellable = true)
  private static void array$port(BlockEntity entity, CallbackInfoReturnable<ContainerLinks> out) {
    if (entity instanceof HarvestEntity h) out.setReturnValue(h.outputLinks());
  }

  @Inject(method = "click", at = @At("HEAD"), cancellable = true)
  private static void array$role(
      Player p,
      Level l,
      InteractionHand hand,
      BlockPos pos,
      Direction face,
      boolean input,
      CallbackInfoReturnable<InteractionResult> out) {
    var stack = p.getItemInHand(hand);
    if (!stack.is(ConnectionRod.ITEM) || l.isClientSide() || !l.hasChunkAt(pos)) return;
    var here = l.getBlockEntity(pos);
    var key = input ? "RodInput" : "RodOutput";
    var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    HarvestEntity first = null;
    BlockPos firstPos = null;
    if (l.dimension().identifier().toString().equals(data.getStringOr(key + "Dimension", ""))) {
      var at = BlockPos.of(data.getLongOr(key + "Pos", pos.asLong()));
      firstPos = at;
      if (l.hasChunkAt(at) && l.getBlockEntity(at) instanceof HarvestEntity h) first = h;
    }
    var machine = here instanceof HarvestEntity h ? h : first;
    if (machine == null) return;
    // The original click validates reach at the clicked position. A stored first endpoint may
    // be up to the rod's own 16-block range away; ownership and permission still apply.
    if (!(p instanceof net.minecraft.server.level.ServerPlayer sp)
        || machine.installer() == null
        || !machine.installer().equals(p.getUUID())
        || !com.conval.converttable.biosphere.arrays.ArrayModule.mayLink(
            sp, machine, pos, firstPos)) {
      p.sendOverlayMessage(
          net.minecraft.network.chat.Component.translatable("arrays.convert_table.denied"));
      out.setReturnValue(InteractionResult.FAIL);
      return;
    }
    if (input) {
      p.sendOverlayMessage(
          net.minecraft.network.chat.Component.translatable(
              "item.convert_table.connection_rod.output_only"));
      out.setReturnValue(InteractionResult.FAIL);
    }
  }
}
