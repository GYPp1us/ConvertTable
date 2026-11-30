package com.example.converttable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Same daylight camera for full stock, two harvests, and the scar after the third. */
final class PixelHarvestStudy {
    private PixelHarvestStudy() {}

    private record Visitor(Mob mob, Vec3 position, Vec3 motion, float yaw, float pitch, boolean noAi) {}
    private record Snapshot(BlockState soil, CompoundTag data, BlockPos bush, BlockState berries,
            int fertility, List<ItemStack> inventory, List<Visitor> visitors, Map<BlockPos,Integer> stages,
            Vec3 camera, float yaw, float pitch) {}

    static void capture(ClientGameTestContext context, TestServerContext server, BlockPos plot) {
        var saved = server.computeOnServer(game -> {
            var level = game.overworld();
            var player = game.getPlayerList().getPlayers().getFirst();
            var habitat = (FrostHabitatBlockEntity)level.getBlockEntity(plot);
            if (!player.gameMode.isSurvival() || habitat == null || habitat.stage() != FrostHabitatBlockEntity.REFUGE
                    || habitat.condensates() != 3 || habitat.bushPosition() == null)
                throw new AssertionError("The harvest series requires the gallery's fully stocked survival refuge");
            var inventory = new ArrayList<ItemStack>();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++)
                inventory.add(player.getInventory().getItem(i).copy());
            var visitors = new ArrayList<Visitor>();
            for (var mob : level.getEntitiesOfClass(Mob.class, new AABB(plot).inflate(3.5)))
                visitors.add(new Visitor(mob, mob.position(), mob.getDeltaMovement(), mob.getYRot(), mob.getXRot(), mob.isNoAi()));
            return new Snapshot(habitat.getBlockState(), habitat.saveWithFullMetadata(game.registryAccess()),
                habitat.bushPosition(), level.getBlockState(habitat.bushPosition()), habitat.fertility(), inventory,
                visitors, sampleStages(level, plot), player.position(), player.getYRot(), player.getXRot());
        });
        boolean hidden = context.computeOnClient(mc -> mc.gui.hud.isHidden());
        try {
            int before = server.computeOnServer(game -> {
                var player = game.getPlayerList().getPlayers().getFirst();
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                player.inventoryMenu.broadcastChanges();
                for (var visitor : saved.visitors()) {
                    visitor.mob().setNoAi(true);
                    visitor.mob().setDeltaMovement(Vec3.ZERO);
                    visitor.mob().snapTo(Vec3.atBottomCenterOf(plot.offset(-2, 1, 3)));
                }
                return player.getInventory().countItem(SnowEcology.TERROIR_CRYSTAL);
            });
            context.runOnClient(mc -> {
                if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
                mc.gui.toastManager().clear();
            });
            FrostGalleryGameTest.lookFrom(server, plot.getX()-.5, plot.getY()+1, plot.getZ()+3.5,
                plot.getX()+.5, plot.getY()+.99, plot.getZ()+.5);
            context.waitFor(mc -> hitsSoil(mc.hitResult, plot, mc.level.getBlockState(plot.above()))
                && mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().isEmpty(), 100);

            for (int step = 0; step <= 3; step++) {
                int stock = 3 - step;
                int expectedStage = stock == 0 ? FrostHabitatBlockEntity.SCAR : FrostHabitatBlockEntity.REFUGE;
                int fertility = saved.fertility() - 28 * step;
                int products = before + step;
                if (step > 0) {
                    context.runOnClient(mc -> {
                        if (!hitsSoil(mc.hitResult, plot, mc.level.getBlockState(plot.above())))
                            throw new AssertionError("The real player's crosshair left the harvest plot");
                        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, (BlockHitResult)mc.hitResult);
                    });
                }
                context.waitFor(mc -> mc.level.getBlockEntity(plot) instanceof FrostHabitatBlockEntity h
                    && h.stage() == expectedStage && h.condensates() == stock && h.fertility() == fertility
                    && mc.player.getInventory().countItem(SnowEcology.TERROIR_CRYSTAL) == products, 120);
                server.runOnServer(game -> {
                    var level = game.overworld();
                    var h = (FrostHabitatBlockEntity)level.getBlockEntity(plot);
                    var player = game.getPlayerList().getPlayers().getFirst();
                    if (h.stage() != expectedStage || h.condensates() != stock || h.fertility() != fertility
                            || player.getInventory().countItem(SnowEcology.TERROIR_CRYSTAL) != products
                            || stock == 0 && level.getBlockState(saved.bush()).getValue(SweetBerryBushBlock.AGE) != 0)
                        throw new AssertionError("Harvest conservation or berry regression failed at stock " + stock);
                });
                // Let harvest flakes expire. When several crystals orbit, photograph a separated projection.
                context.waitTicks(step == 0 ? 4 : 22);
                if (stock > 1) context.waitFor(mc -> separated(plot, mc.level.getGameTime()), 85);
                context.takeScreenshot(TestScreenshotOptions.of("pixel-stock-" + stock).withSize(1440, 900));
                ConvertTable.LOGGER.info("PIXEL_HARVEST_FRAME stock={} stage={} fertility={} received={}",
                    stock, expectedStage, fertility, step);
            }
        } finally {
            server.runOnServer(game -> restore(game.overworld(), game.getPlayerList().getPlayers().getFirst(), plot, saved));
            server.runCommand(String.format(Locale.ROOT, "tp @a %.5f %.5f %.5f %.4f %.4f",
                saved.camera().x, saved.camera().y, saved.camera().z, saved.yaw(), saved.pitch()));
            context.runOnClient(mc -> {
                mc.gui.hud.setOverlayMessage(Component.empty(), false);
                mc.gui.toastManager().clear();
                if (mc.gui.hud.isHidden() != hidden) mc.gui.hud.toggle();
            });
        }
        ConvertTable.LOGGER.info("PIXEL_HARVEST_STUDY_PASS: three survival clicks conserved three crystals, cost 28 soil fertility each and regressed mature berries; the refuge, visitors and inventory were restored");
    }

    private static boolean hitsSoil(HitResult target, BlockPos pos, BlockState cover) {
        return target instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
            && (block.getBlockPos().equals(pos) || block.getBlockPos().equals(pos.above()) && cover.is(Blocks.SNOW));
    }

    private static boolean separated(BlockPos pos, long tick) {
        double angle = (tick + Math.floorMod(pos.asLong(), 193)) * .022;
        // Camera looks along (1,-3). Three equidistant buds separate horizontally when one crosses that axis.
        return Math.abs(Math.sin(3 * (angle - Math.atan2(1,3) - Math.PI / 2))) < .32;
    }

    private static Map<BlockPos,Integer> sampleStages(ServerLevel level, BlockPos origin) {
        var stages = new HashMap<BlockPos,Integer>();
        for (int x = (origin.getX()-15)>>4; x <= (origin.getX()+15)>>4; x++)
            for (int z = (origin.getZ()-15)>>4; z <= (origin.getZ()+15)>>4; z++)
                for (var entry : level.getChunk(x,z).getBlockEntities().entrySet())
                    if (entry.getValue() instanceof FrostHabitatBlockEntity h) stages.put(entry.getKey(), h.stage());
        if (stages.size() != 6) throw new AssertionError("Expected the six original cultivated soil specimens");
        return stages;
    }

    private static void restore(ServerLevel level, ServerPlayer player, BlockPos plot, Snapshot saved) {
        level.setBlockAndUpdate(saved.bush(), saved.berries());
        level.setBlockAndUpdate(plot, saved.soil());
        var original = BlockEntity.loadStatic(plot, saved.soil(), saved.data(), level.registryAccess());
        if (!(original instanceof FrostHabitatBlockEntity h)) throw new AssertionError("Missing original refuge");
        level.removeBlockEntity(plot);
        level.setBlockEntity(h);
        level.sendBlockUpdated(plot, saved.soil(), saved.soil(), 3);
        for (int i = 0; i < saved.inventory().size(); i++)
            player.getInventory().setItem(i, saved.inventory().get(i).copy());
        player.inventoryMenu.broadcastChanges();
        for (var visitor : saved.visitors()) {
            visitor.mob().snapTo(visitor.position(), visitor.yaw(), visitor.pitch());
            visitor.mob().setDeltaMovement(visitor.motion());
            visitor.mob().setNoAi(visitor.noAi());
        }
        for (int i = 0; i < saved.inventory().size(); i++)
            if (!ItemStack.matches(saved.inventory().get(i), player.getInventory().getItem(i)))
                throw new AssertionError("Could not restore original inventory slot " + i);
        if (!saved.data().equals(h.saveWithFullMetadata(level.registryAccess())) || level.getBlockState(plot) != saved.soil()
                || level.getBlockState(saved.bush()) != saved.berries() || !sampleStages(level, plot).equals(saved.stages()))
            throw new AssertionError("Could not restore the original refuge, berry bush and six cultivated stages");
    }
}
