package com.conval.converttable.biosphere.guide;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import com.google.gson.JsonParser;
import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.conval.converttable.biosphere.registry.FrostRegistry;
import com.example.converttable.ConvertTable;
import net.fabricmc.fabric.api.client.gametest.v1.context.*;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.storage.LevelResource;

/** Test only: enable an ordinary world datapack, open the actual guide, disable it and repeat. */
public final class LiveGuideWitness {
  private static final String BIOME="minecraft:meadow", FROM="minecraft:cornflower", TO="minecraft:diamond";
  private static void require(boolean b,String reason){if(!b)throw new AssertionError(reason);}
  private static String printed(GuideScreen screen){
    var page=screen.pages.stream().filter(p->p.id().equals(screen.pageId())).findFirst().orElseThrow();
    var all=new StringBuilder();for(var ln:page.lines())if(ln.text()!=null){
      ln.text().accept((i,style,cp)->{all.appendCodePoint(cp);return true;});all.append(' ');
    }return all.toString();
  }
  private static void openAndVerify(ClientGameTestContext c,TestServerContext s,String item,String absent,String name){
    s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FrostRegistry.GUIDE));});
    c.waitFor(mc->mc.player.getMainHandItem().is(FrostRegistry.GUIDE.asItem()),240);
    c.runOnClient(mc->mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND));
    c.waitFor(mc->mc.gui.screen() instanceof GuideScreen,300);
    c.clickScreenButton("气候与触媒");c.clickScreenButton("下一页");
    c.runOnClient(mc->{var screen=(GuideScreen)mc.gui.screen();
      require(screen.pageId().equals("climate-bloom:0"),"opened live bloom page "+screen.pageId());
      require(screen.catalog.pools().stream().filter(p->p.id().equals("bloom")).flatMap(p->p.members().stream())
          .anyMatch(m->m.biome().equals(BIOME)&&m.item().equals(item)),"server catalogue payload contains active key");
      var ink=printed(screen);require(ink.contains(GuideScreen.item(item).getString())
          &&!ink.contains(GuideScreen.item(absent).getString()),"printed page changed on live reload: "+ink);
      ConvertTable.LOGGER.info("SUR_NATIVE_RELOAD {} for {}, printed {}",item,BIOME,ink);
    });
    c.waitTicks(3);c.takeScreenshot(TestScreenshotOptions.of("sur-"+name));
    c.runOnClient(mc->mc.gui.screen().onClose());c.waitFor(mc->mc.gui.screen()==null,150);
  }
  public static void run(ClientGameTestContext c,TestServerContext s){
    s.runOnServer(g->{try(var reader=g.getResourceManager().openAsReader(ConvertTable.id("biosphere/catalog.json"))){
      var catalog=JsonParser.parseReader(reader).getAsJsonObject();
      var rows=catalog.getAsJsonObject("pools").getAsJsonObject("bloom").getAsJsonArray("members");int changed=0;
      for(var row:rows){var member=row.getAsJsonObject();if(member.get("biome").getAsString().equals(BIOME)){
        require(member.get("key_item").getAsString().equals(FROM),"baseline cornflower");member.addProperty("key_item",TO);changed++;
      }}require(changed==1,"exactly one controlled edit");
      var dir=g.getWorldPath(LevelResource.DATAPACK_DIR).resolve("sur_live_guide_test");
      var target=dir.resolve("data/convert_table/biosphere/catalog.json");Files.createDirectories(target.getParent());
      Files.writeString(target,catalog.toString());
      Files.writeString(dir.resolve("pack.mcmeta"),"{\"pack\":{\"description\":\"Field guide reload witness\",\"min_format\":129,\"max_format\":129}}");
      g.getPackRepository().reload();require(g.getPackRepository().getAvailableIds().contains("file/sur_live_guide_test"),"normal datapack available");
    }catch(IOException ex){throw new UncheckedIOException(ex);}});
    s.runCommand("datapack enable \"file/sur_live_guide_test\" last");
    s.waitFor(g->BiosphereApi.catalog(g.overworld()).biomes().get(BIOME).key().equals(TO),900);
    openAndVerify(c,s,TO,FROM,"climate-reloaded");
    s.runCommand("datapack disable \"file/sur_live_guide_test\"");
    s.waitFor(g->BiosphereApi.catalog(g.overworld()).biomes().get(BIOME).key().equals(FROM),900);
    openAndVerify(c,s,FROM,TO,"climate-restored");
  }
}
