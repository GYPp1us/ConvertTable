package com.conval.converttable.biosphere.survey;
import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.guide.GuideScreen;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
public final class SurveyReaderJourney implements FabricClientGameTest {
    static void ok(boolean v,String why){if(!v)throw new AssertionError(why);}
    static void shot(ClientGameTestContext c,String name){c.waitTicks(2);c.takeScreenshot(TestScreenshotOptions.of("sur-"+name));}
    static void close(ClientGameTestContext c){c.runOnClient(mc->mc.gui.screen().onClose());c.waitFor(mc->mc.gui.screen()==null,150);}
    static void opened(ClientGameTestContext c){c.waitFor(mc->mc.gui.screen() instanceof GuideScreen,350);}
    public void runTest(ClientGameTestContext c){
        c.runOnClient(mc->{mc.options.guiScale().set(2);mc.options.renderDistance().set(3);mc.options.simulationDistance().set(5);mc.options.languageCode="zh_cn";mc.getLanguageManager().setSelected("zh_cn");});
        var reload=c.computeOnClient(mc->mc.reloadResourcePacks());c.waitFor(mc->reload.isDone(),800);reload.join();
        try(var world=c.worldBuilder().create()){
            var s=world.getServer();var root=new BlockPos(0,139,0);var table=root.east(2);
            s.runCommand("time set noon");s.runCommand("gamerule advance_time false");s.runCommand("weather clear");
            s.runCommand("fill -5 138 -5 5 138 7 minecraft:polished_deepslate");s.runCommand("tp @a 1.65 139.05 2.65 153 24");s.runCommand("gamemode survival @a");
            s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FrostRegistry.WAND));});
            var op=UUID.randomUUID();var escort=UUID.randomUUID();
            s.waitFor(g->{var p=g.getPlayerList().getPlayers().getFirst();var r=BiosphereApi.seed(p,op,escort,root);if(r.equals("WAITING_IO"))return false;ok(r.equals("OK"),r);return true;},500);
            s.runOnServer(g->g.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.MAIN_HAND,KeyCatalog.ARCANUM_VALAMA.displayStack()));
            c.waitFor(mc->mc.player.getMainHandItem().is(FrostRegistry.GUIDE.asItem()),200);
            c.runOnClient(mc->mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND));opened(c);
            String[] tabs={"雪巅起仪","牵引种核","三圈与密封","气候与触媒","四石与采收"};
            for(int i=0;i<5;i++){c.clickScreenButton(tabs[i]);shot(c,"plate-"+i);}
            c.clickScreenButton(tabs[3]);c.clickScreenButton("下一页");shot(c,"climate-live");
            String remembered=c.computeOnClient(mc->((GuideScreen)mc.gui.screen()).pageId());ok(remembered.startsWith("climate-"),"live pool page "+remembered);
            close(c);
            for(var facing:List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST)){
                s.runOnServer(g->{g.overworld().removeBlock(table,false);g.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.MAIN_HAND,KeyCatalog.ARCANUM_VALAMA.displayStack());});
                double px=table.getX()+.5+2*facing.getStepX(),pz=table.getZ()+.5+2*facing.getStepZ();
                s.runCommand("tp @a "+px+" "+table.getY()+" "+pz);
                c.waitFor(mc->mc.player.getMainHandItem().is(FrostRegistry.GUIDE.asItem())&&mc.level.getBlockState(table).isAir()&&Math.abs(mc.player.getX()-px)<.2,200);
                c.getInput().lookAt(table.below());c.getInput().holdShift();c.waitTicks(4);
                c.runOnClient(mc->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,
                  new BlockHitResult(Vec3.atCenterOf(table.below()).add(0,.5,0),Direction.UP,table.below(),false)));
                c.getInput().releaseShift();
                c.waitFor(mc->mc.level.getBlockState(table).is(FrostRegistry.GUIDE)&&mc.level.getBlockState(table).getValue(FrostBlock.FACING)==facing&&mc.player.getMainHandItem().isEmpty(),240);
                shot(c,"placed-"+facing.getSerializedName());
                c.runOnClient(mc->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(table).add(0,-.36,0),Direction.UP,table,false)));opened(c);
                ok(c.computeOnClient(mc->((GuideScreen)mc.gui.screen()).pageId().equals(remembered)),"bookmark table "+facing);
                close(c);
            }
            s.runCommand("tp @a 1.65 139.05 2.65 153 24");
            s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(FrostRegistry.SURVEY));});
            c.waitFor(mc->LensOverlay.visible().map(f->f.root().equals(root)).orElse(false),400);
            c.getInput().lookAt(root);shot(c,"offhand-survey");
            c.runOnClient(mc->{float normal=mc.player.getFieldOfViewModifier(true,1);mc.gameMode.useItem(mc.player,InteractionHand.OFF_HAND);
                ok(mc.player.isUsingItem(),"real active use");float raised=mc.player.getFieldOfViewModifier(true,1);
                ok(raised<normal*.7,"native raised field of view "+normal+" -> "+raised);
                ConvertTable.LOGGER.info("SUR_NATIVE_FOV {} -> {}",normal,raised);mc.gameMode.releaseUsingItem(mc.player);});
            s.runOnServer(g->g.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY));
            c.waitFor(mc->mc.player.getOffhandItem().isEmpty(),250);ok(!c.computeOnClient(mc->LensOverlay.active()||LensOverlay.visible().isPresent()),"no geometry/HUD on stow");
            shot(c,"stowed-same-camera");
            s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();for(String id:List.of("root","read","lens","inspect")){
                var entry=g.getAdvancements().get(ConvertTable.id("snowline/"+id));ok(entry!=null&&p.getAdvancements().getOrStartProgress(entry).isDone(),"real journey award "+id);}});
            ViewerProof.in(c);
            ConvertTable.LOGGER.info("SUR_NATIVE_READER book hand + table N/E/S/W, five woodcuts, dynamic key spread, saved page {}, offhand, zoom, no stow residue",remembered);
        }
        c.waitTicks(3);ok(!c.computeOnClient(mc->LensOverlay.active()||LensOverlay.visible().isPresent()),"no marks after leaving world");
    }
}
