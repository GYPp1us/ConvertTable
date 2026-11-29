package com.example.converttable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;

/** Exercise the actual chunk manager, container removal hooks and vanilla sided hopper transfers. */
final class StationBoundaryGameTest {
    private static final BlockPos PLOT = new BlockPos(1031, 292, 1031);
    private static final BlockPos TABLE = PLOT.east(3);
    private static final int CX = PLOT.getX() >> 4, CZ = PLOT.getZ() >> 4;
    private static final List<Block> STATIONS = List.of(ConversionTables.BLACK_GOLD, ConversionTables.END,
        ConversionTables.SCULK, GrowthBlocks.CATALYST);
    private static final List<Item> MARKERS = List.of(Items.GOLD_NUGGET, Items.QUARTZ, Items.EMERALD, Items.AMETHYST_SHARD,
        Items.FLINT, Items.BRICK, Items.GLOWSTONE_DUST, Items.INK_SAC, Items.SLIME_BALL, Items.PRISMARINE_SHARD, Items.GOLD_INGOT);
    private record BeforeUnload(ConversionTableBlockEntity machine, FrostHabitatBlockEntity plot, int fertility) {}

    private static void check(boolean valid, String description) { if (!valid) throw new AssertionError(description); }
    static void run(ClientGameTestContext context, TestServerContext server) {
        try {
            server.runOnServer(game -> {
                var level = game.overworld();
                check(level.getChunkSource().getChunkNow(CX, CZ) == null, "Fixture chunk was already loaded");
                level.setChunkForced(CX, CZ, true);
                level.getChunkAt(PLOT);
            });
            until(context, server, level -> level.areEntitiesActuallyLoadedAndTicking(new net.minecraft.world.level.ChunkPos(CX, CZ)),
                "Remote fixture never reached entity-ticking status");
            BeforeUnload before = server.computeOnServer(game -> {
                var level = game.overworld();
                hopperFacesAndDrops(level);
                level.setBlockAndUpdate(TABLE, ConversionTables.END.defaultBlockState());
                var machine = (ConversionTableBlockEntity) level.getBlockEntity(TABLE);
                machine.setItem(0, new ItemStack(Items.OAK_PLANKS, 4));
                machine.setItem(1, new ItemStack(Items.CHORUS_FRUIT));
                machine.setItem(2, new ItemStack(Items.STONE));
                WorldTuning.apply(machine, BuiltInRegistries.ITEM.getKey(Items.BIRCH_PLANKS));
                check(machine.convert(false), "Remote timed job did not start");
                level.setBlockAndUpdate(PLOT, SnowEcology.HABITAT.defaultBlockState());
                level.setBlockAndUpdate(PLOT.west(), Blocks.PACKED_ICE.defaultBlockState());
                level.setBlockAndUpdate(PLOT.north().below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(PLOT.north(), Blocks.TORCH.defaultBlockState());
                var plot = (FrostHabitatBlockEntity) level.getBlockEntity(PLOT);
                plot.pulse(level);
                check(plot.progress() == 1 && plot.warm() && plot.wet() && plot.openSky(), "Remote ecology did not earn its first pulse");
                level.removeBlock(PLOT.north(), false);
                plot.pulse(level);
                check(plot.progress() == 1 && !plot.warm(), "Removing heat did not freeze the earned ecological progress");
                return new BeforeUnload(machine, plot, plot.fertility());
            });
            until(context, server, level -> before.machine.progressTicks() == 40 && before.machine.status == 6,
                "Loaded blocked job never reached 40/40");
            server.runOnServer(game -> game.overworld().setChunkForced(CX, CZ, false));
            // Poll only the loaded-chunk map. Asking level.getBlockEntity here could bring the chunk back.
            until(context, server, level -> level.getChunkSource().getChunkNow(CX, CZ) == null &&
                before.machine.isRemoved() && before.plot.isRemoved(), "Server never completed a genuine chunk unload");
            context.waitTicks(45);
            server.runOnServer(game -> {
                var level = game.overworld();
                check(level.getChunkSource().getChunkNow(CX, CZ) == null, "Something reloaded an unobserved test chunk");
                level.setChunkForced(CX, CZ, true);
                level.getChunkAt(PLOT);
                var machine = (ConversionTableBlockEntity) level.getBlockEntity(TABLE);
                var plot = (FrostHabitatBlockEntity) level.getBlockEntity(PLOT);
                check(machine != before.machine && plot != before.plot, "Reload reused the old block entity instances");
                check(machine.processing() && machine.progressTicks() == 40 && machine.getItem(0).getCount() == 4
                    && machine.getItem(1).is(Items.CHORUS_FRUIT) && machine.getItem(2).is(Items.STONE) && machine.phase == 0,
                    "Loaded block state lost the waiting job or charged for it twice");
                check(plot.stage() == FrostHabitatBlockEntity.BARREN && plot.progress() == 1 && plot.fertility() == before.fertility
                    && plot.condensates() == 0 && !plot.warm() && plot.wet(), "Disk chunk lost the paused ecological state");
                machine.removeItem(2, 1);
                level.setBlockAndUpdate(PLOT.north(), Blocks.TORCH.defaultBlockState());
                plot.pulse(level);
                check(plot.progress() == 2, "Ecological work failed to resume at the saved pulse");
            });
            until(context, server, level -> {
                var t = (ConversionTableBlockEntity) level.getBlockEntity(TABLE);
                return !t.processing() && t.getItem(2).is(Items.BIRCH_PLANKS) && t.getItem(2).getCount() == 4 &&
                    t.phase == 15 && t.getItem(0).isEmpty() && t.getItem(1).isEmpty();
            }, "Reloaded job did not deliver exactly once at its original cost");
            ConvertTable.LOGGER.info("FROST_CHUNK_LIFECYCLE_PASS: chunk {},{} fully unloaded, both BEs removed; disk reload preserved 40/40 job and 1/3 ecological pulse, then both resumed", CX, CZ);
        } finally {
            server.runOnServer(game -> game.overworld().setChunkForced(CX, CZ, false));
        }
    }

    private static void until(ClientGameTestContext context, TestServerContext server, Predicate<ServerLevel> condition, String message) {
        for (int i = 0; i < 240; i++) {
            if (server.computeOnServer(game -> condition.test(game.overworld()))) return;
            context.waitTicks(5);
        }
        throw new AssertionError(message);
    }

    private static void hopperFacesAndDrops(ServerLevel level) {
        BlockPos pos = PLOT.south(3);
        for (Block station : STATIONS) {
            level.setBlockAndUpdate(pos, station.defaultBlockState());
            var inventory = (WorldlyContainer) level.getBlockEntity(pos);
            boolean pedestal = station == GrowthBlocks.CATALYST, sculk = station == ConversionTables.SCULK;
            for (Direction face : Direction.values()) {
                inventory.clearContent();
                int[] exposed = inventory.getSlotsForFace(face);
                for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                    int index = slot;
                    boolean extraction = Arrays.stream(exposed).anyMatch(value -> value == index) &&
                        inventory.canTakeItemThroughFace(slot, new ItemStack(Items.DIAMOND), face);
                    boolean expected = pedestal ? face != Direction.UP && slot >= 1 && slot <= 9 :
                        face == Direction.DOWN && (slot == 2 || sculk && slot == 4);
                    check(extraction == expected, "Wrong exposed extraction port at " + station + "/" + face + "/" + slot);
                }
                boolean input = face == Direction.UP;
                boolean auxiliary = face.getAxis().isHorizontal() && !pedestal;
                Item offered = input ? (pedestal ? Items.OAK_SAPLING : Items.OAK_PLANKS) : sculk ? Items.BONE_MEAL :
                    station == ConversionTables.END ? Items.CHORUS_FRUIT : Items.GOLD_NUGGET;
                // This vanilla transaction enforces both slot exposure and canPlaceItemThroughFace.
                ItemStack remainder = HopperBlockEntity.addItem(null, inventory, new ItemStack(offered), face);
                check(remainder.isEmpty() == (input || auxiliary), "Wrong vanilla hopper insertion result for " + station + "/" + face);
                if (input || auxiliary) {
                    int slot = input ? 0 : sculk ? 3 : 1;
                    check(inventory.getItem(slot).is(offered), "Hopper filled incorrect slot at " + station + "/" + face);
                }
                if (pedestal && input) {
                    var log = HopperBlockEntity.addItem(null, inventory, new ItemStack(Items.OAK_LOG), face);
                    check(log.isEmpty() && inventory.getItem(CatalystPedestalBlockEntity.SOURCE_SLOT).is(Items.OAK_LOG),
                        "Pedestal top hopper could not supply its original");
                }
            }
            inventory.clearContent();
            inventory.setItem(0, new ItemStack(pedestal ? Items.OAK_SAPLING : Items.OAK_PLANKS));
            inventory.setItem(pedestal ? 1 : 2, new ItemStack(Items.DIAMOND));
            if (sculk) inventory.setItem(4, new ItemStack(Items.BUCKET));
            level.setBlockAndUpdate(pos.below(), Blocks.HOPPER.defaultBlockState());
            var hopper = (HopperBlockEntity) level.getBlockEntity(pos.below());
            check(HopperBlockEntity.suckInItems(level, hopper) && hopper.getItem(0).is(Items.DIAMOND),
                "Bottom hopper failed to extract the product from " + station);
            if (sculk) check(HopperBlockEntity.suckInItems(level, hopper) && hopper.getItem(1).is(Items.BUCKET),
                "Bottom hopper could not extract the sculk return");
            check(!inventory.getItem(0).isEmpty(), "Bottom hopper extracted the input");
            level.removeBlock(pos.below(), false);
            var area = new AABB(pos).inflate(1.5);
            var previous = new HashSet<Integer>();
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(drop -> previous.add(drop.getId()));
            Map<Item, Integer> expected = new HashMap<>();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                Item marker = MARKERS.get(slot);
                inventory.setItem(slot, new ItemStack(marker, slot + 1));
                expected.put(marker, inventory.getItem(slot).getCount());
            }
            level.destroyBlock(pos, true);
            Map<Item, Integer> actual = new HashMap<>();
            for (var drop : level.getEntitiesOfClass(ItemEntity.class, area)) {
                var stack = drop.getItem();
                if (!previous.contains(drop.getId()) && expected.containsKey(stack.getItem()))
                    actual.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
            check(actual.equals(expected), "Per-slot block drops differ for " + station + ": expected " + expected + ", found " + actual);
        }
        ConvertTable.LOGGER.info("FROST_HOPPER_AND_DROPS_PASS: all 24 sided contracts, vanilla transfers, 26 uniquely marked inventory slots");
    }
}
