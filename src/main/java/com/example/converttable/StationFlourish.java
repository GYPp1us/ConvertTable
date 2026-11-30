package com.example.converttable;

import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A delivery accent is emitted once after the inventory transaction has succeeded. */
final class StationFlourish {
    private static final WeakHashMap<BlockEntity, Long> last = new WeakHashMap<>();
    private static final DustParticleOptions OUTLET_GLINT = new DustParticleOptions(0xffecc1,.59F);
    static void delivery(ServerLevel level, BlockPos pos, int kind) {
        if (!level.hasNearbyAlivePlayer(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,32)) return;
        BlockEntity station = level.getBlockEntity(pos);
        long now = level.getGameTime();
        if (station == null || now-last.getOrDefault(station,now-20)<20) return;
        last.put(station, now);
        double x=pos.getX()+.245, y=pos.getY()+(kind==4?.79:1.29), z=pos.getZ()+.755;
        var core = switch(kind) {
            case 0 -> ParticleTypes.SMALL_FLAME;
            case 1 -> ParticleTypes.REVERSE_PORTAL;
            case 2 -> ParticleTypes.SCULK_SOUL;
            default -> ParticleTypes.END_ROD;
        };
        level.sendParticles(core,x,y,z,3,.09,.045,.09,.018);
        var chip = switch(kind) {
            case 0 -> PixelParticles.EMBER;
            case 1 -> PixelParticles.PHASE;
            case 2 -> PixelParticles.SOUL;
            default -> PixelParticles.GEODE;
        };
        // Three grains travel along the outlet track. Its single ivory endpoint sits below the item's outside edge.
        level.sendParticles(chip,x+.30,y-.18,z-.30,0,-.018,.003,.018,1);
        level.sendParticles(chip,x+.19,y-.17,z-.19,0,-.012,.004,.012,1);
        level.sendParticles(chip,x+.08,y-.16,z-.08,0,-.006,.003,.006,1);
        level.sendParticles(OUTLET_GLINT,x-.065,y-.14,z+.085,0,-.004,.007,.006,1);
        if (kind!=4)
            level.playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.28F,.68F+kind*.19F);
    }
}
