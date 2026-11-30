package com.example.converttable;

import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;

/** Particle identities shared by station events and clients displaying the scene. */
public final class PixelParticles {
    private PixelParticles() {}

    public static final SimpleParticleType FROST = register("frost_shard");
    public static final SimpleParticleType LEAF = register("willow_leaf");
    public static final SimpleParticleType RITE = register("rite_flake");
    public static final SimpleParticleType EMBER = register("forge_ember");
    public static final SimpleParticleType PHASE = register("phase_chip");
    public static final SimpleParticleType SOUL = register("soul_wick");
    public static final SimpleParticleType GEODE = register("geode_spall");

    private static SimpleParticleType register(String path) {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE, ConvertTable.id(path), FabricParticleTypes.simple());
    }

    public static void initialize() {
        // Loading the class registers the types before a client can join.
    }
}
