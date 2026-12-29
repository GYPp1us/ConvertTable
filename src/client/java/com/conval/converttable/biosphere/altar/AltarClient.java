package com.conval.converttable.biosphere.altar;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.WritableRegistry;

public final class AltarClient implements ClientModInitializer {
    public void onInitializeClient() {
        BlockEntityRenderers.register(
                (WritableRegistry<BlockEntityRendererProvider<?, ?>>)
                        BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
                AltarBindings.ENTITY,
                AltarRenderer::new);
        MenuScreens.register(
                (WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>)
                        BuiltInClientRegistries.MENU_SCREEN,
                AltarBindings.MENU,
                AltarScreen::new);
    }
}
