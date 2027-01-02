package com.conval.converttable.biosphere.survey;
import com.example.converttable.ConvertTable;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
/** Optional mods are absent from the normal classpath; witness their own recipe managers only when separately installed. */
final class ViewerProof{
    static void in(ClientGameTestContext c){
        var mods=FabricLoader.getInstance();
        if(mods.isModLoaded("jei")&&!mods.isModLoaded("roughlyenoughitems"))Jei.in(c);
        if(mods.isModLoaded("roughlyenoughitems"))Rei.in(c);
    }
    static final class Jei{
        static void in(ClientGameTestContext c){
            var type=com.conval.converttable.biosphere.guide.compat.SnowJei.TYPE;
            c.waitFor(mc->{var rt=com.example.converttable.compat.ConversionJeiPlugin.activeRuntime();
                return rt!=null&&rt.getRecipeManager().createRecipeLookup(type).get().count()==29;},600);
            c.runOnClient(mc->com.example.converttable.compat.ConversionJeiPlugin.activeRuntime().getRecipesGui().showTypes(List.of(type)));
            c.waitFor(mc->mc.gui.screen()!=null,180);SurveyReaderJourney.shot(c,"actual-jei");
            ConvertTable.LOGGER.info("SUR_VIEWER_JEI actual manager=29, live category opened");
            SurveyReaderJourney.close(c);
            c.runOnClient(mc->{var rt=com.example.converttable.compat.ConversionJeiPlugin.activeRuntime();
                var book=rt.getRecipeManager();var four=book.createRecipeLookup(type).get().filter(row->row.rule()==com.conval.converttable.biosphere.altar.Rite.RECAST).toList();
                SurveyReaderJourney.ok(four.size()==4&&four.stream().allMatch(row->row.outcomes().size()==3),"four indexed reforge inputs, three exclusive results per slate");
                rt.getRecipesGui().showRecipes(book.getRecipeCategory(type),four,List.of());
            });
            c.waitFor(mc->mc.gui.screen()!=null,180);SurveyReaderJourney.shot(c,"recast-jei");
            ConvertTable.LOGGER.info("SUR_VIEWER_JEI_RECAST actual manager returned four reforge pages, three exclusive alternatives per page");
            SurveyReaderJourney.close(c);
        }
    }
    static final class Rei{
        static void in(ClientGameTestContext c){
            var type=com.conval.converttable.biosphere.guide.compat.SnowRei.TYPE;
            c.waitFor(mc->me.shedaniel.rei.api.client.registry.display.DisplayRegistry.getInstance().getAll().getOrDefault(type,List.of()).size()==29,600);
            c.runOnClient(mc->SurveyReaderJourney.ok(me.shedaniel.rei.api.client.view.ViewSearchBuilder.builder().addCategories(List.of(type)).open(),"REI book category opens"));
            c.waitFor(mc->mc.gui.screen()!=null,180);SurveyReaderJourney.shot(c,"actual-rei");
            ConvertTable.LOGGER.info("SUR_VIEWER_REI actual registry=29, live category opened");
            SurveyReaderJourney.close(c);
            c.runOnClient(mc->{var byAmethyst=me.shedaniel.rei.api.client.view.ViewSearchBuilder.builder()
                .addUsagesFor(me.shedaniel.rei.api.common.util.EntryStacks.of(net.minecraft.world.item.Items.AMETHYST_BLOCK)).filterCategory(type)
                .setPreferredOpenedCategory(type).mergingDisplays(false);
                var count=byAmethyst.streamDisplays().count();SurveyReaderJourney.ok(count==4,"REI registered four and only four altar uses for amethyst block: "+count);
                SurveyReaderJourney.ok(byAmethyst.open(),"REI reforge result list opens");
            });
            c.waitFor(mc->mc.gui.screen()!=null,180);SurveyReaderJourney.shot(c,"recast-rei");
            ConvertTable.LOGGER.info("SUR_VIEWER_REI_RECAST actual ingredient query returned four matching reforge pages");
            SurveyReaderJourney.close(c);
        }
    }
}
