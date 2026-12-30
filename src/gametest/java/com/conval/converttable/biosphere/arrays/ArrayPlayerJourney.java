package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.registry.FrostRegistry;
import com.example.converttable.ConvertTable;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;

/**
 * Desktop front-door capture. Physical bloom/economy is tested separately on a dedicated server.
 */
public final class ArrayPlayerJourney implements FabricClientGameTest {
  private static void check(boolean ok, String why) {
    if (!ok) throw new AssertionError(why);
  }

  private static void shot(ClientGameTestContext c, String label) {
    c.waitTicks(5);
    c.takeScreenshot(TestScreenshotOptions.of("arrays-" + label));
  }

  private static void open(ClientGameTestContext c, BlockPos p) {
    c.runOnClient(
        mc ->
            mc.gameMode.useItemOn(
                mc.player,
                InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(p).add(0, 0, .5), Direction.SOUTH, p, false)));
    c.waitFor(mc -> mc.gui.screen() instanceof HarvestScreen, 350);
  }

  private static void lang(ClientGameTestContext c, String code) {
    c.runOnClient(
        mc -> {
          mc.options.languageCode = code;
          mc.getLanguageManager().setSelected(code);
        });
    var reload = c.computeOnClient(mc -> mc.reloadResourcePacks());
    c.waitFor(mc -> reload.isDone(), 900);
    reload.join();
    c.waitFor(mc -> mc.gui.overlay() == null, 800);
  }

  @Override
  public void runTest(ClientGameTestContext c) {
    c.runOnClient(
        mc -> {
          mc.options.guiScale().set(2);
          mc.options.renderDistance().set(3);
          mc.options.simulationDistance().set(5);
          ConvertTable.LOGGER.info(
              "ARR_RENDERER {}",
              com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo());
        });
    lang(c, "zh_cn");
    try (var world = c.worldBuilder().create()) {
      var sv = world.getServer();
      var h = new BlockPos(0, 144, 0);
      sv.runCommand("time set noon");
      sv.runCommand("gamerule advance_time false");
      sv.runCommand("weather clear");
      sv.runCommand("fill -5 143 -4 5 143 7 minecraft:polished_deepslate");
      sv.runCommand("gamemode survival @a");
      sv.runCommand("tp @a 0.5 144.0 3.3 180 16");
      sv.runOnServer(
          g -> {
            var p = g.getPlayerList().getPlayers().getFirst();
            var l = p.level();
            var blocks =
                java.util.List.of(
                    FrostRegistry.HARVESTER,
                    FrostRegistry.HASTE,
                    FrostRegistry.BRAKE,
                    FrostRegistry.WARD);
            var offsets = java.util.List.of(h, h.west(1), h.west(2), h.east(1));
            for (int i = 0; i < 4; i++) {
              var pos = offsets.get(i);
              var below = pos.below();
              p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(blocks.get(i).asItem()));
              check(
                  p.getMainHandItem()
                      .useOn(
                          new UseOnContext(
                              p,
                              InteractionHand.MAIN_HAND,
                              new BlockHitResult(
                                  Vec3.atCenterOf(below).add(0, .49, 0),
                                  Direction.UP,
                                  below,
                                  false)))
                      .consumesAction(),
                  "physical placement #" + i);
            }
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            p.getInventory().setItem(9, new ItemStack(Items.DANDELION, 4));
          });
      c.waitFor(
          mc ->
              mc.level != null
                  && mc.level.getBlockEntity(h) instanceof HarvestEntity
                  && mc.player.getMainHandItem().isEmpty(),
          500);
      c.getInput().lookAt(h);
      shot(c, "01-instruments-daylight");
      open(c, h);
      c.waitFor(mc -> mc.player.containerMenu.getSlot(10).getItem().is(Items.DANDELION), 350);
      shot(c, "02-empty-zh");
      c.runOnClient(
          mc ->
              mc.gameMode.handleContainerInput(
                  mc.player.containerMenu.containerId,
                  10,
                  0,
                  ContainerInput.QUICK_MOVE,
                  mc.player));
      c.waitFor(
          mc ->
              mc.player.containerMenu.getSlot(0).getItem().getCount() == 1
                  && mc.player.containerMenu.getSlot(10).getItem().getCount() == 3,
          300);
      shot(c, "03-sample-zh");
      c.runOnClient(mc -> mc.player.closeContainer());
      c.waitFor(
          mc ->
              mc.gui.screen() == null
                  && ((HarvestEntity) mc.level.getBlockEntity(h)).getItem(0).is(Items.DANDELION),
          350);
      sv.runCommand("tp @a 1.55 144.0 2.45 145 21");
      c.getInput().lookAt(h);
      shot(c, "04-physical-sample");
      lang(c, "en_us");
      open(c, h);
      shot(c, "05-sample-en");
      c.runOnClient(
          mc ->
              mc.gameMode.handleContainerInput(
                  mc.player.containerMenu.containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player));
      c.waitFor(mc -> mc.player.containerMenu.getSlot(0).getItem().isEmpty(), 300);
      sv.waitFor(g -> ((HarvestEntity) g.overworld().getBlockEntity(h)).getItem(0).isEmpty(), 350);
      c.runOnClient(mc -> mc.player.closeContainer());
      c.waitFor(
          mc ->
              mc.gui.screen() == null
                  && ((HarvestEntity) mc.level.getBlockEntity(h)).getItem(0).isEmpty(),
          350);
      shot(c, "06-removed-sample");
      // Closed native enclosure and a newly established real core, after the four authorized
      // placements.
      lang(c, "zh_cn");
      var root = h.north(2);
      sv.runOnServer(
          g -> {
            var l = g.overworld();
            for (int x = -6; x <= 6; x++)
              for (int z = -6; z <= 6; z++)
                for (int y = -2; y <= 4; y++)
                  if (Math.abs(x) == 6 || Math.abs(z) == 6 || y == -2 || y == 4)
                    l.setBlockAndUpdate(h.offset(x, y, z), Blocks.GLASS.defaultBlockState());
          });
      sv.runCommand("tp @a 0.5 144.0 0.25 180 15");
      var seed = UUID.randomUUID();
      var escort = UUID.randomUUID();
      sv.runOnServer(
          g ->
              g.getPlayerList()
                  .getPlayers()
                  .getFirst()
                  .setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FrostRegistry.WAND)));
      sv.waitFor(
          g -> {
            var p = g.getPlayerList().getPlayers().getFirst();
            String receipt = BiosphereApi.seed(p, seed, escort, root);
            if (receipt.equals("WAITING_IO")) return false;
            check(receipt.equals("OK"), "seed " + receipt);
            return true;
          },
          650);
      sv.runOnServer(
          g ->
              g.getPlayerList()
                  .getPlayers()
                  .getFirst()
                  .setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
      sv.waitFor(
          g -> {
            var l = g.overworld();
            return ((HarvestEntity) l.getBlockEntity(h)).status() == ArrayState.Status.NO_SAMPLE
                && ((StoneEntity) l.getBlockEntity(h.west(2))).status() == ArrayState.Status.SLOW
                && ((StoneEntity) l.getBlockEntity(h.east(1))).status() == ArrayState.Status.ACTIVE;
          },
          1500);
      sv.runCommand("tp @a 1.55 144.0 2.45 145 21");
      c.getInput().lookAt(h);
      c.waitFor(mc -> ((HarvestEntity) mc.level.getBlockEntity(h)).getItem(0).isEmpty(), 300);
      shot(c, "07-owned-instruments");
      open(c, h);
      c.waitFor(
          mc -> {
            var m = (HarvestMenu) mc.player.containerMenu;
            return root.equals(m.home()) && m.status() == ArrayState.Status.NO_SAMPLE;
          },
          350);
      shot(c, "08-owned-zh");
      c.runOnClient(
          mc ->
              mc.gameMode.handleContainerInput(
                  mc.player.containerMenu.containerId,
                  10,
                  0,
                  ContainerInput.QUICK_MOVE,
                  mc.player));
      c.waitFor(
          mc -> ((HarvestMenu) mc.player.containerMenu).status() == ArrayState.Status.SPROUTING,
          400);
      shot(c, "09-waiting-for-beds");
      c.runOnClient(mc -> mc.player.closeContainer());
      sv.runCommand("tp @a -1.05 144.0 2.3 160 16");
      c.waitFor(mc -> mc.gui.screen() == null && Math.abs(mc.player.getX() + 1.05) < .2, 350);
      c.waitTicks(8);
      sv.runOnServer(
          g -> {
            var p = g.getPlayerList().getPlayers().getFirst();
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var a = (StoneEntity) p.level().getBlockEntity(h.west(2));
            ConvertTable.LOGGER.info(
                "ARR click audit: pre {} {} {} {}",
                p.position(),
                p.getMainHandItem(),
                a.status(),
                a.visual());
          });
      c.waitFor(mc -> mc.player.getMainHandItem().isEmpty(), 300);
      var brake = h.west(2);
      c.getInput().lookAt(brake);
      c.runOnClient(
          mc ->
              mc.gameMode.useItemOn(
                  mc.player,
                  InteractionHand.MAIN_HAND,
                  new BlockHitResult(
                      Vec3.atBottomCenterOf(brake).add(0, .25, 0), Direction.UP, brake, false)));
      c.waitTicks(30);
      sv.runOnServer(
          g -> {
            var a = (StoneEntity) g.overworld().getBlockEntity(brake);
            ConvertTable.LOGGER.info(
                "ARR click audit: post {} {} {}", a.status(), a.visual(), a.binding());
          });
      c.waitFor(
          mc -> ((StoneEntity) mc.level.getBlockEntity(brake)).visual().equals("frozen"), 450);
      shot(c, "10-frozen-world");
      c.runOnClient(
          mc ->
              mc.gameMode.useItemOn(
                  mc.player,
                  InteractionHand.MAIN_HAND,
                  new BlockHitResult(
                      Vec3.atBottomCenterOf(brake).add(0, .25, 0), Direction.UP, brake, false)));
      c.waitFor(mc -> ((StoneEntity) mc.level.getBlockEntity(brake)).visual().equals("slow"), 450);
      shot(c, "11-thawed-world");
      ConvertTable.LOGGER.info(
          "ARR_NATIVE_JOURNEY four ordinary BlockItem placements; public empty machine -> owner"
              + " registered -> GUI 4 to 1+3 -> front tracker actual sample -> take returns and"
              + " display disappears, zh/en.");
    }
  }
}
