package com.example.converttable;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/** Registered crafting materials used by gameplay loot and recipes. */
public final class CraftMaterials {
    public static final Item BOUGHBOUND_REVERIE = register("boughbound_reverie");
    public static final Item STILLWATER_PALIMPSEST = register("stillwater_palimpsest");
    public static final Item UNBROKEN_COGNIZANCE = register("unbroken_cognizance");
    public static final Item UNWROUGHT_FACET = register("unwrought_facet");

    private CraftMaterials() { }
    public static void initialize() { }

    private static Item register(String path) {
        var id = ConvertTable.id(path);
        var key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key,
            new Item(ModItemPresentation.apply(new Item.Properties().setId(key).stacksTo(64), path,
                "item.convert_table." + path)));
    }
}
