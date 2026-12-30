package com.conval.converttable.biosphere.guide.compat;
import com.conval.converttable.biosphere.guide.RitePages;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import mezz.jei.api.*;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
@JeiPlugin
public final class SnowJei implements IModPlugin {
    public static final IRecipeType<RitePages> TYPE=IRecipeType.create(ConvertTable.MOD_ID,"snow_altar",RitePages.class);
    public Identifier getPluginUid(){return ConvertTable.id("snow_jei");}
    public void registerCategories(IRecipeCategoryRegistration r){r.addRecipeCategories(new Category(r.getJeiHelpers().getGuiHelper().createDrawableItemLike(FrostRegistry.ALTAR)));}
    public void registerRecipes(IRecipeRegistration r){r.addRecipes(TYPE,RitePages.all());}
    public void registerRecipeCatalysts(IRecipeCatalystRegistration r){r.addCraftingStation(TYPE,FrostRegistry.ALTAR);}
    record Category(IDrawable icon) implements IRecipeCategory<RitePages>{
        public IRecipeType<RitePages> getRecipeType(){return TYPE;}
        public Component getTitle(){return Component.translatable("snowrite.convert_table.category");}
        public IDrawable getIcon(){return icon;}public int getWidth(){return 166;}public int getHeight(){return 80;}
        public Identifier getIdentifier(RitePages r){return r.id();}
        public void setRecipe(IRecipeLayoutBuilder b,RitePages r,IFocusGroup f){
            b.addInputSlot(4,17).setStandardSlotBackground().add(r.leftStack());
            var middle=b.addInputSlot(29,17).setStandardSlotBackground();if(!r.middle().isEmpty())middle.add(r.middle());
            var right=b.addInputSlot(54,17).setStandardSlotBackground();if(!r.rightStack().isEmpty())right.add(r.rightStack());
            if(r.outcomes().isEmpty())b.addSlot(RecipeIngredientRole.RENDER_ONLY,122,17).add(KeyCatalog.ADVENTUS_FAEDA.displayStack());
            else {var out=b.addOutputSlot(122,17).setStandardSlotBackground();for(var s:r.outcomes())out.add(s);}
        }
        public void draw(RitePages r,IRecipeSlotsView v,GuiGraphicsExtractor g,double mx,double my){
            var f=Minecraft.getInstance().font;g.text(f,r.name(),2,2,0xff302719,false);g.text(f,"→",88,22,0xff483b2d,false);
            int y=46;for(var line:f.split(r.note(),159)){g.text(f,line,2,y,0xff3b3127,false);y+=10;}
        }
    }
}
