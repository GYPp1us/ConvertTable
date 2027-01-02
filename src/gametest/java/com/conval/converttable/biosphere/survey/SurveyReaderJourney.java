package com.conval.converttable.biosphere.survey;
import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.guide.GuideScreen;
import com.conval.converttable.biosphere.registry.*;
import com.conval.converttable.biosphere.altar.AltarEntity;
import com.conval.converttable.biosphere.escort.EscortLedger;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.level.block.Blocks;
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
            var altar=root.south(3);var room=root.east(2);var wall=room.south(5);
            s.runOnServer(g->{var l=g.overworld();for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)l.setBlockAndUpdate(altar.offset(x,-1,z),Blocks.SNOW_BLOCK.defaultBlockState());
                l.setBlockAndUpdate(altar.offset(3,-1,0),Blocks.ICE.defaultBlockState());l.setBlockAndUpdate(altar,FrostRegistry.ALTAR.defaultBlockState());
                var a=(AltarEntity)l.getBlockEntity(altar);a.setItem(0,KeyCatalog.BOUGHBOUND_REVERIE.displayStack());a.setItem(2,KeyCatalog.UNWROUGHT_FACET.displayStack());});
            c.waitFor(mc->mc.level.getBlockState(altar).is(FrostRegistry.ALTAR)&&mc.player.getMainHandItem().is(FrostRegistry.WAND),250);
            c.runOnClient(mc->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(altar),Direction.UP,altar,false)));
            var bound=new UUID[1];
            s.waitFor(g->{var p=g.getPlayerList().getPlayers().getFirst();var bond=EscortLedger.of(g.overworld()).active(p.getUUID());if(bond==null)return false;
                bound[0]=bond.spirit();var adv=g.getAdvancements().get(ConvertTable.id("snowline/summon"));
                ok(adv!=null&&p.getAdvancements().getOrStartProgress(adv).isDone(),"actual altar action taught summon");return true;},400);
            for(int tryUse=0;tryUse<24&&!c.computeOnClient(mc->mc.level.getBlockState(root).is(FrostRegistry.CORE));tryUse++){
                c.runOnClient(mc->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(root.below()).add(0,.5,0),Direction.UP,root.below(),false)));
                c.waitTicks(8);
            }
            c.waitFor(mc->mc.level.getBlockEntity(root) instanceof CoreEntity,350);
            s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();ok(EscortLedger.of(g.overworld()).active(p.getUUID())==null,"actual wand planted and settled its owner’s escort");});
            s.runOnServer(g->{var l=g.overworld();for(int x=-5;x<=5;x++)for(int y=-4;y<=4;y++)for(int z=-5;z<=5;z++)
                if(Math.abs(x)==5||Math.abs(y)==4||Math.abs(z)==5)l.setBlockAndUpdate(room.offset(x,y,z),Blocks.GLASS.defaultBlockState());
                var core=(CoreEntity)l.getBlockEntity(root);core.setItem(0,new ItemStack(Items.WHEAT_SEEDS));
                // A test-injected physical output recognizes an existing harvest, not a claim that it was organically grown in this journey.
                core.setItem(1,KeyCatalog.BOUGHBOUND_REVERIE.displayStack());});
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
            c.getInput().lookAt(root);
            c.waitFor(mc->LensOverlay.visible().flatMap(SurveyPacket.Field::contours).map(z->z.state()==SurveyContours.State.READY&&!z.segments().isEmpty()).orElse(false),1100);
            shot(c,"offhand-survey");
            c.waitFor(mc->LensOverlay.visible().map(f->f.seal().equals("CLOSED")).orElse(false),1500);
            for(var stone:List.of(root.west(),root.north())){
                var socket=UUID.randomUUID();
                s.runOnServer(g->g.overworld().setBlockAndUpdate(stone,FrostRegistry.WARD.defaultBlockState()));
                s.waitFor(g->{var l=g.overworld();var p=g.getPlayerList().getPlayers().getFirst();var box=(CoreEntity)l.getBlockEntity(root);
                    var phase=BiosphereApi.inspect(l,box.coreId()).orElseThrow();
                    var outcome=BiosphereApi.placeStone(p,socket,box.coreId(),phase.revision(),stone,BiosphereApi.Stone.WARD);
                    if(outcome.equals("WAITING_IO")||outcome.equals("UNSUITABLE_SITE"))return false;
                    ok(outcome.equals("OK"),"actual ward fixture "+outcome);return true;},900);
            }
            c.waitFor(mc->LensOverlay.visible().map(f->f.wards()==2).orElse(false),400);
            shot(c,"two-wards");
            s.runOnServer(g->g.overworld().setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState()));
            c.waitFor(mc->LensOverlay.visible().map(f->f.holes().stream().anyMatch(h->h.pos().equals(wall))).orElse(false),2200);
            c.getInput().lookAt(wall);shot(c,"breach-live");
            c.runOnClient(mc->mc.options.screenEffectScale().set(0.0));shot(c,"breach-reduced");
            c.runOnClient(mc->mc.options.screenEffectScale().set(1.0));
            c.waitFor(mc->LensOverlay.visible().flatMap(SurveyPacket.Field::contours).filter(v->v.state()==SurveyContours.State.READY)
                    .map(v->v.segments().stream().map(SurveyContours.Segment::ring).distinct().count()==3).orElse(false),900);
            var measured=c.computeOnClient(mc->LensOverlay.visible().orElseThrow().contours().orElseThrow());
            var counts=new int[3];for(var edge:measured.segments())counts[edge.ring()]++;
            ConvertTable.LOGGER.info("SUR_NATIVE_CONTOUR actual {} segments; outer/middle/inner {}/{}/{}; absolute origin {}; masks unloaded/cold/unobserved/clipped/window {}/{}/{}/{}/{}",
                    measured.segments().size(),counts[0],counts[1],counts[2],measured.origin(),measured.unloadedMask(),measured.coldMask(),measured.unobservedMask(),measured.clippedMask(),measured.windowMask());
            c.runOnClient(mc->{float normal=mc.player.getFieldOfViewModifier(true,1);mc.gameMode.useItem(mc.player,InteractionHand.OFF_HAND);
                ok(mc.player.isUsingItem(),"real active use");float raised=mc.player.getFieldOfViewModifier(true,1);
                ok(raised<normal*.7,"native raised field of view "+normal+" -> "+raised);
                ConvertTable.LOGGER.info("SUR_NATIVE_FOV {} -> {}",normal,raised);mc.gameMode.releaseUsingItem(mc.player);});
            shot(c,"equipped-same-camera");
            var recorded=c.computeOnClient(mc->LensOverlay.lastReply);
            ok(recorded!=null&&recorded.field().isPresent(),"record actual decoded server frame before unequip");
            s.runOnServer(g->g.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY));
            c.waitFor(mc->mc.player.getOffhandItem().isEmpty(),250);ok(!c.computeOnClient(mc->LensOverlay.active()||LensOverlay.visible().isPresent()),"no geometry/HUD on stow");
            shot(c,"stowed-same-camera");
            long oldStowed=c.computeOnClient(mc->LensOverlay.lateWhileStowed);
            s.runOnServer(g->ServerPlayNetworking.send(g.getPlayerList().getPlayers().getFirst(),recorded));
            c.waitFor(mc->LensOverlay.lateWhileStowed>oldStowed,200);
            ok(!c.computeOnClient(mc->LensOverlay.active()||LensOverlay.visible().isPresent()),"actually delivered late reply cannot reinstate stowed view");
            var last=new long[]{Long.MIN_VALUE};s.runOnServer(g->last[0]=Observation.lastLookTick(g.getPlayerList().getPlayers().getFirst()));
            c.waitTicks(34);
            s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();ok(Observation.lastLookTick(p)==last[0],"no idle polling while stowed");
                p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FrostRegistry.SURVEY));});
            c.waitFor(mc->LensOverlay.visible().isPresent()&&LensOverlay.lastReply!=null&&LensOverlay.lastReply.session()!=recorded.session(),300);
            long oldEpoch=c.computeOnClient(mc->LensOverlay.lateFromSession);
            s.runOnServer(g->ServerPlayNetworking.send(g.getPlayerList().getPlayers().getFirst(),recorded));
            c.waitFor(mc->LensOverlay.lateFromSession>oldEpoch,200);
            ok(c.computeOnClient(mc->LensOverlay.lastReply.session()!=recorded.session()),"new equip generation kept after replay");
            ConvertTable.LOGGER.info("SUR_NATIVE_LATE genuine recorded S2C payload delivered after stow and in next equip epoch, both ignored; 34 idle ticks without requests");
            s.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();for(String id:List.of("root","read","summon","lens","inspect","enclose","climate","yield")){
                var entry=g.getAdvancements().get(ConvertTable.id("snowline/"+id));ok(entry!=null&&p.getAdvancements().getOrStartProgress(entry).isDone(),"real journey award "+id);}});
            ConvertTable.LOGGER.info("SUR_NATIVE_ADVANCEMENTS 8/8 observed root, read, summon, lens, inspect, enclose, climate, yield; test-seeded physical harvest slot");
            ViewerProof.in(c);
            var mods=net.fabricmc.loader.api.FabricLoader.getInstance();
            if(!mods.isModLoaded("jei")&&!mods.isModLoaded("roughlyenoughitems"))
                com.conval.converttable.biosphere.guide.LiveGuideWitness.run(c,s);
            ConvertTable.LOGGER.info("SUR_NATIVE_READER book hand + table N/E/S/W, five woodcuts, dynamic key spread, saved page {}, offhand, zoom, no stow residue",remembered);
        }
        c.waitTicks(3);ok(!c.computeOnClient(mc->LensOverlay.active()||LensOverlay.visible().isPresent()),"no marks after leaving world");
    }
}
