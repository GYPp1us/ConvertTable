package com.conval.converttable.biosphere.registry;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;

/** Ordinary scene lighting and the full authored sprite sequence, without an end-rod glow or color override. */
final class FrostParticle extends SingleQuadParticle {
    private final SpriteSet frames;
    private FrostParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet frames) {
        super(level, x, y, z, frames.first());
        this.frames = frames;
        xd = vx; yd = vy; zd = vz;
        lifetime = frames.size() * 5;
        hasPhysics = false;
        friction = .96F;
        quadSize = .09F;
    }
    static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
        return (type,level,x,y,z,vx,vy,vz,random) -> new FrostParticle(level,x,y,z,vx,vy,vz,sprites);
    }
    @Override public void tick() { super.tick(); if (!removed) setSpriteFromAge(frames); }
    @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
}
