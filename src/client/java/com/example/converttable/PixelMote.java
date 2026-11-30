package com.example.converttable;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.LightCoordsUtil;

/** Cutout cels keep the silhouette legible against both snow and an unlit work surface. */
final class PixelMote extends SingleQuadParticle {
    private final SpriteSet cels;
    private final int glow;

    private PixelMote(ClientLevel world, double x, double y, double z, double dx, double dy, double dz,
                      SpriteSet cels, float radius, int ticks, float weight, int glow) {
        super(world, x, y, z, cels.first());
        this.cels = cels;
        this.glow = glow;
        setParticleSpeed(dx, dy, dz);
        quadSize = radius * (0.87F + random.nextFloat() * 0.26F);
        lifetime = ticks + random.nextInt(4);
        gravity = weight;
        friction = 0.96F;
        hasPhysics = false;
    }

    static void registerProviders() {
        register(PixelParticles.FROST, 0.105F, 17, 0.022F, 6);
        register(PixelParticles.LEAF, 0.115F, 22, 0.011F, 2);
        register(PixelParticles.RITE, 0.14F, 22, 0.005F, 11);
        register(PixelParticles.EMBER, 0.105F, 15, -0.027F, 12);
        register(PixelParticles.PHASE, 0.12F, 18, -0.009F, 9);
        register(PixelParticles.SOUL, 0.13F, 21, -0.018F, 8);
        register(PixelParticles.GEODE, 0.10F, 16, 0.022F, 7);
    }

    private static void register(SimpleParticleType type, float radius, int ticks, float weight, int glow) {
        ParticleProviderRegistry.getInstance().register(type, cels ->
            (particle, level, x, y, z, dx, dy, dz, random) ->
                new PixelMote(level, x, y, z, dx, dy, dz, cels, radius, ticks, weight, glow));
    }

    @Override public void tick() {
        super.tick();
        if (isAlive()) setSpriteFromAge(cels);
    }

    @Override protected Layer getLayer() { return Layer.OPAQUE; }

    @Override protected int getLightCoords(float partialTick) {
        return LightCoordsUtil.lightCoordsWithEmission(super.getLightCoords(partialTick), glow);
    }
}
