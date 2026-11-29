package com.example.converttable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Each occupied socket has its own outline so the sample never hides the controls below. */
final class StationSockets {
    static final VoxelShape BASE = Block.box(2, 0, 2, 14, 8, 14);
    private static final VoxelShape[] TABLE_SHAPES = shapes(false), PEDESTAL_SHAPES = shapes(true);

    private static VoxelShape[] shapes(boolean pedestal) {
        int top = pedestal ? 8 : 16;
        VoxelShape[] shapes = new VoxelShape[32];
        double[][] centers = {{3.75, 3.75}, {12.25, 3.75}, {3.75, 12.25}, {12.25, 12.25}, {8, 8}};
        for (int mask = 0; mask < shapes.length; mask++) {
            VoxelShape shape = pedestal ? BASE : Shapes.block();
            for (int i = 0; i < centers.length; i++) {
                if ((mask & (1 << i)) == 0) continue;
                double x = centers[i][0], z = centers[i][1];
                int low = i == 4 ? top + 6 : top, high = i == 4 ? top + 12 : top + 5;
                shape = Shapes.or(shape, Block.box(x - 2.3, low, z - 2.3, x + 2.3, high, z + 2.3));
            }
            shapes[mask] = shape;
        }
        return shapes;
    }

    static VoxelShape at(BlockGetter level, BlockPos pos, boolean pedestal) {
        var station = level.getBlockEntity(pos);
        int mask = 0;
        if (station instanceof ConversionTableBlockEntity t) {
            if (!t.getItem(0).isEmpty()) mask |= 1;
            if (!t.getItem(t.variantIndex() == 2 ? 3 : 1).isEmpty()) mask |= 2;
            if (!t.getItem(2).isEmpty()) mask |= 4;
            if (!t.getItem(4).isEmpty()) mask |= 8;
            var target = t.getLevel() != null && t.getLevel().isClientSide() ? t.worldView().target() : t.target;
            if (BuiltInRegistries.ITEM.getValue(target) != Items.AIR) mask |= 16;
        } else if (station instanceof CatalystPedestalBlockEntity p) {
            if (!p.getItem(0).isEmpty()) mask |= 1;
            if (!p.getItem(CatalystPedestalBlockEntity.SOURCE_SLOT).isEmpty()) mask |= 2;
            for (int i = 1; i <= CatalystPedestalBlockEntity.OUTPUT_LAST; i++) {
                if (!p.getItem(i).isEmpty()) { mask |= 4; break; }
            }
            if (p.selectedRecipe() != null) mask |= 16;
        }
        return (pedestal ? PEDESTAL_SHAPES : TABLE_SHAPES)[mask];
    }
}
