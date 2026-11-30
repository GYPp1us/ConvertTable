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
    private static final int[] TINT = {0xffbb67,0xc39afa,0x64e4e2,0xbeaae6,0xd8f7dd};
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
        level.sendParticles(new DustParticleOptions(TINT[kind],.53F),x+.065,y-.13,z-.07,3,.045,.02,.045,.008);
        var chip = switch(kind) {
            case 0 -> PixelParticles.EMBER;
            case 1 -> PixelParticles.PHASE;
            case 2 -> PixelParticles.SOUL;
            default -> PixelParticles.GEODE;
        };
        // A low taper points from the table's centre into the southwest product socket, below its floating item.
        level.sendParticles(chip,x+.32,y-.18,z-.19,0,-.017,.004,.015,1);
        level.sendParticles(chip,x+.19,y-.18,z-.32,0,-.015,.004,.017,1);
        level.sendParticles(chip,x+.14,y-.15,z-.14,0,-.008,.003,.008,1);
        if (kind!=4)
            level.playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.28F,.68F+kind*.19F);
    }
}
