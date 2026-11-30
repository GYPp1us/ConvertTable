package com.example.converttable;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public final class ConvertTableClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
        PixelMote.registerProviders();
		ModItemTooltips.initialize();
		ClientRecipeCatalog.initialize();
        ClientVersionGate.initialize();
        GrowthPlacementHint.initialize();
        TuningOrbit.initialize();
        BlockEntityRenderers.register(SnowEcology.HABITAT_ENTITY, FrostHabitatRenderer::new);
        FieldObservation.initialize();
        BlockEntityRenderers.register(ConversionTables.BLOCK_ENTITY, ConversionTableRenderer::new);
        BlockEntityRenderers.register(GrowthBlocks.CATALYST_ENTITY, CatalystPedestalRenderer::new);
        BlockEntityRenderers.register(GrowthBlocks.CRYSTAL_ENTITY, MineralAltarRenderer::new);
		net.minecraft.client.gui.screens.MenuScreens.register(ConversionMenus.PIGLIN, ConversionTableScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(ConversionMenus.END, ConversionTableScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(ConversionMenus.SCULK, ConversionTableScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(GrowthMenus.CRYSTAL, CrystalTableScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(GrowthMenus.CATALYST, CatalystPedestalScreen::new);
        ConvertTable.LOGGER.info("ConvertTable client initialized");
	}
}
