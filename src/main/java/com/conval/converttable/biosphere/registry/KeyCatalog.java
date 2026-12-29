package com.conval.converttable.biosphere.registry;

import com.example.converttable.ConvertTable;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/** Immutable names shared by the altar, ecology, guide and survey. Looking up a key never registers anything. */
public enum KeyCatalog {
    BOUGHBOUND_REVERIE(Kind.SLATE, "Boughbound Reverie"),
    STILLWATER_PALIMPSEST(Kind.SLATE, "Stillwater Palimpsest"),
    UNBROKEN_COGNIZANCE(Kind.SLATE, "Unbroken Cognizance"),
    UNWROUGHT_FACET(Kind.SLATE, "The Unwrought Facet"),
    LIMEN_BUVEGA(Kind.PLACEABLE, "Limen Buvega"),
    QUAESTIO_KYTIAI(Kind.TOOL, "Quaestio Kytiai"),
    ADVENTUS_FAEDA(Kind.SPIRIT, "Adventus Faeda"),
    ORIGO_BJORDA(Kind.WORLD_ONLY, "Origo Bjorda"),
    LITURA_ANDASA(Kind.WORLD_ONLY, "Litura Andasa"),
    INTUITUS_OGUNA(Kind.TOOL, "Intuitus Oguna"),
    LUX_LIOSA(Kind.PLACEABLE, "Lux Liosa"),
    RECESSUS_FLOTA(Kind.PLACEABLE, "Recessus Flota"),
    VALLUM_HERMA(Kind.PLACEABLE, "Vallum Herma"),
    VENATUS_VIDIMA(Kind.PLACEABLE, "Venatus Vidima"),
    ARCANUM_VALAMA(Kind.PLACEABLE, "Arcanum Valama");

    public enum Kind { SLATE, TOOL, PLACEABLE, WORLD_ONLY, SPIRIT }
    public static final Identifier TOOLTIP_STYLE = ConvertTable.id("frost_silver");
    public static final FontDescription.Resource RUNES = new FontDescription.Resource(Identifier.withDefaultNamespace("alt"));
    private static final Style TITLE = Style.EMPTY.withFont(RUNES).withColor(0xCEE5EF).withBold(false).withItalic(false);
    private static final Style VERSE = Style.EMPTY.withColor(0xE1E8E8).withItalic(false);
    private static final Style USAGE = Style.EMPTY.withColor(0xB7C8CE).withItalic(false);
    private static final Map<String, KeyCatalog> BY_PATH = Arrays.stream(values())
        .collect(Collectors.toUnmodifiableMap(k -> k.id.getPath(), Function.identity()));
    private final Kind kind;
    private final Identifier id;
    private final String latin;

    KeyCatalog(Kind kind, String latin) {
        this.kind = kind;
        this.id = ConvertTable.id(name().toLowerCase(Locale.ROOT));
        this.latin = latin;
    }

    public Kind kind() { return kind; }
    public Identifier id() { return id; }
    public boolean hasItem() { return kind != Kind.WORLD_ONLY && kind != Kind.SPIRIT; }
    public static Optional<KeyCatalog> find(Identifier id) {
        return id.getNamespace().equals(ConvertTable.MOD_ID) ? Optional.ofNullable(BY_PATH.get(id.getPath())) : Optional.empty();
    }
    public MutableComponent title() { return Component.literal(latin).setStyle(TITLE); }
    public ItemLore lore() {
        String key = "tooltip.convert_table." + id.getPath();
        return new ItemLore(List.of(Component.translatable(key).setStyle(VERSE), Component.empty(),
            Component.translatable(key + ".use").setStyle(USAGE)));
    }
    public Item.Properties present(Item.Properties properties) {
        return properties.component(DataComponents.LORE, lore())
            .component(DataComponents.TOOLTIP_STYLE, TOOLTIP_STYLE);
    }
    /** Fresh display stack for read-only guide/ghost slots. The three non-items are models on paper, never BlockItems. */
    public ItemStack displayStack() {
        if (hasItem()) return new ItemStack(BuiltInRegistries.ITEM.get(id).orElseThrow());
        var stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_MODEL, id);
        stack.set(DataComponents.ITEM_NAME, title());
        stack.set(DataComponents.LORE, lore());
        stack.set(DataComponents.TOOLTIP_STYLE, TOOLTIP_STYLE);
        return stack;
    }
}
