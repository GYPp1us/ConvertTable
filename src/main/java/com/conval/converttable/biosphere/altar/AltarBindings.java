package com.conval.converttable.biosphere.altar;

import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.Set;

/** Deferred until upstream finishes assigning its one true block ID. */
public final class AltarBindings implements ModInitializer {
    public static final BlockEntityType<AltarEntity> ENTITY =
            Registry.register(
                    BuiltInRegistries.BLOCK_ENTITY_TYPE,
                    ConvertTable.id("limen_buvega"),
                    new BlockEntityType<>(AltarEntity::new, Set.of(FrostRegistry.ALTAR)));
    public static final MenuType<AltarMenu> MENU =
            Registry.register(
                    BuiltInRegistries.MENU,
                    ConvertTable.id("limen_buvega"),
                    new MenuType<>(AltarMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public void onInitialize() {}

    public static void lostDiorite(
            net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        for (int i = 0; i < 8; i++) {
            var top = pos.subtract(Summit.pad(net.minecraft.core.BlockPos.ZERO, i));
            if (level.hasChunkAt(top) && level.getBlockEntity(top) instanceof AltarEntity a)
                a.lostPad(i);
        }
    }
}
