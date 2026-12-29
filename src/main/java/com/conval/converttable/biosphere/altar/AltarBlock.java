package com.conval.converttable.biosphere.altar;

import com.conval.converttable.biosphere.registry.FrostBlock;
import com.conval.converttable.biosphere.registry.FrostRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class AltarBlock extends FrostBlock.Altar implements EntityBlock {
    public AltarBlock(Properties p) {
        super(p);
    }

    @Override
    public AltarEntity newBlockEntity(BlockPos pos, BlockState s) {
        return new AltarEntity(pos, s);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level l, BlockState s, BlockEntityType<T> type) {
        if (l.isClientSide() || type != AltarBindings.ENTITY) return null;
        return (level, pos, state, be) -> ((AltarEntity) be).tick((ServerLevel) level);
    }

    @Override
    protected InteractionResult useItemOn(
            ItemStack held,
            BlockState s,
            Level l,
            BlockPos pos,
            Player p,
            InteractionHand hand,
            BlockHitResult hit) {
        if (l.isClientSide()) return InteractionResult.SUCCESS;
        if (!(p instanceof ServerPlayer sp) || !(l.getBlockEntity(pos) instanceof AltarEntity a))
            return InteractionResult.FAIL;
        if (!AltarAccess.mayAct(sp, (ServerLevel) l, pos)) {
            sp.sendOverlayMessage(AltarAccess.text("denied"));
            return InteractionResult.FAIL;
        }
        if (held.is(Items.WATER_BUCKET)) a.water(sp, hand);
        else if (held.is(FrostRegistry.WAND)) a.evoke(sp, hand, a.inputRevision());
        else if (held.isEmpty() && p.getOffhandItem().is(FrostRegistry.WAND))
            a.evoke(sp, InteractionHand.OFF_HAND, a.inputRevision());
        else sp.openMenu(a);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState s, Level l, BlockPos pos, Player player, BlockHitResult hit) {
        return useItemOn(ItemStack.EMPTY, s, l, pos, player, InteractionHand.MAIN_HAND, hit);
    }
}
