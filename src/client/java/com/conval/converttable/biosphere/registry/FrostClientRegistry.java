package com.conval.converttable.biosphere.registry;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.Registry;

/** Binds the shipped sprite sets and spirit model; never schedules a particle or an escort. */
public final class FrostClientRegistry {
    private FrostClientRegistry() { }
    public static void initialize() {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, KeyCatalog.ADVENTUS_FAEDA.id(),
            (EntityRendererProvider<FrostSpirit>) ThrownItemRenderer::new);
        FrostRegistry.PARTICLES.values().forEach(p -> ParticleProviderRegistry.getInstance().register(p, FrostParticle::provider));
    }
}
