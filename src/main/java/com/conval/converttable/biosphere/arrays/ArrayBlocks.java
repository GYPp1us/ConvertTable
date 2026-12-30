package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.registry.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class ArrayBlocks implements FrostContent {
  public void contribute(Factories f) {
    f.block(KeyCatalog.LUX_LIOSA, p -> new Plate(KeyCatalog.LUX_LIOSA, p));
    f.block(KeyCatalog.VALLUM_HERMA, p -> new Plate(KeyCatalog.VALLUM_HERMA, p));
    f.block(KeyCatalog.RECESSUS_FLOTA, Brake::new);
    f.block(KeyCatalog.VENATUS_VIDIMA, Harvester::new);
  }

  interface Device extends EntityBlock {
    default BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return state.is(FrostRegistry.HARVESTER)
          ? new HarvestEntity(pos, state)
          : new StoneEntity(pos, state);
    }

    default <T extends BlockEntity> BlockEntityTicker<T> getTicker(
        Level level, BlockState state, BlockEntityType<T> type) {
      if (level.isClientSide()
          || type != ArrayModule.STONE_ENTITY && type != ArrayModule.HARVEST_ENTITY) return null;
      return (l, p, s, be) -> ((StoneEntity) be).tick((ServerLevel) l);
    }
  }

  static void placed(Level l, BlockPos pos, LivingEntity user) {
    if (user instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof StoneEntity stone)
      stone.placed(p);
  }

  public static final class Plate extends FrostBlock.Toggle implements Device {
    Plate(KeyCatalog k, Properties p) {
      super(k, p);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
      return RenderShape.INVISIBLE;
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity by, ItemStack item) {
      super.setPlacedBy(l, pos, s, by, item);
      placed(l, pos, by);
    }

    @Override
    protected InteractionResult useWithoutItem(
        BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
      return ArrayModule.use(l, pos, p, false);
    }
  }

  public static final class Brake extends FrostBlock.BrakeStone implements Device {
    Brake(Properties p) {
      super(p);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
      return RenderShape.INVISIBLE;
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity by, ItemStack item) {
      super.setPlacedBy(l, pos, s, by, item);
      placed(l, pos, by);
    }

    @Override
    protected InteractionResult useWithoutItem(
        BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
      return ArrayModule.use(l, pos, p, true);
    }
  }

  public static final class Harvester extends FrostBlock.Harvester implements Device {
    Harvester(Properties p) {
      super(p);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
      return RenderShape.INVISIBLE;
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity by, ItemStack item) {
      super.setPlacedBy(l, pos, s, by, item);
      placed(l, pos, by);
    }

    @Override
    protected InteractionResult useWithoutItem(
        BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
      return ArrayModule.use(l, pos, p, false);
    }
  }
}
