package com.example.converttable;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Repeatable daylight views of a real jam and delivery. The original working display is restored. */
final class PixelGalleryStudy {
    private PixelGalleryStudy() {}

    static void capture(ClientGameTestContext context, TestServerContext server, BlockPos pos) {
        context.runOnClient(mc -> {
            for (var type : java.util.List.of(PixelParticles.FROST, PixelParticles.LEAF, PixelParticles.RITE, PixelParticles.EMBER,
                    PixelParticles.PHASE, PixelParticles.SOUL, PixelParticles.GEODE)) {
                String path = BuiltInRegistries.PARTICLE_TYPE.getKey(type).getPath();
                for (int cel = 0; cel < 3; cel++) {
                    var id = ConvertTable.id(path + "_" + cel);
                    var sprite = mc.getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_PARTICLES, id)).contents();
                    if (!sprite.name().equals(id) || sprite.width() != 8 || sprite.height() != 8)
                        throw new AssertionError("Missing native particle cell " + id);
                }
            }
            var tile = ConvertTable.id("block/ritual/inlay");
            if (!mc.getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, tile)).contents().name().equals(tile))
                throw new AssertionError("Missing workstation inlay material");
            ConvertTable.LOGGER.info("PIXEL_ATLAS_PASS: 21 authored particle cells and the workstation material resolved on the GPU atlas");
        });
        var saved = server.computeOnServer(game -> {
            var level = game.overworld();
            var table = (ConversionTableBlockEntity) level.getBlockEntity(pos);
            var previous = table.saveWithFullMetadata(game.registryAccess());
            var study = new ConversionTableBlockEntity(pos, table.getBlockState());
            level.removeBlockEntity(pos);
            level.setBlockEntity(study);
            study.setItem(0, new ItemStack(Items.OAK_PLANKS));
            study.setItem(1, new ItemStack(Items.CHORUS_FRUIT));
            study.setItem(2, new ItemStack(Items.STONE));
            study.target = BuiltInRegistries.ITEM.getKey(Items.BIRCH_PLANKS);
            study.convert(false, game.getPlayerList().getPlayers().getFirst());
            return previous;
        });
        try {
            server.runCommand("time set 3000");
            server.runCommand("gamemode survival @a");
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
            FrostGalleryGameTest.lookFrom(server, 39.73, 141.40, 27.57, 38.5, 141.63, 24.5);
            context.waitFor(mc -> mc.level.getBlockEntity(pos) instanceof ConversionTableBlockEntity t
                && t.worldView().status() == 6 && t.worldView().progress() == 40 && mc.player.getMainHandItem().isEmpty(), 200);
            context.takeScreenshot(TestScreenshotOptions.of("pixel-study-01-blocked").withSize(1440, 900));
            long time = context.computeOnClient(mc -> mc.level.getGameTime());
            deliveryFrame(context, "jam", time);
            useOutlet(context, pos);
            context.waitFor(mc -> mc.level.getBlockEntity(pos) instanceof ConversionTableBlockEntity t
                && mc.player.getMainHandItem().is(Items.STONE) && t.worldView().phase() == 15 && t.getItem(2).is(Items.BIRCH_PLANKS), 100);
            context.takeScreenshot(TestScreenshotOptions.of("pixel-study-02-delivery").withSize(1440, 900));
            for (int i = 0; i < 6; i++) {
                deliveryFrame(context, "release-" + i, time);
                context.waitTicks(1);
            }
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
            context.waitFor(mc -> mc.player.getMainHandItem().isEmpty(), 60);
            useOutlet(context, pos);
            context.waitFor(mc -> mc.player.getMainHandItem().is(Items.BIRCH_PLANKS)
                && mc.level.getBlockEntity(pos) instanceof ConversionTableBlockEntity t && t.getItem(2).isEmpty(), 100);
            context.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
            context.waitTicks(5);
            deliveryFrame(context, "collected", time);
            context.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
            ConvertTable.LOGGER.info("PIXEL_DELIVERY_STUDY_PASS: the player removed the stone obstruction, received the paid birch output, and emptied the southwest socket");
            FrostGalleryGameTest.lookFrom(server, 38.5, 141.35, 28.05, 38.5, 142.65, 24.5);
            context.waitTicks(24);
            server.runCommand("item replace entity @a weapon.mainhand with convert_table:snow_rite_staff");
            context.waitFor(mc -> mc.player.getMainHandItem().is(SnowEcology.STAFF), 50);
            context.runOnClient(mc -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(pos).add(0, 1, 0), Direction.UP, pos, false)));
            context.waitFor(mc -> TuningOrbit.active(), 100);
            context.runOnClient(mc -> {
                var node = TuningOrbit.nodes().get(TuningOrbit.nodes().size()/2);
                var dir = node.position().subtract(mc.player.getEyePosition());
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dir.x, dir.z)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dir.y, Math.hypot(dir.x, dir.z))));
            });
            context.waitFor(mc -> TuningOrbit.focused() != null, 80);
            context.waitTicks(3);
            context.takeScreenshot(TestScreenshotOptions.of("pixel-study-03-tuning").withSize(1440, 900));
            ConvertTable.LOGGER.info("PIXEL_STATION_STUDY_PASS: native daylight render at blocked 40/40, paid 15 phase and focused selection");
        } finally {
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
            server.runOnServer(game -> {
                var level = game.overworld();
                var state = level.getBlockState(pos);
                var original = BlockEntity.loadStatic(pos, state, saved, game.registryAccess());
                if (!(original instanceof ConversionTableBlockEntity)) throw new AssertionError("Missing original workshop");
                level.removeBlockEntity(pos);
                level.setBlockEntity(original);
                level.sendBlockUpdated(pos, state, state, 3);
            });
        }
    }

    private static void useOutlet(ClientGameTestContext context, BlockPos table) {
        var outlet = new Vec3(table.getX()+.235, table.getY()+1, table.getZ()+.765);
        context.runOnClient(mc -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
            new BlockHitResult(outlet, Direction.UP, table, false)));
    }

    private static void deliveryFrame(ClientGameTestContext context, String suffix, long origin) {
        String name = "pixel-delivery-" + suffix;
        long tick = context.computeOnClient(mc -> mc.level.getGameTime()) - origin;
        context.takeScreenshot(TestScreenshotOptions.of(name).withSize(1440, 900));
        ConvertTable.LOGGER.info("PIXEL_DELIVERY_FRAME {} {}", name, tick);
    }
}
