package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.FrostBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class CoreBlock extends FrostBlock.Core implements EntityBlock {
  CoreBlock(Properties properties) {
    super(properties);
  }

  @Override
  public BlockEntity newBlockEntity(BlockPos p, BlockState s) {
    return new CoreEntity(p, s);
  }
}
