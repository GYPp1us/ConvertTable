package com.example.converttable;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** All succession takes place in loaded, real blocks around the marked soil. */
final class FrostGarden {
    private FrostGarden() {}

    record Climate(boolean warm, boolean wet, boolean sky) {}

    static Climate climate(ServerLevel level, BlockPos center) {
        boolean warm = false;
        boolean wet = false;
        for (var sample : BlockPos.betweenClosed(center.offset(-3, -1, -3), center.offset(3, 1, 3))) {
            if (!level.hasChunkAt(sample)) continue;
            BlockState state = level.getBlockState(sample);
            warm |= state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.LANTERN)
                || state.is(Blocks.FIRE) || (state.is(Blocks.CAMPFIRE) && state.getValue(BlockStateProperties.LIT));
            wet |= state.getFluidState().is(FluidTags.WATER) || state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)
                || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE);
            if (warm && wet) break;
        }
        // Heightmaps update as soon as a roof is placed; pending light propagation must not advance a season.
        var surface = center.above();
        if (level.getBlockState(surface).is(Blocks.SNOW)) surface = surface.above();
        boolean open = level.getHeight(Heightmap.Types.WORLD_SURFACE, center.getX(), center.getZ()) <= surface.getY();
        return new Climate(warm, wet, open);
    }

    private static boolean earth(BlockState state) {
        return state.is(Blocks.GRAVEL) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
            || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.ROOTED_DIRT);
    }

    private static boolean room(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        var state = level.getBlockState(pos);
        return state.isAir() || state.is(Blocks.SNOW);
    }

    static BlockPos plant(ServerLevel level, BlockPos center, ServerPlayer gardener, boolean shrub, BlockPos previous) {
        // Two cardinal rings keep the canopy away from the light shaft over the core.
        for (int distance : new int[]{2, 3}) for (Direction direction : Direction.Plane.HORIZONTAL) {
            var soil = center.relative(direction, distance);
            var plant = soil.above();
            if (!room(level, plant) || !earth(level.getBlockState(soil)) || plant.equals(previous)
                    || !level.mayInteract(gardener, plant) || !level.mayInteract(gardener, soil)) continue;
            if (!shrub && !clearCanopy(level, plant, gardener)) continue;
            level.setBlockAndUpdate(soil, Blocks.PODZOL.defaultBlockState());
            level.setBlockAndUpdate(plant, (shrub ? Blocks.SWEET_BERRY_BUSH : Blocks.SPRUCE_SAPLING).defaultBlockState());
            return plant;
        }
        return null;
    }

    static boolean bush(ServerLevel level, BlockPos pos) {
        return pos != null && level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.SWEET_BERRY_BUSH);
    }

    static boolean sapling(ServerLevel level, BlockPos pos) {
        return pos != null && level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.SPRUCE_SAPLING);
    }

    static boolean grove(ServerLevel level, BlockPos pos) {
        if (pos == null || !level.hasChunkAt(pos) || !level.getBlockState(pos).is(Blocks.SPRUCE_LOG)) return false;
        // Also recognizes the taller, naturally generated vanilla spruce if it grows first.
        for (int y = 1; y <= 12; y++) {
            var stem = pos.above(y);
            if (level.getBlockState(stem).is(Blocks.SPRUCE_LEAVES)) return true;
            if (!level.getBlockState(stem).is(Blocks.SPRUCE_LOG)) break;
            for (Direction face : Direction.Plane.HORIZONTAL) {
                var branch = stem.relative(face);
                if (level.hasChunkAt(branch) && level.getBlockState(branch).is(Blocks.SPRUCE_LEAVES)) return true;
            }
        }
        return false;
    }

    private static List<BlockPos> branches(BlockPos stem) {
        List<BlockPos> leaves = new ArrayList<>(14);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x != 0 || z != 0) leaves.add(stem.offset(x, 1, z));
        }
        for (Direction face : Direction.Plane.HORIZONTAL) leaves.add(stem.above(2).relative(face));
        leaves.add(stem.above(3));
        return leaves;
    }

    private static boolean clearCanopy(ServerLevel level, BlockPos stem, ServerPlayer gardener) {
        var cells = branches(stem);
        cells.add(stem.above());
        cells.add(stem.above(2));
        return cells.stream().allMatch(p -> room(level, p) && (gardener == null || level.mayInteract(gardener, p)));
    }

    static boolean growTree(ServerLevel level, BlockPos stem) {
        if (!sapling(level, stem) || !clearCanopy(level, stem, null)) return false;
        for (int y = 0; y <= 2; y++) level.setBlockAndUpdate(stem.above(y), Blocks.SPRUCE_LOG.defaultBlockState());
        for (var branch : branches(stem)) {
            int distance = Math.max(1, Math.abs(branch.getX() - stem.getX()) + Math.abs(branch.getZ() - stem.getZ()));
            level.setBlockAndUpdate(branch, Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, distance));
        }
        if (room(level, stem.above(4))) level.setBlockAndUpdate(stem.above(4), Blocks.SNOW.defaultBlockState());
        return true;
    }

    static boolean wildlife(ServerLevel level, BlockPos center) {
        var shelter = Vec3.atCenterOf(center.above());
        var visitors = level.getEntitiesOfClass(Animal.class, new AABB(center).inflate(12, 4, 12),
            animal -> animal.isAlive() && (animal.getType() == EntityTypes.RABBIT || animal.getType() == EntityTypes.FOX
                || animal.getType() == EntityTypes.GOAT));
        boolean close = false;
        for (var visitor : visitors) {
            if (visitor.distanceToSqr(shelter) <= 36) {
                close = true;
                if (visitor.getHealth() < visitor.getMaxHealth()) {
                    visitor.heal(1F);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, visitor.getX(), visitor.getY() + .6,
                        visitor.getZ(), 3, .18, .12, .18, .01);
                }
            } else if (visitor.getTarget() == null && !visitor.isLeashed() && visitor.getNavigation().isDone()) {
                visitor.getNavigation().moveTo(shelter.x, shelter.y, shelter.z, .9);
            }
        }
        return close;
    }

    /** Look only in loaded chunks touching the six-block shelter around the bitten rabbit. */
    static boolean allowDamage(LivingEntity rabbit, DamageSource damage, float amount) {
        if (rabbit.getType() != EntityTypes.RABBIT || !damage.is(DamageTypes.MOB_ATTACK)
                || !(damage.getDirectEntity() instanceof Fox fox) || damage.getEntity() != fox
                || !(rabbit.level() instanceof ServerLevel level)) return true;
        var pos = rabbit.blockPosition();
        for (int x = (pos.getX() - 6) >> 4; x <= (pos.getX() + 6) >> 4; x++) {
            for (int z = (pos.getZ() - 6) >> 4; z <= (pos.getZ() + 6) >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var block : chunk.getBlockEntities().values()) {
                    if (!(block instanceof FrostHabitatBlockEntity plot) || plot.stage() != FrostHabitatBlockEntity.REFUGE) continue;
                    var center = Vec3.atCenterOf(plot.getBlockPos().above());
                    if (rabbit.distanceToSqr(center) > 36 || fox.distanceToSqr(center) > 36
                            || !bush(level, plot.bushPosition()) || !grove(level, plot.treePosition())) continue;
                    var weather = climate(level, plot.getBlockPos());
                    if (weather.warm() && weather.wet() && weather.sky()) {
                        if (fox.getTarget() == rabbit) fox.setTarget(null);
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Seed a single free, outward-facing mother-rock face. The ordinary crystal network measures it as a real bud. */
    static BlockPos nourish(ServerLevel level, BlockPos center) {
        for (var mother : BlockPos.betweenClosed(center.offset(-3, -1, -3), center.offset(3, 1, 3))) {
            if (!level.hasChunkAt(mother) || !level.getBlockState(mother).is(Blocks.BUDDING_AMETHYST)) continue;
            for (Direction face : Direction.values()) {
                var bud = mother.relative(face);
                if (!level.hasChunkAt(bud) || !level.isInWorldBounds(bud) || !level.getWorldBorder().isWithinBounds(bud)) continue;
                var old = level.getBlockState(bud);
                if (!BuddingAmethystBlock.canClusterGrowAtState(old)) continue;
                var state = Blocks.SMALL_AMETHYST_BUD.defaultBlockState().setValue(AmethystClusterBlock.FACING, face)
                    .setValue(AmethystClusterBlock.WATERLOGGED, old.getFluidState().is(FluidTags.WATER));
                if (level.setBlockAndUpdate(bud, state)) return bud.immutable();
            }
        }
        return null;
    }
}
