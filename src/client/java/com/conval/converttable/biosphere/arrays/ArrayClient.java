package com.conval.converttable.biosphere.arrays;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.core.WritableRegistry;

public final class ArrayClient implements ClientModInitializer {
  public void onInitializeClient() {
    StoneRenderer.load();
    var render =
        (WritableRegistry<BlockEntityRendererProvider<?, ?>>)
            BuiltInClientRegistries.BLOCK_ENTITY_RENDERER;
    BlockEntityRenderers.register(
        render, ArrayModule.STONE_ENTITY, c -> new StoneRenderer<StoneEntity>(c));
    BlockEntityRenderers.register(
        render, ArrayModule.HARVEST_ENTITY, c -> new StoneRenderer<HarvestEntity>(c));
    MenuScreens.register(
        (WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
        ArrayModule.MENU,
        HarvestScreen::new);
  }
}
