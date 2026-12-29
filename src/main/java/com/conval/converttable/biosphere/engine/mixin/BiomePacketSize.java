package com.conval.converttable.biosphere.engine.mixin;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
/** Same native size computation as the actual packet constructor, without serializing the packet twice. */
@Mixin(ClientboundChunksBiomesPacket.ChunkBiomeData.class)
public interface BiomePacketSize {
  @Invoker("calculateChunkSize") static int snowline$size(LevelChunk chunk){throw new AssertionError("Untransformed native packet calculator");}
}
