package com.example.converttable;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Exercises the registered client interactions and checks the server, chunk-tracking client and reopened save. */
final class FrostMilestoneGameTest {
    private static final BlockPos STATION = new BlockPos(0, 100, 0);
    private final ClientGameTestContext context;
    private final TestServerContext server;

    private FrostMilestoneGameTest(ClientGameTestContext context, TestServerContext server) {
        this.context = context;
        this.server = server;
    }

    static void run(ClientGameTestContext context, String scenario) {
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
            mc.options.framerateLimit().set(30);
            mc.options.fov().set(64);
            mc.options.guiScale().set(2);
            mc.options.languageCode = "zh_cn";
            mc.getLanguageManager().setSelected("zh_cn");
        });
        var resources = context.computeOnClient(mc -> mc.reloadResourcePacks());
        context.waitFor(mc -> resources.isDone(), 600);
        resources.join();
        if (scenario.equals("gallery")) {
            FrostGalleryGameTest.run(context);
            return;
        }
        if (scenario.equals("legacy")) {
            var source = java.nio.file.Path.of("saves", "Legacy032").toAbsolutePath();
            var fixture = java.nio.file.Path.of(System.getProperty("convert_table.legacyWorldFixture")).toAbsolutePath();
            check(java.nio.file.Files.isRegularFile(fixture.resolve("level.dat")), "Missing isolated copy of the 0.3.2 test world");
            try (var files = java.nio.file.Files.walk(fixture)) {
                for (var from : files.toList()) {
                    var to = source.resolve(fixture.relativize(from));
                    if (java.nio.file.Files.isDirectory(from)) java.nio.file.Files.createDirectories(to);
                    else if (!from.getFileName().toString().equals("session.lock"))
                        java.nio.file.Files.copy(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
            var prior = new net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl(context, source);
            try (var world = prior.open()) {
                world.getServer().runOnServer(game -> {
                    for (var pos : new BlockPos[]{new BlockPos(7,131,0), new BlockPos(22,131,0), new BlockPos(37,131,0),
                        new BlockPos(12,131,24), new BlockPos(27,131,24), new BlockPos(32,131,24)}) {
                        var pedestal = (CatalystPedestalBlockEntity) game.overworld().getBlockEntity(pos);
                        check(pedestal != null && pedestal.getItem(0).is(Items.OAK_SAPLING)
                            && pedestal.getItem(CatalystPedestalBlockEntity.SOURCE_SLOT).is(Items.OAK_LOG)
                            && pedestal.selectedRecipe() != null && pedestal.selectedRecipe().output() == Items.OAK_LOG,
                            "Old save lost a catalyst, source or selected target at " + pos);
                    }
                });
                ConvertTable.LOGGER.info("FROST_LEGACY_ACTUAL_WORLD_PASS: six populated 0.3.2 pedestals from six saved chunks");
            }
            return;
        }
        TestWorldSave saved;
        try (var world = context.worldBuilder().create()) {
            saved = world.getWorldSave();
            var server = world.getServer();
            var fixture = new FrostMilestoneGameTest(context, server);
            server.runCommand("time set 1000");
            server.runCommand("weather clear");
            server.runCommand("fill -12 98 -12 12 99 12 minecraft:polished_deepslate");
            server.runCommand("gamemode survival @a");
            server.runCommand("tp @a 0.5 100 3.1 180 23");
            world.getConnection().waitForChunksRender();
            if (scenario.equals("viewer")) {
                fixture.end();
                fixture.viewers();
                return;
            }
            fixture.blackGold();
            fixture.end();
            fixture.sculk();
            fixture.growth();
            fixture.breakDrops();
            server.runOnServer(FrostEcologyGameTest::run);
            server.runCommand("gamemode spectator @a");
            server.runCommand("tp @a 30.8 123.3 31.6 140 21");
            world.getConnection().waitForChunksRender();
            fixture.shot("frost-refuge", 30);
            server.runOnServer(game -> {
                var level = game.overworld();
                level.setBlockAndUpdate(STATION, ConversionTables.END.defaultBlockState());
                var table = (ConversionTableBlockEntity) level.getBlockEntity(STATION);
                table.setItem(0, new ItemStack(Items.OAK_PLANKS, 13));
                table.phase = 7;
                table.setChanged();
            });
        }
        try (var restored = saved.open()) {
            var server = restored.getServer();
            server.runOnServer(game -> {
                var level = game.overworld();
                var table = (ConversionTableBlockEntity) level.getBlockEntity(STATION);
                check(table != null && table.phase == 7 && table.getItem(0).getCount() == 13,
                    "Station inventory or charge was lost across a full world close/reopen");
                check(level.getBlockEntity(FrostEcologyGameTest.PLOT) instanceof FrostHabitatBlockEntity habitat
                    && habitat.stage() == 4 && habitat.condensates() == 3,
                    "The restored world lost its mature habitat stage or stock");
                ConvertTable.LOGGER.info("FROST_DISK_REOPEN_PASS");
            });
            if (!scenario.equals("world")) return;
            var fixture = new FrostMilestoneGameTest(context, server);
            fixture.regressions();
            StationBoundaryGameTest.run(context, server);
            fixture.viewers();
        }
        ConvertTable.LOGGER.info("FROST_MILESTONE_WORLD_PASS");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void shot(String name, int ticks) {
        context.waitTicks(ticks);
        context.runOnClient(mc -> {
            check(mc.gui.screen() == null, "A machine opened a screen before " + name);
            mc.gui.toastManager().clear();
            mc.gui.hud.getChat().clearMessages(false);
        });
        context.waitTicks(2);
        context.takeScreenshot(TestScreenshotOptions.of(name));
    }

    private void place(Block block) {
        server.runOnServer(game -> {
            var level = game.overworld();
            level.setBlockAndUpdate(STATION, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(STATION, block.defaultBlockState());
        });
        context.waitFor(mc -> mc.level.getBlockState(STATION).is(block), 120);
    }

    private void hold(Item item, int count) {
        server.runOnServer(game -> {
            var player = game.getPlayerList().getPlayers().getFirst();
            player.setItemInHand(InteractionHand.MAIN_HAND, count == 0 ? ItemStack.EMPTY : new ItemStack(item, count));
            player.inventoryMenu.broadcastChanges();
        });
        context.waitFor(mc -> count == 0 ? mc.player.getMainHandItem().isEmpty()
            : mc.player.getMainHandItem().is(item) && mc.player.getMainHandItem().getCount() == count, 100);
    }

    private void click(BlockPos pos, Direction face, double x, double y, double z) {
        var point = new Vec3(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
        context.runOnClient(mc -> {
            check(mc.gui.screen() == null, "A machine intercepted the player's movement");
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(point, face, pos, false));
        });
        context.waitTicks(3);
        context.runOnClient(mc -> check(mc.gui.screen() == null, "World use opened a traditional screen"));
    }

    private void top(double x, double z) { click(STATION, Direction.UP, x, 1, z); }

    private void blackGold() {
        place(ConversionTables.BLACK_GOLD);
        hold(Items.OAK_PLANKS, 5);
        top(.25, .25);
        context.waitFor(mc -> ((Container) mc.level.getBlockEntity(STATION)).getItem(0).getCount() == 1, 100);
        hold(Items.GOLD_NUGGET, 1);
        top(.75, .25);
        hold(Items.AIR, 0);
        top(.5, .5);
        context.waitFor(mc -> view(mc.level.getBlockEntity(STATION)).processing(), 100);
        shot("black-gold-working", 5);
        context.waitFor(mc -> !((Container) mc.level.getBlockEntity(STATION)).getItem(2).isEmpty(), 150);
        top(.25, .75);
        server.runOnServer(game -> {
            var table = (ConversionTableBlockEntity) game.overworld().getBlockEntity(STATION);
            var hand = game.getPlayerList().getPlayers().getFirst().getMainHandItem();
            check(!hand.isEmpty() && !hand.is(Items.OAK_PLANKS) && table.getItem(2).isEmpty(), "Black gold failed to deliver its random output");
        });
    }

    private static WorldView view(Object entity) { return ((WorldView.Source) entity).worldView(); }

    private void end() {
        place(ConversionTables.END);
        server.runCommand("tp @a 0.5 100 4.05 180 10");
        hold(SnowEcology.STAFF, 1); top(.5, .5);
        context.waitFor(mc -> TuningOrbit.active(), 100);
        server.runOnServer(game -> {
            var operator = game.getPlayerList().getPlayers().getFirst();
            var discovery = game.getAdvancements().get(ConvertTable.id("ecology/staff"));
            check(discovery != null && operator.getAdvancements().getOrStartProgress(discovery).isDone(),
                "Receiving the staff did not unlock the first ecological advancement");
        });
        ConvertTable.LOGGER.info("FROST_STAFF_ADVANCEMENT_PASS: ordinary inventory acquisition opened the journal");
        int options = context.computeOnClient(mc -> (int) TuningOrbit.nodes().stream()
            .flatMap(node -> node.targets().stream()).distinct().count());
        check(options >= 100 && context.computeOnClient(mc -> TuningOrbit.nodes().size()) <= 8,
            "Dense no-sample selection lost candidates or overcrowded the ring");
        centerRing();
        shot("end-hundred-targets", 5);
        choose(Items.BIRCH_PLANKS);
        server.runOnServer(game -> check(((ConversionTableBlockEntity) game.overworld().getBlockEntity(STATION)).target
            .equals(BuiltInRegistries.ITEM.getKey(Items.BIRCH_PLANKS)), "Deep ring failed to commit the chosen output"));
        ConvertTable.LOGGER.info("FROST_DENSE_RING_PASS: {} legitimate targets addressed with a maximum of four aimed clicks", options);
        hold(Items.OAK_PLANKS, 1); top(.25, .25);
        hold(Items.CHORUS_FRUIT, 1); top(.75, .25);
        hold(Items.BIRCH_PLANKS, 1); top(.5, .5);
        var birch = BuiltInRegistries.ITEM.getKey(Items.BIRCH_PLANKS);
        context.waitFor(mc -> birch.equals(view(mc.level.getBlockEntity(STATION)).target()), 100);
        hold(Items.AIR, 0); top(.5, .5);
        context.waitFor(mc -> ((Container) mc.level.getBlockEntity(STATION)).getItem(2).is(Items.BIRCH_PLANKS), 120);
        top(.25, .75);
        hold(Items.OAK_PLANKS, 1); top(.25, .25);
        hold(SnowEcology.STAFF, 1); top(.5, .5);
        context.waitFor(mc -> TuningOrbit.active(), 100);
        centerRing();
        shot("end-target-ring", 5);
        choose(Items.SPRUCE_PLANKS);
        hold(Items.AIR, 0); top(.5, .5);
        context.waitFor(mc -> ((Container) mc.level.getBlockEntity(STATION)).getItem(2).is(Items.SPRUCE_PLANKS), 120);
        ConvertTable.LOGGER.info("FROST_CALIBRATION_PASS: both sample and aimed ring selections produced the requested material");
        server.runCommand("tp @a 0.5 100 3.1 180 23");
    }

    private void centerRing() {
        context.runOnClient(mc -> {
            var nodes = TuningOrbit.nodes();
            var middle = nodes.stream().map(TuningOrbit.Node::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / nodes.size());
            var line = middle.subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-line.x, line.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(line.y, Math.hypot(line.x, line.z))));
        });
        context.waitTicks(5);
    }

    private void choose(Item item) {
        Identifier desired = BuiltInRegistries.ITEM.getKey(item);
        for (int depth = 0; depth < 4 && context.computeOnClient(mc -> TuningOrbit.active()); depth++) {
            Vec3 target = context.computeOnClient(mc -> TuningOrbit.nodes().stream()
                .filter(node -> node.targets().contains(desired)).findFirst().orElseThrow().position());
            context.runOnClient(mc -> {
                var dir = target.subtract(mc.player.getEyePosition());
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dir.x, dir.z)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dir.y, Math.hypot(dir.x, dir.z))));
            });
            context.waitFor(mc -> TuningOrbit.focused() != null && TuningOrbit.focused().targets().contains(desired), 80);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(5);
        }
        context.waitFor(mc -> !TuningOrbit.active() && desired.equals(view(mc.level.getBlockEntity(STATION)).target()), 100);
    }

    private void sculk() {
        place(ConversionTables.SCULK);
        server.runOnServer(game -> {
            var level = game.overworld();
            for(int x = 1; x <= 3; x++) level.setBlockAndUpdate(STATION.east(x), Blocks.SCULK.defaultBlockState());
        });
        server.runCommand("summon minecraft:zombie 2.5 101 0.5 {NoAI:1b,Tags:[\"frost_charge\"]}");
        server.runCommand("kill @e[tag=frost_charge]");
        context.waitFor(mc -> view(mc.level.getBlockEntity(STATION)).souls() > 0, 150);
        hold(SnowEcology.STAFF, 1);
        var sneak = context.computeOnClient(mc -> mc.options.keyShift);
        context.getInput().holdKey(sneak);
        context.waitTicks(5);
        click(STATION, Direction.SOUTH, .5, .5, 1);
        context.waitFor(mc -> TuningOrbit.traceNodes().contains(STATION.east(2)), 80);
        shot("sculk-soul-network", 3);
        context.getInput().releaseKey(sneak);
        context.waitTicks(3);
        // Use an actual shaping plan from the active server catalogue.
        var plan = server.computeOnServer(game -> RecipeConfig.server().advanced().stream()
            .filter(recipe -> recipe.output().getItem() instanceof net.minecraft.world.item.SpawnEggItem)
            .min(java.util.Comparator.comparingInt(RecipeCatalog.Advanced::deaths)).orElseThrow());
        server.runOnServer(game -> {
            var table = (ConversionTableBlockEntity) game.overworld().getBlockEntity(STATION);
            table.deaths = Math.max(table.deaths, plan.deaths());
            table.setChanged();
        });
        hold(plan.input().getItem(), plan.input().getCount());
        context.getInput().holdKey(sneak); context.waitTicks(3); top(.25, .25);
        context.getInput().releaseKey(sneak);
        if (!plan.catalyst().isEmpty()) {
            hold(plan.catalyst().getItem(), plan.catalyst().getCount());
            context.getInput().holdKey(sneak); context.waitTicks(3); top(.75, .25);
            context.getInput().releaseKey(sneak);
        }
        context.waitTicks(4);
        hold(plan.output().getItem(), 1); top(.5, .5);
        hold(Items.AIR, 0); top(.5, .5);
        context.waitFor(mc -> ((Container) mc.level.getBlockEntity(STATION)).getItem(2).is(plan.output().getItem()), 120);
        ConvertTable.LOGGER.info("FROST_SHAPING_PASS: physical main and catalyst stacks, soul network and timed shaping");
    }

    private void growth() {
        place(GrowthBlocks.CATALYST);
        BlockPos source = STATION.east();
        BlockPos chest = STATION.west();
        server.runOnServer(game -> {
            var level = game.overworld();
            level.setBlockAndUpdate(source, GrowthBlocks.CRYSTAL.defaultBlockState());
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            for (int i = 0; i < 18; i++) {
                BlockPos conductor = source.east().north(i);
                BlockPos mother = conductor.east();
                level.setBlockAndUpdate(conductor, Blocks.AMETHYST_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(conductor.above(), Blocks.CALCITE.defaultBlockState());
                level.setBlockAndUpdate(conductor.below(), Blocks.CALCITE.defaultBlockState());
                level.setBlockAndUpdate(mother, Blocks.BUDDING_AMETHYST.defaultBlockState());
                for (Direction face : new Direction[]{Direction.EAST, Direction.UP, Direction.DOWN}) {
                    level.setBlockAndUpdate(mother.relative(face), Blocks.SMALL_AMETHYST_BUD.defaultBlockState()
                        .setValue(AmethystClusterBlock.FACING, face));
                }
            }
        });
        hold(Items.OAK_SAPLING, 1); top(.25, .25);
        hold(Items.OAK_LOG, 1); top(.75, .25);
        hold(SnowEcology.STAFF, 1); top(.5, .5);
        context.waitFor(mc -> TuningOrbit.active(), 100);
        choose(Items.OAK_LOG);
        hold(ConnectionRod.ITEM, 1);
        click(STATION, Direction.UP, .5, .5, .5);
        click(chest, Direction.UP, .5, .875, .5);
        context.waitFor(mc -> view(mc.level.getBlockEntity(STATION)).outputs() == 1, 100);
        hold(Items.AIR, 0); top(.5, .5);
        context.waitFor(mc -> view(mc.level.getBlockEntity(STATION)).processing(), 100);
        hold(SnowEcology.STAFF, 1);
        click(source, Direction.UP, .5, 1, .5);
        context.waitFor(mc -> TuningOrbit.traceNodes().contains(source.east(2)), 100);
        context.getInput().lookAt(STATION);
        shot("crystal-network-and-catalyst", 4);
        server.waitFor(game -> {
            var chestInventory = (Container) game.overworld().getBlockEntity(chest);
            return chestInventory.getItem(0).is(Items.OAK_LOG) && chestInventory.getItem(0).getCount() >= 2;
        }, 450);
        server.runOnServer(game -> {
            var pedestal = (CatalystPedestalBlockEntity) game.overworld().getBlockEntity(STATION);
            check(pedestal.getItem(0).is(Items.OAK_SAPLING) && pedestal.getItem(CatalystPedestalBlockEntity.SOURCE_SLOT).is(Items.OAK_LOG),
                "Linked growth consumed the catalyst or source");
        });
        ConvertTable.LOGGER.info("FROST_NETWORK_EXPORT_PASS: staff tracing, linked container and two deliveries under natural server ticks");
    }

    private void breakDrops() {
        server.runOnServer(game -> {
            var level = game.overworld();
            for (Block block : new Block[]{ConversionTables.SCULK, GrowthBlocks.CATALYST}) {
                var pos = block == GrowthBlocks.CATALYST ? STATION.south(7) : STATION.north(7);
                level.setBlockAndUpdate(pos, block.defaultBlockState());
                var container = (Container) level.getBlockEntity(pos);
                int expected = 0;
                for (int slot = 0; slot < container.getContainerSize(); slot++) {
                    container.setItem(slot, new ItemStack(Items.DIAMOND, slot + 1));
                    expected += container.getItem(slot).getCount();
                }
                level.destroyBlock(pos, true);
                int count = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1)).stream()
                    .filter(drop -> drop.getItem().is(Items.DIAMOND)).mapToInt(drop -> drop.getItem().getCount()).sum();
                check(count == expected, "Block break lost or duplicated inventory " + block + ": " + count + "/" + expected);
            }
        });
    }

    private void regressions() {
        server.runCommand("gamemode creative @a");
        server.runOnServer(game -> ConversionRecipeGameTest.verifyConfig());
        ConversionRecipeGameTest.verifyClient(context);
        server.runOnServer(TimedConversionGameTest::run);
        server.runOnServer(SculkExperienceGameTest::run);
        server.runOnServer(ConnectionRodGameTest::run);
        server.runOnServer(ConversionExecutionGameTest::run);
        context.waitTicks(25);
        server.runOnServer(ConversionExecutionGameTest::verifyAutomatic);
        server.runOnServer(TableAdvancementsGameTest::verify);
        server.runOnServer(GrowthAllocationGameTest::verify);
        server.runOnServer(RecipeCoverageGameTest::run);
        server.runOnServer(FishingMaterialsGameTest::run);
        server.runOnServer(game -> RecipeConfigMigrationGameTest.run());
        ConvertTable.LOGGER.info("FROST_REGRESSIONS_PASS: timed operations, shulkers, links, legacy config, lifecycle and advancements");
    }

    private void viewers() {
        ConversionRecipeGameTest.verifyClient(context);
        GrowthJeiGameTest.verifyServerSync(context, server);
        GrowthJeiGameTest.run(context);
        ConversionRecipeGameTest.viewers(context);
        context.runOnClient(mc -> { if (mc.gui.screen() != null) mc.gui.screen().onClose(); });
    }
}
