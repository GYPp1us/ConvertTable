package com.example.converttable.compat;

import com.example.converttable.ConvertTable;
import com.example.converttable.FieldRecipe;
import com.example.converttable.GrowthBlocks;
import com.example.converttable.GrowthRecipes;
import com.example.converttable.GrowthViewerRecipe;
import com.example.converttable.SnowEcology;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.client.registry.display.DynamicDisplayGenerator;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.DisplaySerializer;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Queries use the active server's growth catalogue, including after switching multiplayer worlds. */
public final class FieldReiCategory implements DisplayCategory<FieldReiCategory.Page>, DynamicDisplayGenerator<FieldReiCategory.Page> {
    public static final FieldReiCategory GROWTH = new FieldReiCategory("growth");
    public static final FieldReiCategory HABITAT = new FieldReiCategory("frost_habitat");
    private final CategoryIdentifier<Page> type;
    private List<Page> pages = List.of();
    private long revision = Long.MIN_VALUE;

    private FieldReiCategory(String id) { type = CategoryIdentifier.of(ConvertTable.id(id)); }

    private List<Page> pages() {
        if (this == HABITAT) {
            if (pages.isEmpty()) pages = List.of(new Page(type, FieldRecipe.habitat()));
        } else if (revision != GrowthRecipes.displayRevision()) {
            pages = GrowthViewerRecipe.all().stream().map(FieldRecipe::growth).map(r -> new Page(type, r)).toList();
            revision = GrowthRecipes.displayRevision();
        }
        return pages;
    }

    @Override public Optional<List<Page>> generate(ViewSearchBuilder search) {
        if (!search.getCategories().isEmpty() && !search.getCategories().contains(type)) return Optional.empty();
        if (!search.getRecipesFor().isEmpty() || !search.getUsagesFor().isEmpty()) return Optional.empty();
        return Optional.of(pages());
    }
    @Override public Optional<List<Page>> getRecipeFor(EntryStack<?> entry) {
        if (!(entry.getValue() instanceof ItemStack item)) return Optional.empty();
        return Optional.of(pages().stream().filter(page -> page.field.output().is(item.getItem())).toList());
    }
    @Override public Optional<List<Page>> getUsageFor(EntryStack<?> entry) {
        if (!(entry.getValue() instanceof ItemStack item)) return Optional.empty();
        boolean station = this == HABITAT ? item.is(SnowEcology.STAFF)
            : item.is(GrowthBlocks.CATALYST.asItem()) || item.is(GrowthBlocks.CRYSTAL.asItem());
        return Optional.of(station ? pages() : pages().stream().filter(page ->
            page.field.inputs().stream().flatMap(List::stream).anyMatch(input -> input.is(item.getItem()))).toList());
    }

    @Override public CategoryIdentifier<Page> getCategoryIdentifier() { return type; }
    @Override public Component getTitle() {
        return Component.translatable(this == HABITAT ? "viewer.convert_table.habitat.title" : "jei.convert_table.growth.title");
    }
    @Override public Renderer getIcon() {
        return this == HABITAT ? EntryStacks.of(SnowEcology.TERROIR_CRYSTAL) : EntryStacks.of(GrowthBlocks.CATALYST);
    }
    @Override public int getDisplayWidth(Page display) { return 216; }
    @Override public int getDisplayHeight() { return this == HABITAT ? 176 : 145; }

    @Override public List<Widget> setupDisplay(Page page, Rectangle bounds) {
        List<Widget> widgets = new ArrayList<>();
        widgets.add(Widgets.createRecipeBase(bounds));
        int x = bounds.x + 8, y = bounds.y + 9;
        int gap = this == HABITAT ? 21 : 48;
        for (int i = 0; i < page.getInputEntries().size(); i++) {
            widgets.add(Widgets.createSlot(new Point(x + i * gap, y)).entries(page.getInputEntries().get(i)).markInput());
        }
        int arrow = this == HABITAT ? 150 : 97;
        widgets.add(Widgets.createArrow(new Point(x + arrow, y)));
        widgets.add(Widgets.createSlot(new Point(x + arrow + 31, y)).entries(page.getOutputEntries().getFirst()).markOutput());
        y += 29;
        for (Component line : page.field.wrappedNotes(bounds.width - 14)) {
            widgets.add(Widgets.createLabel(new Point(x, y), line).leftAligned().noShadow().color(0xff3c4840, 0xffe0eee6));
            y += 10;
        }
        return widgets;
    }

    public static final class Page extends BasicDisplay {
        private final CategoryIdentifier<Page> type;
        public final FieldRecipe field;
        Page(CategoryIdentifier<Page> type, FieldRecipe field) {
            super(field.inputs().stream().map(group -> EntryIngredient.of(group.stream().map(EntryStacks::of).toList())).toList(),
                List.of(EntryIngredients.of(field.output())), Optional.of(field.id()));
            this.field = field;
            this.type = type;
        }
        @Override public CategoryIdentifier<Page> getCategoryIdentifier() { return type; }
        @Override public DisplaySerializer<? extends me.shedaniel.rei.api.common.display.Display> getSerializer() { return null; }
    }
}
