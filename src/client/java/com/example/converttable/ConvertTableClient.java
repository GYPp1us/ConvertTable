package com.example.converttable;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.WritableRegistry;

public final class ConvertTableClient implements ClientModInitializer {
	@Override
	@SuppressWarnings("unchecked")
	public void onInitializeClient() {
		ModItemTooltips.initialize();
        com.conval.converttable.biosphere.registry.FrostClientRegistry.initialize();
		ClientRecipeCatalog.initialize();
        ClientVersionGate.initialize();
        GrowthPlacementHint.initialize();
        var berRegistry = (WritableRegistry<BlockEntityRendererProvider<?, ?>>) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER;
        var menuRegistry = (WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN;
        BlockEntityRenderers.register(berRegistry, ConversionTables.BLOCK_ENTITY, ConversionTableRenderer::new);
		BlockEntityRenderers.register(berRegistry, GrowthBlocks.CATALYST_ENTITY, CatalystPedestalRenderer::new);
		MenuScreens.register(menuRegistry, ConversionMenus.PIGLIN, ConversionTableScreen::new);
        MenuScreens.register(menuRegistry, ConversionMenus.END, ConversionTableScreen::new);
        MenuScreens.register(menuRegistry, ConversionMenus.SCULK, ConversionTableScreen::new);
        MenuScreens.register(menuRegistry, GrowthMenus.CRYSTAL, CrystalTableScreen::new);
        MenuScreens.register(menuRegistry, GrowthMenus.CATALYST, CatalystPedestalScreen::new);
        ConvertTable.LOGGER.info("ConvertTable client initialized");
	}
}
