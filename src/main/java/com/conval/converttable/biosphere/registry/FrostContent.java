package com.conval.converttable.biosphere.registry;

import java.util.EnumMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Optional common Fabric entrypoint "convert_table:frost_content". Feature modules supply factories
 * before registration; only FrostRegistry writes IDs. An absent feature gets the inert foundation.
 */
@FunctionalInterface
public interface FrostContent {
    void contribute(Factories factories);

    final class Factories {
        private final EnumMap<KeyCatalog,Function<BlockBehaviour.Properties,? extends FrostBlock>> blocks = new EnumMap<>(KeyCatalog.class);
        private final EnumMap<KeyCatalog,Function<Item.Properties,? extends Item>> tools = new EnumMap<>(KeyCatalog.class);
        private final EnumMap<KeyCatalog,BiFunction<FrostBlock,Item.Properties,? extends BlockItem>> blockItems = new EnumMap<>(KeyCatalog.class);
        private EntityType.EntityFactory<FrostSpirit> spirit;
        private boolean sealed;
        Factories() { }
        static Factories load() {
            var f = new Factories();
            for (var contributor : FabricLoader.getInstance().getEntrypoints("convert_table:frost_content",FrostContent.class))
                contributor.contribute(f);
            f.sealed = true;
            return f;
        }
        public void block(KeyCatalog key, Function<BlockBehaviour.Properties,? extends FrostBlock> factory) {
            require(key.kind() == KeyCatalog.Kind.PLACEABLE || key.kind() == KeyCatalog.Kind.WORLD_ONLY,"not a block: "+key);
            put(blocks,key,factory);
        }
        public void blockItem(KeyCatalog key, BiFunction<FrostBlock,Item.Properties,? extends BlockItem> factory) {
            require(key.kind() == KeyCatalog.Kind.PLACEABLE,"no carryable item for "+key);
            put(blockItems,key,factory);
        }
        public void tool(KeyCatalog key, Function<Item.Properties,? extends Item> factory) {
            require(key.kind() == KeyCatalog.Kind.TOOL,"not a tool: "+key);
            put(tools,key,factory);
        }
        public void spirit(EntityType.EntityFactory<FrostSpirit> factory) {
            require(!sealed && spirit == null,"spirit factory already bound or registration closed");
            spirit = java.util.Objects.requireNonNull(factory);
        }
        private <T> void put(EnumMap<KeyCatalog,T> map, KeyCatalog key, T value) {
            require(!sealed && map.putIfAbsent(key,java.util.Objects.requireNonNull(value)) == null,"duplicate or late factory: "+key);
        }
        private static void require(boolean ok, String reason) { if (!ok) throw new IllegalStateException(reason); }
        FrostBlock buildBlock(KeyCatalog key, BlockBehaviour.Properties p, Function<BlockBehaviour.Properties,FrostBlock> fallback) {
            var result = blocks.getOrDefault(key,fallback).apply(p);
            require(result != null && result.catalogKey()==key,"factory supplied the wrong block for "+key);
            return result;
        }
        Item buildTool(KeyCatalog key, Item.Properties p) { return tools.getOrDefault(key,Item::new).apply(p); }
        BlockItem buildItem(KeyCatalog key, FrostBlock block, Item.Properties p) {
            var result=blockItems.getOrDefault(key,BlockItem::new).apply(block,p);
            require(result != null && result.getBlock()==block,"item does not place its registered block: "+key);
            return result;
        }
        EntityType.EntityFactory<FrostSpirit> spiritFactory() { return spirit == null ? FrostSpirit::new : spirit; }
    }
}
