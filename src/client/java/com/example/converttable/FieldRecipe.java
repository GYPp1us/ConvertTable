package com.example.converttable;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Physical prerequisites may be alternatives (light, moisture); they are not consumed crafting slots. */
public record FieldRecipe(Identifier id, List<List<ItemStack>> inputs, ItemStack output, List<Component> notes) {
    public static FieldRecipe growth(GrowthViewerRecipe recipe) {
        return new FieldRecipe(recipe.identifier(), List.of(List.of(recipe.catalyst()), List.of(recipe.source())),
            recipe.output(), recipe.lines());
    }

    public static FieldRecipe habitat() {
        return new FieldRecipe(ConvertTable.id("ecology/terroir_crystal"),
            List.of(stacks(Items.GRAVEL), stacks(Items.SNOW), stacks(Items.TORCH, Items.LANTERN, Items.CAMPFIRE),
                stacks(Items.WATER_BUCKET, Items.ICE, Items.PACKED_ICE, Items.BLUE_ICE),
                stacks(Items.SWEET_BERRIES), stacks(Items.SPRUCE_SAPLING), stacks(Items.SNOWBALL)),
            new ItemStack(SnowEcology.TERROIR_CRYSTAL),
            List.of(note("mark"), note("climate"), note("plant"), note("refuge"), note("harvest"), note("restore")));
    }

    private static List<ItemStack> stacks(Item... items) { return java.util.Arrays.stream(items).map(ItemStack::new).toList(); }
    private static Component note(String key) { return Component.translatable("viewer.convert_table.habitat." + key); }

    public List<Component> wrappedNotes(int width) {
        var splitter = Minecraft.getInstance().font.getSplitter();
        return notes.stream().flatMap(line -> splitter.splitLines(line, width, Style.EMPTY).stream())
            .<Component>map(line -> Component.literal(line.getString())).toList();
    }
}
