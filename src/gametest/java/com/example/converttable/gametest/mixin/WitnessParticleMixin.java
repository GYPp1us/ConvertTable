package com.example.converttable.gametest.mixin;

import com.example.converttable.MultiplayerWorldViewGameTest;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class WitnessParticleMixin {
    @Inject(method = "handleParticleEvent", at = @At("RETURN"))
    private void verifyDelivery(ClientboundLevelParticlesPacket packet, CallbackInfo callback) {
        MultiplayerWorldViewGameTest.observeParticle(packet);
    }
}
