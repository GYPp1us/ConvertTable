package com.example.converttable;

import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Photograph an actual paid snow rite on a temporary cutting of the gallery's cultivated scar. */
final class FrostGalleryRitePhoto {
    private static volatile BlockPos filming;
    private static volatile boolean received;
    private static volatile boolean receivedPixelFlake;
    private record Scenery(BlockState soil, BlockState cover, BlockState ice, BlockState light) {}
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private FrostGalleryRitePhoto() {}

    static void observeParticle(ClientboundLevelParticlesPacket packet) {
        BlockPos pos = filming;
        if (pos != null && packet.particle().getType() == PixelParticles.RITE
                && Math.abs(packet.x() - pos.getX() - .5) < 2 && Math.abs(packet.z() - pos.getZ() - .5) < 2
                && Math.hypot(packet.x()-pos.getX()-.5,packet.z()-pos.getZ()-.5) > .2)
            receivedPixelFlake = true;
        if (pos != null && packet.particle().getType() == PixelParticles.RITE && packet.count() == 1 &&
                Math.abs(packet.x() - pos.getX() - .5) < .001 && Math.abs(packet.z() - pos.getZ() - .5) < .001 &&
                Math.abs(packet.y() - pos.getY() - 1.58) < .001) received = true;
    }

    static void capture(ClientGameTestContext context, TestServerContext server, BlockPos original) {
        BlockPos plot = original.south(), ice = plot.west(2), light = ice.above();
        Scenery scenery = server.computeOnServer(game -> {
            var level = game.overworld();
            var scar = (FrostHabitatBlockEntity) level.getBlockEntity(original);
            if (scar.stage() != FrostHabitatBlockEntity.SCAR) throw new AssertionError("The cultivated gallery scar was lost");
            var previous = new Scenery(level.getBlockState(plot), level.getBlockState(plot.above()),
                level.getBlockState(ice), level.getBlockState(light));
            level.setBlock(plot, scar.getBlockState(), UPDATE);
            var copy = BlockEntity.loadStatic(plot, scar.getBlockState(), scar.saveWithFullMetadata(game.registryAccess()), game.registryAccess());
            if (!(copy instanceof FrostHabitatBlockEntity)) throw new AssertionError("Could not copy the cultivated scar");
            level.setBlockEntity(copy);
            level.setBlock(plot.above(), Blocks.AIR.defaultBlockState(), UPDATE);
            level.setBlock(ice, Blocks.PACKED_ICE.defaultBlockState(), UPDATE);
            level.setBlock(light, Blocks.LANTERN.defaultBlockState(), UPDATE);
            return previous;
        });
        server.runCommand("time set 12600");
        server.runCommand("gamemode survival @a");
        server.runCommand("tp @a 44.74 141.1 44.12 176.5 12");
        server.runCommand("item replace entity @a weapon.mainhand with convert_table:snow_rite_staff");
        server.runCommand("item replace entity @a weapon.offhand with minecraft:snowball");
        var sneak = context.computeOnClient(mc -> mc.options.keyShift);
        context.runOnClient(mc -> {
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            mc.gui.toastManager().clear();
            mc.gui.hud.getChat().clearMessages(false);
        });
        context.getInput().holdKey(sneak);
        try {
            context.waitFor(mc -> mc.player.isShiftKeyDown() && mc.player.getMainHandItem().is(SnowEcology.STAFF)
                && mc.player.getOffhandItem().is(Items.SNOWBALL) && mc.level.getBlockEntity(plot) instanceof FrostHabitatBlockEntity h
                && h.stage() == FrostHabitatBlockEntity.SCAR, 160);
            context.waitTicks(8);
            received = false;
            receivedPixelFlake = false;
            filming = plot;
            context.runOnClient(mc -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(plot).add(0, .5, 0), Direction.UP, plot, false)));
            context.waitFor(mc -> received && receivedPixelFlake && mc.level.getBlockEntity(plot) instanceof FrostHabitatBlockEntity h
                && h.riteStartedAt() >= 0 && h.stage() == FrostHabitatBlockEntity.AWAKE && h.fertility() == 68, 120);
            long start = context.computeOnClient(mc -> mc.level.getGameTime());
            for (int frame = 0; frame < 20; frame++) {
                String name = "gallery-06-snow-rite-" + String.format(Locale.ROOT, "%02d", frame);
                long tick = context.computeOnClient(mc -> mc.level.getGameTime()) - start;
                context.takeScreenshot(TestScreenshotOptions.of(name).withSize(1440, 900));
                ConvertTable.LOGGER.info("FROST_RITE_FRAME {} {}", name, tick);
                if (tick >= 40) break;
                context.waitTicks(1);
            }
            server.runOnServer(game -> {
                var visitor = game.getPlayerList().getPlayers().getFirst();
                var habitat = (FrostHabitatBlockEntity) game.overworld().getBlockEntity(plot);
                if (!visitor.getOffhandItem().isEmpty() || habitat.stage() != FrostHabitatBlockEntity.AWAKE || habitat.fertility() != 68)
                    throw new AssertionError("Photographed ritual did not spend precisely one snowball for restored soil");
            });
        } finally {
            filming = null;
            context.getInput().releaseKey(sneak);
            server.runOnServer(game -> {
                var level = game.overworld();
                level.setBlock(plot, scenery.soil(), UPDATE);
                level.setBlock(plot.above(), scenery.cover(), UPDATE);
                level.setBlock(ice, scenery.ice(), UPDATE);
                level.setBlock(light, scenery.light(), UPDATE);
                if (!(level.getBlockEntity(original) instanceof FrostHabitatBlockEntity habitat) || habitat.stage() != FrostHabitatBlockEntity.SCAR)
                    throw new AssertionError("Gallery's playable scar was not preserved");
            });
            context.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        }
        ConvertTable.LOGGER.info("FROST_GALLERY_RITE_PASS: paid survival repair restored 68 fertility; the client received the central ice crystal and outlying custom rite flakes; original scar retained");
    }
}
