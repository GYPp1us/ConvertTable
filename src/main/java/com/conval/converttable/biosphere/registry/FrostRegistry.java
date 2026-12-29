package com.conval.converttable.biosphere.registry;

import com.example.converttable.ConvertTable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.component.DataComponents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import static com.conval.converttable.biosphere.registry.KeyCatalog.*;

/** Sole owner of the snowline registry. No ritual progression or scheduled world updates. */
public final class FrostRegistry {
    private static final FrostContent.Factories FACTORIES = FrostContent.Factories.load();
    public static final TagKey<Block> SEALS = TagKey.create(Registries.BLOCK, ConvertTable.id("biosphere_seals"));
    public static final TagKey<Item> SLATES = TagKey.create(Registries.ITEM, ConvertTable.id("fishing_slates"));
    public static final FrostBlock ALTAR = block(LIMEN_BUVEGA, 4F, FrostBlock.Altar::new);
    public static final FrostBlock CORE = block(ORIGO_BJORDA, 25F, FrostBlock.Core::new);
    public static final FrostBlock ASH = block(LITURA_ANDASA, 2F, p -> new FrostBlock(LITURA_ANDASA,p));
    public static final FrostBlock HASTE = block(LUX_LIOSA, 3F, p -> new FrostBlock.Toggle(LUX_LIOSA,p));
    public static final FrostBlock BRAKE = block(RECESSUS_FLOTA, 3F, FrostBlock.BrakeStone::new);
    public static final FrostBlock WARD = block(VALLUM_HERMA, 4F, p -> new FrostBlock.Toggle(VALLUM_HERMA,p));
    public static final FrostBlock HARVESTER = block(VENATUS_VIDIMA, 4F, FrostBlock.Harvester::new);
    public static final FrostBlock GUIDE = block(ARCANUM_VALAMA, .6F, FrostBlock.Guide::new);
    public static final Item WAND = tool(QUAESTIO_KYTIAI);
    public static final Item SURVEY = tool(INTUITUS_OGUNA);
    private static final ResourceKey<EntityType<?>> SPIRIT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, ADVENTUS_FAEDA.id());
    public static final EntityType<FrostSpirit> SPIRIT = Registry.register(BuiltInRegistries.ENTITY_TYPE, SPIRIT_KEY,
        EntityType.Builder.<FrostSpirit>of(FACTORIES.spiritFactory(), MobCategory.MISC).sized(.45F,.5F)
            .clientTrackingRange(8).updateInterval(3).noLootTable().build(SPIRIT_KEY));
    public static final Map<String,SimpleParticleType> PARTICLES = particles();
    public static final SoundEvent ALTAR_CHIME = sound("altar_chime"), SPIRIT_CHIME = sound("spirit_chime"), CORE_SETTLE = sound("core_settle");
    public static final CreativeModeTab TAB = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ConvertTable.id("snowline"),
        FabricCreativeModeTab.builder().title(Component.translatable("itemGroup.convert_table.snowline"))
            .icon(ARCANUM_VALAMA::displayStack).displayItems((parameters, output) -> {
                for (KeyCatalog entry : KeyCatalog.values()) if (entry.hasItem()) output.accept(entry.displayStack());
            }).build());

    private FrostRegistry() { }
    public static void initialize() {
        // In 26.4.1 Item.Properties finalization unconditionally writes ITEM_NAME after ordinary components.
        // Apply the rune name at Fabric's post-default stage, without writing a custom/anvil name.
        DefaultItemComponentEvents.MODIFY.register(context -> {
            for (KeyCatalog entry : KeyCatalog.values()) if (entry.hasItem()) {
                Item item = BuiltInRegistries.ITEM.get(entry.id()).orElseThrow().value();
                context.modify(item, defaults -> defaults.set(DataComponents.ITEM_NAME, entry.title()));
            }
        });
    }
    private static FrostBlock block(KeyCatalog entry, float hardness, Function<BlockBehaviour.Properties,FrostBlock> factory) {
        var key = ResourceKey.create(Registries.BLOCK, entry.id());
        var properties = BlockBehaviour.Properties.of().setId(key).strength(hardness, entry == ORIGO_BJORDA ? 1200F : 6F)
            .sound(entry == ARCANUM_VALAMA ? BlockSoundSets.WOOD : BlockSoundSets.CALCITE).noOcclusion();
        if (entry.kind() == Kind.WORLD_ONLY) properties.noLootTable().pushReaction(PushReaction.IMMOVEABLE);
        var block = Registry.register(BuiltInRegistries.BLOCK, key, FACTORIES.buildBlock(entry, properties, factory));
        if (entry.hasItem()) {
            var itemKey = ResourceKey.create(Registries.ITEM, entry.id());
            var props = new Item.Properties().setId(itemKey).useBlockDescriptionPrefix();
            Registry.register(BuiltInRegistries.ITEM, itemKey, FACTORIES.buildItem(entry, block, entry.present(props)));
        }
        return block;
    }
    private static Item tool(KeyCatalog entry) {
        var key = ResourceKey.create(Registries.ITEM, entry.id());
        return Registry.register(BuiltInRegistries.ITEM, key, FACTORIES.buildTool(entry, entry.present(new Item.Properties().setId(key).stacksTo(1))));
    }
    private static Map<String,SimpleParticleType> particles() {
        Map<String,SimpleParticleType> entries = new LinkedHashMap<>();
        for (String name : List.of("forge_ember", "frost_shard", "geode_spall", "phase_chip", "rite_flake", "soul_wick",
            "willow_leaf", "cinder_drift", "golden_ascent", "indigo_still", "harvest_glint", "silver_trail")) {
            entries.put(name, Registry.register(BuiltInRegistries.PARTICLE_TYPE, ConvertTable.id(name), FabricParticleTypes.simple()));
        }
        return Map.copyOf(entries);
    }
    private static SoundEvent sound(String name) {
        var id = ConvertTable.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }
}
