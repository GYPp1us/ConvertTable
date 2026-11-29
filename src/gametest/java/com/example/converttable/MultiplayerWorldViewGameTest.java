package com.example.converttable;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserWhiteListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Two distinct Minecraft processes and accounts, connected through the ordinary loopback play protocol. */
public final class MultiplayerWorldViewGameTest {
    private static final BlockPos STATION = new BlockPos(40, 100, 40);
    private static final String WITNESS_NAME = "FrostWitness";
    private static final AtomicInteger PARTICLES = new AtomicInteger();
    private static final long TIMEOUT = Duration.ofMinutes(6).toNanos();
    private MultiplayerWorldViewGameTest() {}

    /** Called after the vanilla client actually receives and handles the station's delivery accent. */
    public static void observeParticle(ClientboundLevelParticlesPacket packet) {
        FrostSceneWitness.observeParticle(packet);
        FrostGalleryRitePhoto.observeParticle(packet);
        if (packet.particle().getType() == ParticleTypes.REVERSE_PORTAL && packet.count() == 3
                && Math.abs(packet.x() - (STATION.getX() + .245)) < .001
                && Math.abs(packet.y() - (STATION.getY() + 1.29)) < .001
                && Math.abs(packet.z() - (STATION.getZ() + .755)) < .001)
            PARTICLES.incrementAndGet();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static Path file(String name) {
        String directory = System.getProperty("convert_table.witnessDir");
        if (directory == null) throw new IllegalStateException("Set convert_table.witnessDir to this run's shared directory");
        return Path.of(directory).resolve(name);
    }
    private static void publish(String name, String body) {
        try {
            Path dest = file(name);
            Files.createDirectories(dest.getParent());
            Path staging = dest.resolveSibling(name + ".writing");
            Files.writeString(staging, body);
            Files.move(staging, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { throw new IllegalStateException("Could not publish " + name, e); }
    }
    private static String await(ClientGameTestContext context, String name) {
        long start = System.nanoTime();
        while (!Files.isRegularFile(file(name))) {
            if (Files.isRegularFile(file("failed")))
                throw new AssertionError("Other Minecraft client reported a failed witness checkpoint");
            check(System.nanoTime() - start < TIMEOUT, "Timed out waiting for witness checkpoint " + name);
            context.waitTicks(2);
        }
        try { return Files.readString(file(name)).strip(); }
        catch (IOException e) { throw new IllegalStateException("Could not read " + name, e); }
    }

    public static void host(ClientGameTestContext context) {
        Properties settings = new Properties();
        settings.setProperty("online-mode", "false");
        settings.setProperty("enforce-secure-profile", "false");
        settings.setProperty("server-ip", "127.0.0.1");
        settings.setProperty("max-players", "2");
        settings.setProperty("view-distance", "2");
        settings.setProperty("simulation-distance", "2");
        settings.setProperty("spawn-protection", "0");
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            settings.setProperty("server-port", Integer.toString(socket.getLocalPort()));
        } catch (IOException e) { throw new IllegalStateException("Could not reserve a loopback port", e); }
        try (var server = context.worldBuilder().createServer(settings); var connection = server.connect()) {
            String operator = context.computeOnClient(mc -> mc.player.getGameProfile().name());
            server.runCommand("fill 36 98 36 44 99 44 minecraft:polished_deepslate");
            server.runCommand("gamemode survival @a");
            server.runCommand("tp @a 40.5 100 42.9 180 18");
            server.runOnServer(game -> {
                game.getPlayerList().getWhiteList().add(new UserWhiteListEntry(NameAndId.createOffline(WITNESS_NAME)));
                var slots = game.getPlayerList().getMaxPlayers();
                check(game.getLocalIp().equals("127.0.0.1") && game.getPort() > 0 && !game.usesAuthentication()
                    && slots >= 2 && game.getPlayerList().isUsingWhitelist()
                    && game.getPlayerList().isWhiteListed(NameAndId.createOffline(WITNESS_NAME)),
                    "The local witness server requires two slots and its two test profiles");
                ConvertTable.LOGGER.info("FROST_MULTIPLAYER_PREFLIGHT bind={} port={} maxPlayers={} whitelist=true offline=true",
                    game.getLocalIp(), game.getPort(), slots);
                var level = game.overworld();
                level.setBlockAndUpdate(STATION, ConversionTables.END.defaultBlockState());
                var table = (ConversionTableBlockEntity) level.getBlockEntity(STATION);
                BlockPos endpoint = STATION.east(2);
                level.setBlockAndUpdate(endpoint, Blocks.BARREL.defaultBlockState());
                check(table.links.toggle(level, STATION, endpoint, Direction.WEST, true) == 1, "Could not bind fixture input");
                level.setBlockAndUpdate(endpoint, Blocks.AIR.defaultBlockState());
                // One incompatible output holds a completed job until the observer has seen the synchronized state.
                table.setItem(2, new ItemStack(Items.STONE));
            });
            context.waitFor(mc -> mc.level.getBlockEntity(STATION) instanceof ConversionTableBlockEntity, 300);
            publish("operator", operator);
            FrostWitnessLaunch.describe();
            publish("port", Integer.toString(server.computeOnServer(game -> game.getPort())));
            String visitor = await(context, "joined");
            check(!visitor.equals(operator), "Host and witness must use different --username and --uuid values");
            server.runOnServer(game -> check(game.getPlayerList().getPlayerCount() == 2,
                "The witness did not establish a second player connection"));
            server.runCommand("tp " + visitor + " 42.45 100 42.35 135 18");
            await(context, "ready");
            server.runOnServer(game -> FrostSceneWitness.build(game.overworld()));
            context.waitFor(mc -> FrostSceneWitness.visible(mc.level), 600);
            hold(context, server, operator, Items.OAK_PLANKS); click(context, .235, .235);
            hold(context, server, operator, Items.CHORUS_FRUIT); click(context, .765, .235);
            hold(context, server, operator, Items.BIRCH_PLANKS); click(context, .5, .5);
            hold(context, server, operator, Items.AIR); click(context, .5, .5);
            await(context, "blocked");
            click(context, .235, .765);
            context.waitFor(mc -> mc.player.getMainHandItem().is(Items.STONE) && PARTICLES.get() > 0, 300);
            await(context, "delivered");
            hold(context, server, operator, Items.AIR); click(context, .235, .765);
            context.waitFor(mc -> mc.player.getMainHandItem().is(Items.BIRCH_PLANKS), 160);
            String receipt = await(context, "received");
            server.runOnServer(game -> {
                var table = (ConversionTableBlockEntity) game.overworld().getBlockEntity(STATION);
                check(table.getItem(0).isEmpty() && table.getItem(1).isEmpty() && table.getItem(2).isEmpty() && table.phase == 15,
                    "Two clients did not settle exactly one paid transaction");
            });
            ConvertTable.LOGGER.info("FROST_MULTIPLAYER_HOST_PASS operator={} observer={} receipt={} particles={}",
                operator, visitor, receipt, PARTICLES.get());
            publish("ack", operator);
        } catch (RuntimeException | Error failure) {
            publish("failed", "Host: " + failure);
            throw failure;
        }
    }

    private static void hold(ClientGameTestContext context, TestDedicatedServerContext server, String name, Item item) {
        server.runOnServer(game -> {
            var player = game.getPlayerList().getPlayerByName(name);
            check(player != null, "Operator disconnected");
            player.setItemInHand(InteractionHand.MAIN_HAND, item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item));
            player.inventoryMenu.broadcastChanges();
        });
        context.waitFor(mc -> item == Items.AIR ? mc.player.getMainHandItem().isEmpty() : mc.player.getMainHandItem().is(item), 160);
    }

    private static void click(ClientGameTestContext context, double x, double z) {
        context.runOnClient(mc -> {
            check(mc.gui.screen() == null, "The operator opened a screen");
            var point = new Vec3(STATION.getX() + x, STATION.getY() + 1, STATION.getZ() + z);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(point, Direction.UP, STATION, false));
        });
        context.waitTicks(3);
    }

    public static void observer(ClientGameTestContext context) {
        try {
            context.getInput().resizeWindow(960, 540);
            int port = Integer.parseInt(await(context, "port"));
            String operator = await(context, "operator");
            context.runOnClient(mc -> {
                check(!mc.getUser().getName().equals(operator), "Use a unique Minecraft username for the observer JVM");
                check(mc.getUser().getName().equals(WITNESS_NAME), "Observer must use its allow-listed fixture account");
                String address = "127.0.0.1:" + port;
                mc.gui.setScreen(new TitleScreen());
                ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(address),
                    new ServerData("Frost witness", address, ServerData.Type.OTHER), false, null);
            });
            context.waitFor(mc -> mc.gui.screen() instanceof DisconnectedScreen || mc.level != null && mc.player != null, 1800);
            String visitor = context.computeOnClient(mc -> {
                check(mc.level != null && mc.player != null, "Witness connection rejected: " + mc.gui.screen());
                return mc.player.getGameProfile().name();
            });
            publish("joined", visitor);
            context.waitFor(mc -> mc.gui.screen() == null && mc.level.getBlockEntity(STATION) instanceof ConversionTableBlockEntity t
                && t.getItem(2).is(Items.STONE) && t.worldView().boundInputs() == 1 && t.worldView().inputs() == 0, 1200);
            publish("ready", visitor);
            context.waitFor(mc -> FrostSceneWitness.visible(mc.level), 600);
            ConvertTable.LOGGER.info("FROST_MULTIPLAYER_SCENE_PASS: remote client received black gold inputs, sculk catalyst and souls, live mother-rock supply, both pedestal models, actual awakening and its bloom packet");
            context.waitFor(mc -> mc.level.getBlockEntity(STATION) instanceof ConversionTableBlockEntity t
                && t.worldView().processing() && t.worldView().progress() == 40 && t.worldView().status() == 6
                && t.worldView().target().toString().equals("minecraft:birch_planks") && t.getItem(0).is(Items.OAK_PLANKS)
                && t.getItem(1).is(Items.CHORUS_FRUIT) && t.getItem(2).is(Items.STONE), 2400);
            context.takeScreenshot(TestScreenshotOptions.of("remote-observer-blocked"));
            publish("blocked", "40/40 with input, fuel and blocked output");
            context.waitFor(mc -> mc.level.getBlockEntity(STATION) instanceof ConversionTableBlockEntity t
                && !t.worldView().processing() && t.worldView().phase() == 15 && t.getItem(0).isEmpty() && t.getItem(1).isEmpty()
                && t.getItem(2).is(Items.BIRCH_PLANKS) && PARTICLES.get() > 0, 1200);
            context.takeScreenshot(TestScreenshotOptions.of("remote-observer-delivered"));
            publish("delivered", "birch_planks, phase 15, particle packets " + PARTICLES.get());
            context.waitFor(mc -> mc.level.getBlockEntity(STATION) instanceof ConversionTableBlockEntity t && t.getItem(2).isEmpty(), 1200);
            context.runOnClient(mc -> check(mc.gui.screen() == null && mc.player.inventoryMenu == mc.player.containerMenu,
                "The remote observer opened a station menu"));
            publish("received", visitor + " observed paid output, collection and " + PARTICLES.get() + " delivery packet(s)");
            await(context, "ack");
            ConvertTable.LOGGER.info("FROST_MULTIPLAYER_OBSERVER_PASS profile={} particles={}", visitor, PARTICLES.get());
            context.runOnClient(mc -> mc.disconnect(new TitleScreen(), false));
        } catch (RuntimeException | Error failure) {
            publish("failed", "Observer: " + failure);
            throw failure;
        }
    }
}
