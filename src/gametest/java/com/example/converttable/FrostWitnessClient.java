package com.example.converttable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.item.Items;
import static com.example.converttable.MultiplayerWorldViewGameTest.STATION;
import static com.example.converttable.MultiplayerWorldViewGameTest.WITNESS_NAME;
import static com.example.converttable.MultiplayerWorldViewGameTest.deliveryPackets;
import static com.example.converttable.MultiplayerWorldViewGameTest.pixelPackets;
import static com.example.converttable.MultiplayerWorldViewGameTest.file;
import static com.example.converttable.MultiplayerWorldViewGameTest.publish;

/** The observer runs as an ordinary, independently clocked Fabric client on the real play connection. */
public final class FrostWitnessClient implements ClientModInitializer {
    private enum Phase { START, LOGIN, INITIAL, SCENE, BLOCKED, BLOCKED_PHOTO, DELIVERED, DELIVERED_PHOTO, COLLECTED, ACK, FINISHED }
    private Phase phase = Phase.START;
    private long deadline;
    private long photoTick;
    private CompletableFuture<Void> image;
    private boolean managed;
    private Throwable failure;

    /** Both drivers examine the same real remote world, take native screenshots and wait for the same acknowledgements. */
    static void runGameTest(ClientGameTestContext context) {
        var observer = new FrostWitnessClient();
        observer.managed = true;
        observer.advance(Phase.START);
        context.getInput().resizeWindow(960, 540);
        while (context.computeOnClient(mc -> {
            observer.update(mc);
            return observer.phase != Phase.FINISHED;
        })) context.waitTicks(1);
        if (observer.failure != null) throw new IllegalStateException("Observer's multiplayer test failed", observer.failure);
        context.runOnClient(mc -> mc.disconnect(new TitleScreen(), false));
    }

    @Override public void onInitializeClient() {
        if (!Boolean.getBoolean("convert_table.ordinaryWitness")) return;
        if (System.getProperty("fabric.client.gametest") != null)
            throw new IllegalStateException("The remote observer must run independently of the GameTest scheduler");
        verifyProductionJar();
        advance(Phase.START);
        ClientTickEvents.END_CLIENT_TICK.register(this::update);
    }

    private static void verifyProductionJar() {
        String required = System.getProperty("convert_table.witnessJar");
        if (required == null) return;
        try {
            Path expected = Path.of(required).toRealPath();
            var origins = FabricLoader.getInstance().getModContainer("convert_table").orElseThrow().getOrigin().getPaths();
            if (origins.size() != 1 || !Files.isSameFile(origins.getFirst(), expected))
                throw new IllegalStateException("Production mod loaded from " + origins + ", expected the release JAR");
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(expected)));
            ConvertTable.LOGGER.info("FROST_RELEASE_OBSERVER_ORIGIN ordinary=true jar={} sha256={}", expected.getFileName(), hash);
            publish("production-origin", expected.getFileName() + " sha256=" + hash);
        } catch (IOException | NoSuchAlgorithmException e) { throw new IllegalStateException("Cannot verify the release JAR", e); }
    }

    private void advance(Phase next) {
        phase = next;
        deadline = System.nanoTime() + Duration.ofMinutes(5).toNanos();
        ConvertTable.LOGGER.info("FROST_MULTIPLAYER_OBSERVER_STEP {}", next);
    }

    private void update(Minecraft mc) {
        if (phase == Phase.FINISHED) return;
        try {
            if (Files.isRegularFile(file("failed"))) throw new IllegalStateException("Host failed");
            if (System.nanoTime() >= deadline) throw new IllegalStateException("Timed out at " + phase);
            if (phase != Phase.ACK && mc.gui.screen() instanceof DisconnectedScreen)
                throw new IllegalStateException("Minecraft disconnected at " + phase);
            tick(mc);
        } catch (Exception | AssertionError failure) {
            this.failure = failure;
            ConvertTable.LOGGER.error("FROST_MULTIPLAYER_OBSERVER_FAILED at {}", phase, failure);
            if (!Files.exists(file("failed"))) publish("failed", "Observer at " + phase + ": " + failure);
            advance(Phase.FINISHED);
            if (!managed) mc.stop();
        }
    }

    private void tick(Minecraft mc) throws IOException {
        var table = mc.level != null && mc.level.getBlockEntity(STATION) instanceof ConversionTableBlockEntity t ? t : null;
        switch (phase) {
            case START -> {
                if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || !Files.isRegularFile(file("port"))) return;
                if (!mc.getUser().getName().equals(WITNESS_NAME) || Files.readString(file("operator")).strip().equals(WITNESS_NAME))
                    throw new IllegalStateException("Use the distinct allow-listed observer account");
                mc.options.pauseOnLostFocus = false;
                String address = "127.0.0.1:" + Integer.parseInt(Files.readString(file("port")).strip());
                mc.gui.setScreen(new TitleScreen());
                ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(address),
                    new ServerData("Frost witness", address, ServerData.Type.OTHER), false, null);
                advance(Phase.LOGIN);
            }
            case LOGIN -> {
                if (mc.player == null || mc.level == null) return;
                String profile = mc.player.getGameProfile().name();
                if (!profile.equals(WITNESS_NAME)) throw new IllegalStateException("Unexpected logged-in observer profile " + profile);
                publish("joined", profile);
                advance(Phase.INITIAL);
            }
            case INITIAL -> {
                if (mc.gui.screen() != null || table == null || !table.getItem(2).is(Items.STONE)
                    || table.worldView().boundInputs() != 1 || table.worldView().inputs() != 0) return;
                publish("ready", WITNESS_NAME);
                advance(Phase.SCENE);
            }
            case SCENE -> {
                if (!FrostSceneWitness.visible(mc.level)) return;
                ConvertTable.LOGGER.info("FROST_MULTIPLAYER_SCENE_PASS: black gold inputs, sculk catalyst and souls, mother-rock supply, pedestal stock, awakening and bloom packet received on the remote client");
                advance(Phase.BLOCKED);
            }
            case BLOCKED -> {
                if (table == null || !table.worldView().processing() || table.worldView().progress() != 40
                    || table.worldView().status() != 6 || !table.worldView().target().toString().equals("minecraft:birch_planks")
                    || !table.getItem(0).is(Items.OAK_PLANKS) || !table.getItem(1).is(Items.CHORUS_FRUIT) || !table.getItem(2).is(Items.STONE)) return;
                preparePhoto(mc, Phase.BLOCKED_PHOTO);
            }
            case BLOCKED_PHOTO -> {
                if (!photographed(mc, "remote-observer-blocked")) return;
                publish("blocked", "40/40 with input, fuel and blocked output");
                advance(Phase.DELIVERED);
            }
            case DELIVERED -> {
                if (table == null || table.worldView().processing() || table.worldView().phase() != 15
                    || !table.getItem(0).isEmpty() || !table.getItem(1).isEmpty()
                    || !table.getItem(2).is(Items.BIRCH_PLANKS) || deliveryPackets() == 0 || pixelPackets() < 3) return;
                preparePhoto(mc, Phase.DELIVERED_PHOTO);
            }
            case DELIVERED_PHOTO -> {
                if (!photographed(mc, "remote-observer-delivered")) return;
                publish("delivered", "birch_planks, phase 15, particle packets " + deliveryPackets());
                advance(Phase.COLLECTED);
            }
            case COLLECTED -> {
                if (table == null || !table.getItem(2).isEmpty()) return;
                if (mc.gui.screen() != null || mc.player.inventoryMenu != mc.player.containerMenu)
                    throw new IllegalStateException("The observer opened a station menu");
                publish("received", WITNESS_NAME + " observed paid output, collection and " + deliveryPackets() + " delivery packet(s)");
                advance(Phase.ACK);
            }
            case ACK -> {
                if (!Files.isRegularFile(file("ack"))) return;
                ConvertTable.LOGGER.info("FROST_MULTIPLAYER_OBSERVER_PASS profile={} particles={} phaseChips={}", WITNESS_NAME, deliveryPackets(), pixelPackets());
                publish("observer-passed", WITNESS_NAME);
                advance(Phase.FINISHED);
                if (!managed) mc.stop();
            }
            case FINISHED -> { }
        }
    }

    private void preparePhoto(Minecraft mc, Phase next) {
        mc.gui.toastManager().clear();
        mc.gui.hud.getChat().clearMessages(false);
        image = null;
        photoTick = mc.level.getGameTime() + 2;
        advance(next);
    }

    private boolean photographed(Minecraft mc, String name) throws IOException {
        if (mc.level.getGameTime() < photoTick) return false;
        if (image == null) {
            Path folder = mc.gameDirectory.toPath().resolve("screenshots");
            Files.createDirectories(folder);
            var job = new CompletableFuture<Void>();
            image = job;
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), pixels -> {
                try (pixels) {
                    pixels.writeToFile(folder.resolve(name + ".png"));
                    job.complete(null);
                } catch (Exception failure) { job.completeExceptionally(failure); }
            });
        }
        if (!image.isDone()) return false;
        image.join();
        return true;
    }
}
