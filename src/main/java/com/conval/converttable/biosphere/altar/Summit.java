package com.conval.converttable.biosphere.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** Reads the unmodified generator biome, never the final biome painted by a neighbouring core. */
public final class Summit {
    public enum State {
        NATURAL,
        SNOW,
        BOUND,
        WRONG_WORLD,
        ROOF,
        BELOW,
        CEILING,
        SNOW_SHORT,
        SHAPE,
        OFFER_WATER,
        CHARGING,
        PADS_PAUSED,
        SPOILED,
        UNLOADED
    }

    public record View(State state, int detail) {
        public boolean ready() {
            return state == State.NATURAL || state == State.SNOW || state == State.BOUND;
        }
    }

    static int minimum(int min, int max, int sea) {
        return Math.max(min + 8, Math.min(sea + 64, max - 12));
    }

    static boolean open(ServerLevel level, BlockPos pos) {
        return level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) <= pos.getY();
    }

    public static boolean cold(ServerLevel level, BlockPos pos) {
        var b = level.getUncachedBiome(pos.getX(), pos.getY(), pos.getZ()).value();
        return b.hasPrecipitation() && b.getBaseTemperature() < .15F;
    }

    static boolean snowy(ServerLevel level, BlockPos p) {
        var s = level.getBlockState(p);
        return (s.is(Blocks.SNOW_BLOCK)
                        || s.is(Blocks.ICE)
                        || s.is(Blocks.PACKED_ICE)
                        || s.is(Blocks.BLUE_ICE)
                        || s.is(Blocks.FROSTED_ICE)
                        || s.is(Blocks.SNOW) && s.canSurvive(level, p))
                && open(level, p.above());
    }

    static boolean regionLoaded(ServerLevel level, BlockPos p) {
        for (int x : new int[] {-3, 3})
            for (int z : new int[] {-3, 3}) if (!level.hasChunkAt(p.offset(x, 0, z))) return false;
        return true;
    }

    static BlockPos pad(BlockPos p, int i) {
        int k = i < 4 ? i : i + 1;
        return p.offset(k % 3 - 1, -1, k / 3 - 1);
    }

    static int padMask(ServerLevel l, BlockPos p, boolean exposed) {
        int mask = 0;
        for (int i = 0; i < 8; i++) {
            var q = pad(p, i);
            if (l.getBlockState(q).is(Blocks.DIORITE)
                    && (!exposed || l.isEmptyBlock(q.above()) && open(l, q.above())))
                mask |= 1 << i;
        }
        return mask;
    }

    static int apron(long cells) {
        // Seven by seven fits into one word. A component must meet all three conditions by itself.
        int best = 0;
        while (cells != 0) {
            long frontier = Long.lowestOneBit(cells), seen = 0;
            while (frontier != 0) {
                seen |= frontier;
                long west = (frontier & ~0x40810204081L) >>> 1;
                long east = (frontier & ~(0x40810204081L << 6)) << 1;
                frontier = ((frontier << 7) | (frontier >>> 7) | west | east) & cells & ~seen;
            }
            cells &= ~seen;
            int minX = 7, minZ = 7, maxX = -1, maxZ = -1, near = 9, size = Long.bitCount(seen);
            for (long bits = seen; bits != 0; bits &= bits - 1) {
                int i = Long.numberOfTrailingZeros(bits), x = i % 7, z = i / 7;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
                near = Math.min(near, Math.max(Math.abs(x - 3), Math.abs(z - 3)));
            }
            if (size >= 25 && maxX - minX >= 4 && maxZ - minZ >= 4 && near <= 1) return 25;
            best = Math.max(best, size);
        }
        return -best;
    }

    static View read(ServerLevel l, BlockPos p, AltarEntity a) {
        if (l.dimension() != Level.OVERWORLD) return new View(State.WRONG_WORLD, 0);
        if (!regionLoaded(l, p)) return new View(State.UNLOADED, 0);
        if (!open(l, p.above())) return new View(State.ROOF, 0);
        if (cold(l, p)) return new View(State.NATURAL, 0);
        int min = minimum(l.getMinY(), l.getMaxY() + 1, l.getSeaLevel());
        if (p.getY() < min) return new View(State.BELOW, min - p.getY());
        if (p.getY() >= l.getMaxY() + 1 - 2) return new View(State.CEILING, 0);
        long cells = 0;
        for (int z = -3; z <= 3; z++)
            for (int x = -3; x <= 3; x++)
                if ((x != 0 || z != 0) && snowy(l, p.offset(x, -1, z)))
                    cells |= 1L << ((z + 3) * 7 + x + 3);
        int result = apron(cells);
        if (result == 25) return new View(State.SNOW, 0);
        int raw = padMask(l, p, false), valid = padMask(l, p, true);
        if (a.primed() && (a.spoiled() || (a.chargedMask() & ~raw) != 0))
            return new View(State.SPOILED, 0);
        if (a.primed() && valid == 255)
            return a.chargedMask() == 255
                    ? new View(State.BOUND, 0)
                    : new View(State.CHARGING, Integer.bitCount(a.chargedMask()));
        if (a.primed()) return new View(State.PADS_PAUSED, 8 - Integer.bitCount(valid));
        if (valid == 255) return new View(State.OFFER_WATER, 0);
        return result <= -25 ? new View(State.SHAPE, 0) : new View(State.SNOW_SHORT, 25 + result);
    }

    private Summit() {}
}
