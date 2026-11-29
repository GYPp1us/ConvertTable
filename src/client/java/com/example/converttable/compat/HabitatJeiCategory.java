package com.example.converttable.compat;

import com.example.converttable.FieldRecipe;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

record HabitatJeiCategory(IDrawable icon) implements IRecipeCategory<FieldRecipe> {
    @Override public IRecipeType<FieldRecipe> getRecipeType() { return ConversionJeiPlugin.HABITAT_TYPE; }
    @Override public Component getTitle() { return Component.translatable("viewer.convert_table.habitat.title"); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return 206; }
    @Override public int getHeight() { return 170; }
    @Override public Identifier getIdentifier(FieldRecipe recipe) { return recipe.id(); }

    @Override public void setRecipe(IRecipeLayoutBuilder builder, FieldRecipe recipe, IFocusGroup focuses) {
        for (int i = 0; i < recipe.inputs().size(); i++) {
            builder.addInputSlot(2 + i * 21, 6).setStandardSlotBackground().addItemStacks(recipe.inputs().get(i));
        }
        builder.addOutputSlot(183, 6).setOutputSlotBackground().add(recipe.output());
    }

    @Override public void draw(FieldRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor g, double mouseX, double mouseY) {
        var font = Minecraft.getInstance().font;
        g.text(font, "→", 158, 10, 0xff417662, false);
        int y = 34;
        for (Component line : recipe.wrappedNotes(202)) {
            g.text(font, line, 2, y, 0xff3c4840, false);
            y += 10;
        }
    }
}
