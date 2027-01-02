package com.conval.converttable.biosphere.guide.compat;
import com.conval.converttable.biosphere.guide.RitePages;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import java.util.*;
import me.shedaniel.math.*;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.*;
import me.shedaniel.rei.api.client.registry.category.*;
import me.shedaniel.rei.api.client.registry.display.*;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.entry.*;
import me.shedaniel.rei.api.common.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
public final class SnowRei implements REIClientPlugin {
    public static final CategoryIdentifier<Display> TYPE=CategoryIdentifier.of(ConvertTable.id("snow_altar"));
    public void registerCategories(CategoryRegistry r){r.add(new Category());r.addWorkstations(TYPE,EntryStacks.of(FrostRegistry.ALTAR));r.removePlusButton(TYPE);}
    public void registerDisplays(DisplayRegistry registry){for(var r:RitePages.all())registry.add(new Display(r));}
    static List<EntryIngredient> need(RitePages r){return List.of(r.leftStack(),r.middle(),r.rightStack()).stream().filter(s->!s.isEmpty()).map(EntryIngredients::of).toList();}
    static final class Display extends BasicDisplay{
        final RitePages rite;
        Display(RitePages r){super(need(r),r.outcomes().isEmpty()?List.of():List.of(EntryIngredient.of(r.outcomes().stream().map(EntryStacks::of).toList())));rite=r;}
        public CategoryIdentifier<Display> getCategoryIdentifier(){return TYPE;}
        public me.shedaniel.rei.api.common.display.DisplaySerializer<? extends me.shedaniel.rei.api.common.display.Display> getSerializer(){return null;}
    }
    static final class Category implements DisplayCategory<Display>{
        public CategoryIdentifier<Display> getCategoryIdentifier(){return TYPE;}
        public Component getTitle(){return Component.translatable("snowrite.convert_table.category");}
        public Renderer getIcon(){return EntryStacks.of(FrostRegistry.ALTAR);}
        public int getDisplayHeight(){return 83;}public int getDisplayWidth(Display d){return 187;}
        public List<Widget> setupDisplay(Display d,Rectangle b){var widgets=new ArrayList<Widget>();widgets.add(Widgets.createRecipeBase(b));
            int x=b.x+9,y=b.y+9;var r=d.rite;
            widgets.add(Widgets.createLabel(new Point(x,y),r.name()).leftAligned().noShadow().color(0xff34291d,0xfff0dcc0));
            int k=0;for(var s:List.of(r.leftStack(),r.middle(),r.rightStack())){var slot=Widgets.createSlot(new Point(x+25*k++,y+16));if(!s.isEmpty())slot.entry(EntryStacks.of(s)).markInput();widgets.add(slot);}
            widgets.add(Widgets.createArrow(new Point(x+79,y+16)));var slot=Widgets.createSlot(new Point(x+122,y+16));
            if(r.outcomes().isEmpty())slot.entry(EntryStacks.of(KeyCatalog.ADVENTUS_FAEDA.displayStack()));else slot.entries(d.getOutputEntries().getFirst()).markOutput();widgets.add(slot);
            widgets.add(Widgets.createLabel(new Point(x,y+43),r.note()).leftAligned().noShadow().color(0xff34291d,0xfff0dcc0));return widgets;}
    }
}
