package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/**
 * Server GameTests use the actual Fabric registry, block writes, loaded chunks, physical hopper and
 * lifecycle port.
 */
public class EngineGameTest {
  private static void check(boolean v, String why) {
    if (!v) throw new AssertionError(why);
  }

  private static UUID id(String s) {
    return UUID.nameUUIDFromBytes(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  @GameTest(maxTicks = 12000)
  public void sealedRoomBreachReplugAndProtection(GameTestHelper h) {
    var level = h.getLevel();
    var root = h.absolutePos(new BlockPos(0, 15, 0));
    var room = root.offset(2, 0, 0);
    var wall = room.offset(5, 0, 0);
    var bed = room.offset(0, -1, 1);
    var chest = room.offset(0, -1, -2);
    var hand = InteractionHand.MAIN_HAND;
    var before = level.getBiome(wall.east());
    boolean dry = !before.is(net.minecraft.world.level.biome.Biomes.DESERT);
    var wanted =
        dry
            ? net.minecraft.world.level.biome.Biomes.DESERT
            : net.minecraft.world.level.biome.Biomes.PLAINS;
    String pool = dry ? "dryland" : "meadow";
    System.out.println(
        "ENG original=" + before.unwrapKey() + " target=" + wanted + " root=" + root);
    for (int x = -5; x <= 5; x++)
      for (int y = -4; y <= 4; y++)
        for (int z = -5; z <= 5; z++)
          if (Math.abs(x) == 5 || Math.abs(y) == 4 || Math.abs(z) == 5)
            level.setBlockAndUpdate(room.offset(x, y, z), Blocks.GLASS.defaultBlockState());
    level.setBlockAndUpdate(bed.below(), Blocks.DIRT.defaultBlockState());
    level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
    level.setBlockAndUpdate(chest.east(), Blocks.CRAFTING_TABLE.defaultBlockState());
    level.setBlockAndUpdate(chest.west(), Blocks.STONE.defaultBlockState());
    var player = h.makeMockServerPlayerInLevel();
    player.setNoGravity(true);
    player.setPos(root.getX() + 1.8, root.getY(), root.getZ() - .8);
    player.setItemInHand(hand, new ItemStack(FrostRegistry.WAND));
    String tag = root.asLong() + "/" + level.getGameTime();
    var op = id(tag + "seed");
    var escort = id(tag + "escort");
    var state =
        new Object() {
          int step, t;
          long outsideBefore;
          UUID core;
          String after;
          int minutes, waitCredit;
          boolean mined, sawDormant, produced, paid, started;
          long matured;
          long configureRevision = -1, meadowRevision = -1;
        };
    h.onEachTick(
        () -> {
          state.t++;
          if (state.t % 160 == 0)
            System.out.println(
                "ENG-game stage="
                    + state.step
                    + " t="
                    + state.t
                    + " snap="
                    + (state.core == null ? "-" : BiosphereApi.inspect(level, state.core)));
          if (state.step == 0) {
            String r = BiosphereApi.seed(player, op, escort, root);
            if (r.equals("WAITING_IO")) return;
            check(r.equals("OK"), "seed=" + r);
            var be = (CoreEntity) level.getBlockEntity(root);
            state.core = be.coreId();
            check(BiosphereApi.seed(player, op, escort, root).equals("OK"), "identical replay");
            check(
                BiosphereApi.seed(player, op, escort, root.east()).equals("CONFLICT"),
                "changed ticket must fail");
            state.step++;
            return;
          }
          var view = BiosphereApi.inspect(level, state.core).orElseThrow();
          if (state.step == 1) {
            String r =
                BiosphereApi.enroll(
                    player,
                    id(tag + "bed"),
                    state.core,
                    view.revision(),
                    List.of(
                        new BiosphereApi.Consent(bed, BiosphereApi.Role.SURFACE),
                        new BiosphereApi.Consent(bed.above(), BiosphereApi.Role.CLEARANCE)));
            if (r.equals("WAITING_IO")) return;
            check(r.equals("OK"), "enroll=" + r);
            player.setItemInHand(hand, new ItemStack(Items.DIRT));
            var hit =
                new BlockHitResult(
                    Vec3.atCenterOf(bed.below()).add(0, .49, 0), Direction.UP, bed.below(), false);
            var place = player.getMainHandItem().useOn(new UseOnContext(player, hand, hit));
            check(
                place.consumesAction() && level.getBlockState(bed).is(Blocks.DIRT),
                "real BlockItem construction / " + place);
            player.setItemInHand(hand, new ItemStack(FrostRegistry.WAND));
            ((CoreEntity) level.getBlockEntity(root))
                .setItem(0, new ItemStack(dry ? Items.CACTUS : Items.WHEAT_SEEDS));
            state.step++;
            return;
          }
          if (state.step == 2) {
            // Physical slot edits are sampled by the server. Pin the exact request the player
            // signs;
            // retrying one operation id with a different revision correctly yields CONFLICT.
            if (!view.keySlot().item().equals(dry ? "minecraft:cactus" : "minecraft:wheat_seeds"))
              return;
            if (state.configureRevision < 0) state.configureRevision = view.revision();
            String r =
                BiosphereApi.configure(
                    player, id(tag + "climate"), state.core, state.configureRevision, "high", pool);
            if (r.equals("WAITING_IO")) return;
            check(r.equals("BAD_INPUT"), "wrong terrain must reject: " + r);
            String good =
                BiosphereApi.configure(
                    player, id(tag + "proper"), state.core, state.configureRevision, "low", pool);
            if (good.equals("WAITING_IO")) return;
            check(good.equals("OK"), "configure=" + good);
            state.step++;
            return;
          }
          if (state.step == 3) {
            if (!view.seal().equals("CLOSED")
                || view.area() != 1
                || !level.getBiome(room).is(wanted)) return;
            check(view.distances().stream().allMatch(n -> n >= 20), "three actual waves");
            check(
                level.getBiome(wall.east()).equals(before),
                "biome escaped before opening wall: "
                    + before
                    + " -> "
                    + level.getBiome(wall.east()));
            check(
                level.getBlockState(chest).is(Blocks.CHEST)
                    && level.getBlockState(chest.east()).is(Blocks.CRAFTING_TABLE)
                    && level.getBlockState(chest.west()).is(Blocks.STONE),
                "protected construction changed");
            level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            state.step++;
            return;
          }
          if (state.step == 4) {
            var s = BiosphereApi.survey(level, state.core).orElseThrow();
            if (!s.core().seal().equals("OPEN")
                || !level.getBiome(wall.east()).is(wanted)
                || s.suspectedHoles().getOrDefault(wall, 0) != 1) return;
            check(s.core().area() == 0, "open area paid for a bed");
            level.setBlockAndUpdate(wall, Blocks.GLASS.defaultBlockState());
            state.step++;
            return;
          }
          if (state.step == 5) {
            if (!view.seal().equals("CLOSED") || view.area() != 1) return;
            check(level.getBiome(wall.east()).is(wanted), "repair erased external terrain");
            System.out.println("ENG-seal-clientside-independent " + view);
            state.step++;
            return;
          }
          if (state.step == 6) {
            var physical = (CoreEntity) level.getBlockEntity(root);
            physical.setItem(0, new ItemStack(Items.WHEAT_SEEDS));
            if (!view.keySlot().item().equals("minecraft:wheat_seeds")) return;
            if (state.meadowRevision < 0) state.meadowRevision = view.revision();
            String r =
                BiosphereApi.configure(
                    player, id(tag + "meadow"), state.core, state.meadowRevision, "low", "meadow");
            if (r.equals("WAITING_IO")) return;
            check(r.equals("OK"), "configure meadow=" + r);
            state.step++;
            return;
          }
          if (state.step == 7) {
            if (!view.seal().equals("CLOSED") || view.area() != 1) return;
            var env = EngineModule.level(level);
            var c = env.stored(state.core);
            var b = c.beds.get(bed.asLong());
            var air = c.beds.get(bed.above().asLong());
            if (state.t % 80 == 0)
              System.out.println(
                  "ENG-ledger minute="
                      + state.minutes
                      + " stock="
                      + c.book.stock
                      + " regen="
                      + c.book.regen
                      + " origin="
                      + b.origin
                      + " bed="
                      + b.state
                      + " plant="
                      + air.state
                      + " slate="
                      + Arrays.toString(c.book.slates)
                      + " reason="
                      + c.reason);
            // Clock fixture only: each call supplies 1 actually certified column for 1200 separate
            // loaded samples.
            // No test writes B, S, ash, material credit, slate credit or a slot for this production
            // path.
            int batches = state.paid ? 80 : 1;
            if (!state.paid
                && !state.mined
                && (c.book.regen.intValue() > 0 || c.book.repair.intValue() > 0)) {
              if (++state.waitCredit < 200) batches = 0;
              else state.waitCredit = 0;
            } else state.waitCredit = 0;
            for (int run = 0; run < batches; run++) {
              int count = view.area();
              int[] actual = new int[4];
              actual[Book.FAMILIES.indexOf(b.slate)] = count;
              long beforeMinute = c.book.minutes;
              for (int tick = 0; tick < 1200; tick++) {
                c.book.advance(actual, b.ash ? 1 : 0, c.lux(), c.ward());
                c.loadedTick++;
              }
              if (c.book.minutes != beforeMinute) {
                c.book.settleCredits(false, 0);
                state.minutes++;
              }
              if (!state.paid && (c.book.regen.intValue() > 0 || c.book.repair.intValue() > 0))
                break;
            }
            if (air.cost > 0 && !state.paid) {
              state.paid = true;
              state.started = true;
              System.out.println(
                  "ENG-first-paid-real-plant="
                      + level.getBlockState(bed.above())
                      + " stock="
                      + c.book.stock);
            }
            if (state.paid
                && !state.mined
                && ((CoreEntity) level.getBlockEntity(root)).getItem(1).isEmpty()) return;
            if (state.paid && !state.mined) {
              var be = (CoreEntity) level.getBlockEntity(root);
              check(!be.getItem(1).isEmpty(), "mature escrow empty");
              state.produced = true;
              state.matured = state.minutes;
              check(c.book.stock.signum() > 0, "no economic funding");
              player.setItemInHand(hand, new ItemStack(Items.IRON_PICKAXE));
              check(player.gameMode.destroyBlock(bed.above()), "actual player did not harvest");
              check(c.book.pressure.signum() > 0, "real harvest failed to charge");
              state.mined = true;
              state.paid = false;
              return;
            }
            if (state.mined && c.book.dormant) state.sawDormant = true;
            if (state.mined && state.sawDormant && !c.book.dormant) {
              check(state.produced, "no physical payout");
              System.out.println(
                  "ENG-economic-real=paid plant, matured physical slate at accelerated minute "
                      + state.matured
                      + ", player mined, dormancy, recovery at "
                      + state.minutes);
              h.succeed();
              state.step++;
              return;
            }
            if (state.minutes > 7000 && !state.mined)
              throw new AssertionError(
                  "One column never delivered a funded physical slate: " + view);
            return;
          }
        });
  }

  @GameTest(maxTicks = 200)
  public void physicalOutputEscrowAndNativeHopper(GameTestHelper h) {
    var level = h.getLevel();
    var core = h.absolutePos(new BlockPos(0, 4, 0));
    level.setBlockAndUpdate(core.below(), Blocks.HOPPER.defaultBlockState());
    level.setBlockAndUpdate(core, FrostRegistry.CORE.defaultBlockState());
    var be = (CoreEntity) level.getBlockEntity(core);
    be.setItem(0, new ItemStack(Items.CACTUS));
    var slate =
        com.conval.converttable.biosphere.registry.KeyCatalog.UNWROUGHT_FACET.displayStack();
    check(be.issue(slate, "checkout-1") && be.issue(slate, "checkout-1"), "idempotent escrow");
    check(be.getItem(1).getCount() == 1, "same receipt minted two");
    check(
        !be.canPlaceItemThroughFace(0, slate, Direction.UP)
            && !be.canTakeItemThroughFace(0, new ItemStack(Items.CACTUS), Direction.DOWN),
        "key hopper rules");
    h.onEachTick(
        () -> {
          var hopper =
              (net.minecraft.world.level.block.entity.HopperBlockEntity)
                  level.getBlockEntity(core.below());
          if (hopper.getItem(0).isEmpty()) return;
          check(
              hopper.getItem(0).getCount() == 1
                  && be.getItem(1).isEmpty()
                  && be.getItem(0).is(Items.CACTUS),
              "physical hopper output");
          check(be.issue(slate, "checkout-1") && be.getItem(1).isEmpty(), "replay after extract");
          h.succeed();
        });
  }

  @GameTest(maxTicks = 240)
  public void nativeFeaturesPlanIntoDetachedChunksOnly(GameTestHelper h) {
    var l = h.getLevel();
    var trackedChunk = l.getChunkAt(h.absolutePos(new BlockPos(0, 0, 0)));
    int exact =
        com.conval.converttable.biosphere.engine.mixin.BiomePacketSize.snowline$size(trackedChunk);
    check(
        exact
            == new net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket.ChunkBiomeData(
                    trackedChunk)
                .buffer()
                .length,
        "predicted native packet length changed");
    System.out.println("ENG-native-packet precise bytes=" + exact);
    var gen = l.getChunkSource().getGenerator();
    var fs = l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.FEATURE);
    var ore =
        fs.getOrThrow(
                net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.FEATURE,
                    net.minecraft.resources.Identifier.parse("minecraft:ore_coal")))
            .value();
    var tree =
        fs.getOrThrow(
                net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.FEATURE,
                    net.minecraft.resources.Identifier.parse("minecraft:oak")))
            .value();
    var p = new BlockPos(16, 24, 16);
    var palettes =
        net.minecraft.world.level.chunk.PalettedContainerFactory.create(l.registryAccess());
    // Detached work uses real native configured feature entries and never obtains the running
    // Level.
    var f =
        java.util.concurrent.CompletableFuture.supplyAsync(
            () -> {
              int touched = 0, chunks = 0;
              for (int seed = 0; seed < 12 && chunks < 2; seed++) {
                var result =
                    DetachedFeatures.ore(
                        ore, gen, palettes, p, Blocks.STONE.defaultBlockState(), seed);
                touched = Math.max(touched, result.blocks().size());
                chunks =
                    Math.max(
                        chunks,
                        (int)
                            result.blocks().keySet().stream()
                                .map(
                                    x ->
                                        new net.minecraft.world.level.ChunkPos(
                                            x.getX() >> 4, x.getZ() >> 4))
                                .distinct()
                                .count());
              }
              check(
                  touched > 0 && chunks >= 2,
                  "No native vein crossed a genuine detached chunk boundary: "
                      + touched
                      + "/"
                      + chunks);
              int writes = 0, effects = 0, blocked = 0;
              String last = "";
              for (int seed = 0; seed < 16 && writes == 0; seed++) {
                try {
                  var result = DetachedFeatures.tree(tree, gen, p, seed);
                  writes = result.blocks().size();
                  effects = result.effects().size();
                } catch (DetachedFeatures.Unsupported tooLarge) {
                  last = tooLarge.getMessage();
                  blocked++;
                }
              }
              check(
                  writes > 0 && writes <= 64,
                  "No whole native tree: " + last + " (" + blocked + " rejected)");
              return "ENG-native-detached blockWrites="
                  + touched
                  + " touchedChunks="
                  + chunks
                  + " wholeTree="
                  + writes
                  + " scheduledLeafUpdates="
                  + effects
                  + " oversizedRejected="
                  + blocked;
            });
    h.onEachTick(
        () -> {
          if (!f.isDone()) return;
          System.out.println(f.join());
          h.succeed();
        });
  }
}
