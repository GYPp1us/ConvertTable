package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.*;
import java.util.*;

/** Real SDL client, vanilla menu clicks, registered payloads, and a live integrated server.
 * The two starting slates are explicitly a collection fixture, not a claim of their generation. */
public final class ClimatePlayerJourney implements FabricClientGameTest {
    static void check(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    static void shot(ClientGameTestContext c,String name){c.waitTicks(3);c.takeScreenshot(TestScreenshotOptions.of("climate-"+name));}
    static void open(ClientGameTestContext c,BlockPos root){
        c.runOnClient(mc->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(root).add(0,0,.5),Direction.SOUTH,root,false)));
        c.waitFor(mc->mc.gui.screen() instanceof ClimateScreen,400);
    }
    static void shift(ClientGameTestContext c,int slot){
        c.runOnClient(mc->mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId,slot,0,ContainerInput.QUICK_MOVE,mc.player));
    }
    public void runTest(ClientGameTestContext c){
        c.runOnClient(mc->{
            mc.options.guiScale().set(2);mc.options.renderDistance().set(3);mc.options.simulationDistance().set(5);
            mc.options.languageCode="zh_cn";mc.getLanguageManager().setSelected("zh_cn");
            ConvertTable.LOGGER.info("CLIMATE_NATIVE_DEVICE {}",com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo());
        });
        var reload=c.computeOnClient(mc->mc.reloadResourcePacks());c.waitFor(mc->reload.isDone(),800);reload.join();
        try(var world=c.worldBuilder().create()){
            var server=world.getServer();var root=new BlockPos(0,139,0);
            server.runCommand("time set noon");server.runCommand("gamerule advance_time false");server.runCommand("weather clear");
            server.runCommand("fill -5 138 -5 5 138 7 minecraft:polished_deepslate");
            server.runCommand("tp @a 1.65 139.05 2.65 153 24");server.runCommand("gamemode survival @a");
            server.runOnServer(g->{var l=g.overworld();l.setBlockAndUpdate(root,FrostRegistry.CORE.defaultBlockState());});
            c.waitFor(mc->mc.level!=null&&mc.level.getBlockEntity(root) instanceof CoreEntity,300);
            c.getInput().lookAt(root);c.waitTicks(12);shot(c,"01-idle-unbound");
            server.runOnServer(g->{var l=g.overworld();l.removeBlock(root,false);
                var p=g.getPlayerList().getPlayers().getFirst();p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FrostRegistry.WAND));});
            var op=UUID.randomUUID();var escort=UUID.randomUUID();
            server.waitFor(g->{var p=g.getPlayerList().getPlayers().getFirst();String r=BiosphereApi.seed(p,op,escort,root);
                if(r.equals("WAITING_IO"))return false;check(r.equals("OK"),"seed "+r);return true;},500);
            server.runOnServer(g->{var p=g.getPlayerList().getPlayers().getFirst();
                var stack=new ItemStack(Items.WHEAT_SEEDS,4);stack.set(DataComponents.CUSTOM_NAME,Component.literal("留种"));
                p.getInventory().setItem(9,stack);p.getInventory().setItem(10,new ItemStack(Items.PINK_TULIP,3));
                p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            });
            c.waitFor(mc->mc.player.getMainHandItem().isEmpty()&&ArmillaryClient.sample(mc.level,root)!=null,500);
            c.waitFor(mc->ArmillaryClient.sample(mc.level,root).style().pose()==ArmillaryState.Pose.EXPANDING,400);
            shot(c,"02-growing-world");open(c,root);
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).getSlot(2).getItem().is(Items.WHEAT_SEEDS),300);
            c.runOnClient(mc->{var m=(ClimateMenu)mc.player.containerMenu;check(m.slots.size()==38,"real 38 slots");check(m.opening.book().pools().size()==16,"16 real groups");});
            shot(c,"03-unlocked-desk");shift(c,2);
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).view().key().equals("minecraft:wheat_seeds"),300);
            c.runOnClient(mc->{var m=(ClimateMenu)mc.player.containerMenu;
                check(m.getSlot(0).getItem().getCount()==1&&m.getSlot(2).getItem().getCount()==3,"one of four keys");
                check(m.getSlot(0).getItem().getHoverName().getString().equals("留种"),"named key round-trip");
            });shot(c,"04-locked-plains");
            c.clickScreenButton("下一个场地");
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).view().feedback().equals("KEY_MISMATCH"),300);
            shot(c,"05-remove-key-first");shift(c,0);
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).view().key().isEmpty(),300);
            c.clickScreenButton("下一个场地");
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).view().pool().equals("bloom"),500);
            shift(c,3);
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).view().biome().equals("minecraft:cherry_grove")
                    &&((ClimateMenu)mc.player.containerMenu).view().key().equals("minecraft:pink_tulip"),300);
            shot(c,"06-highland-cherry"); 
            server.runOnServer(g->{
                var p=g.getPlayerList().getPlayers().getFirst();var l=g.overworld();var box=(CoreEntity)l.getBlockEntity(root);
                var s=BiosphereApi.inspect(l,box.coreId()).orElseThrow();
                check(s.pool().equals("bloom")&&s.key().equals("minecraft:pink_tulip")&&s.target().equals("minecraft:cherry_grove"),"server and client agree");
                p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FrostRegistry.WAND));
            });
            c.clickScreenButton("建设生态床");c.clickScreenButton("预览");shot(c,"07-explicit-bed-preview");
            c.clickScreenButton("确认一格");
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).view().feedback().equals("BED_OK"),400);
            c.clickScreenButton("返回");
            server.runOnServer(g->{var box=(CoreEntity)g.overworld().getBlockEntity(root);box.setItem(1,KeyCatalog.BOUGHBOUND_REVERIE.displayStack().copyWithCount(2));});
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).getSlot(1).getItem().getCount()==2,200);
            shot(c,"08-output-collection-fixture");
            server.runOnServer(g->g.overworld().setBlockAndUpdate(root.below(),Blocks.HOPPER.defaultBlockState()));
            c.waitFor(mc->((ClimateMenu)mc.player.containerMenu).getSlot(1).getItem().isEmpty(),400);
            server.runOnServer(g->{var h=(HopperBlockEntity)g.overworld().getBlockEntity(root.below());check(h.getItem(0).getCount()==2,"genuine hopper output");});
            c.runOnClient(mc->mc.player.closeContainer());c.waitFor(mc->!(mc.gui.screen() instanceof ClimateScreen),150);
            c.runOnClient(mc->mc.options.screenEffectScale().set(0.0));shot(c,"09-quiet-motion");
            c.runOnClient(mc->mc.options.screenEffectScale().set(1.0));
            ConvertTable.LOGGER.info("CLIMATE_JOURNEY_PASS real menu, physical key 4→3+1, rejected mismatch, confirmed new family, retained named key, exact 1-cell authorization, hopper 2→0, quiet motion.");
        }
    }
}
