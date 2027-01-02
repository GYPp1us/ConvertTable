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

/** Sixteen real, player-built columns, a real machine, actual mining and physical degradation. */
public final class EngineEconomyGameTest {
  private static void check(boolean ok, String detail) {
    if (!ok) throw new AssertionError(detail);
  }

  private static UUID id(String s) {
    return UUID.nameUUIDFromBytes(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  private static boolean waitFor(String result) {
    if (result.equals("WAITING_IO")) return true;
    check(result.equals("OK"), result);
    return false;
  }

  @GameTest(maxTicks = 22000)
  public void overharvestProducesPhysicalAshAndRestRepairsIt(GameTestHelper h) {
    var level = h.getLevel();
    var root = h.absolutePos(new BlockPos(0, 70, 0));
    var device = root.offset(3, 1, 1);
    for (int x = -6; x <= 6; x++)
      for (int y = -6; y <= 5; y++)
        for (int z = -6; z <= 6; z++)
          if (Math.abs(x) == 6 || y == -6 || y == 5 || Math.abs(z) == 6)
            level.setBlockAndUpdate(root.offset(x, y, z), Blocks.GLASS.defaultBlockState());
    var tiles = new ArrayList<BlockPos>();
    var consents = new ArrayList<BiosphereApi.Consent>();
    for (int x = -1; x <= 2; x++)
      for (int z = -1; z <= 2; z++) {
        var p = root.offset(x, -3, z);
        tiles.add(p);
        level.setBlockAndUpdate(p.below(), Blocks.DIRT.defaultBlockState());
        consents.add(new BiosphereApi.Consent(p, BiosphereApi.Role.SURFACE));
        consents.add(new BiosphereApi.Consent(p.above(), BiosphereApi.Role.CLEARANCE));
      }
    var player = h.makeMockServerPlayerInLevel();
    var hand = InteractionHand.MAIN_HAND;
    player.setNoGravity(true);
    player.setPos(root.getX() + 1.4, root.getY(), root.getZ() + .5);
    player.setItemInHand(hand, new ItemStack(FrostRegistry.WAND));
    String tag = "s16/" + root.asLong() + "/" + level.getGameTime();
    var machine = id(tag + "/machine");
    var st =
        new Object() {
          int phase, tick, wait, period, accepted, manual;
          UUID core;
          BlockPos source, gray;
          boolean fullSeen, dormant;
        };
    h.onEachTick(
        () -> {
          st.tick++;
          if (st.phase == 0) {
            if (waitFor(BiosphereApi.seed(player, id(tag + "seed"), id(tag + "spirit"), root)))
              return;
            st.core = ((CoreEntity) level.getBlockEntity(root)).coreId();
            st.phase++;
            return;
          }
          var env = EngineModule.level(level);
          var c = env.stored(st.core);
          var view = BiosphereApi.inspect(level, c.id).orElseThrow();
          if (st.phase == 1) {
            if (waitFor(
                BiosphereApi.enroll(player, id(tag + "beds"), c.id, view.revision(), consents)))
              return;
            for (var p : tiles) {
              player.setItemInHand(hand, new ItemStack(Items.DIRT));
              var hit =
                  new BlockHitResult(
                      Vec3.atCenterOf(p.below()).add(0, .49, 0), Direction.UP, p.below(), false);
              check(
                  player
                      .getMainHandItem()
                      .useOn(new UseOnContext(player, hand, hit))
                      .consumesAction(),
                  "actual consent construction failed " + p);
            }
            var be = (CoreEntity) level.getBlockEntity(root);
            be.setItem(0, new ItemStack(Items.WHEAT_SEEDS));
            player.setItemInHand(hand, new ItemStack(FrostRegistry.WAND));
            st.phase++;
            return;
          }
          if (st.phase == 2) {
            if (!view.keySlot().item().equals("minecraft:wheat_seeds")) return;
            if (waitFor(
                BiosphereApi.configure(
                    player, id(tag + "lock"), c.id, view.revision(), "low", "meadow"))) return;
            st.phase++;
            return;
          }
          if (!"CLOSED".equals(view.seal()) || view.area() != 16) return;
          if (st.phase == 3) {
            if (!level.getBlockState(device).is(FrostRegistry.HARVESTER))
              level.setBlockAndUpdate(device, FrostRegistry.HARVESTER.defaultBlockState());
            if (waitFor(
                BiosphereApi.placeStone(
                    player,
                    id(tag + "socket"),
                    c.id,
                    view.revision(),
                    device,
                    BiosphereApi.Stone.HARVESTER))) return;
            st.phase++;
            return;
          }
          int ash = 0, paid = 0;
          int[] families = new int[4];
          for (var q : tiles) {
            var bed = c.beds.get(q.asLong());
            families[Book.FAMILIES.indexOf(bed.slate)]++;
            if (level.getBlockState(q).is(FrostRegistry.ASH)) ash++;
            var above = c.beds.get(q.above().asLong());
            if (above.cost > 0 && above.origin == CoreState.Origin.ECO) {
              paid++;
              if (st.source == null) st.source = q.above();
            }
          }
          // inspect() reports zero area while the incremental census is dirty. At this point
          // it has certified all sixteen physical columns, so its ash account must agree too.
          try {
            var field = Ecosystem.class.getDeclaredField("ashes");
            field.setAccessible(true);
            var cached = (Map<?, ?>) field.get(env);
            check(Objects.equals(cached.getOrDefault(c.id, null), ash == 0 ? null : ash)
                    || Objects.equals(cached.get(c.id), ash),
                "certified ash census differs from real columns: actual=" + ash
                    + " cached=" + cached.get(c.id));
          } catch (ReflectiveOperationException error) {
            throw new AssertionError("cannot read the real census", error);
          }
          if (st.tick % 800 == 0)
            System.out.println(
                "ENG-real16 stage="
                    + st.phase
                    + " tick="
                    + st.tick
                    + " periods="
                    + st.period
                    + " paid="
                    + paid
                    + " ash="
                    + ash
                    + " dormant="
                    + c.book.dormant
                    + " pressure="
                    + c.book.pressure
                    + " reason="
                    + c.reason);
          if (st.phase == 4 && paid >= 11 && ash == 0) {
            var output = new ItemStack(Items.DANDELION);
            String result =
                BiosphereApi.harvest(
                    level,
                    machine,
                    id(tag + "auto"),
                    c.id,
                    st.source,
                    device,
                    output,
                    (exact, ticket) -> {
                      if (!st.fullSeen) return false;
                      check(exact.is(Items.DANDELION) && exact.getCount() == 1, "machine sample");
                      st.accepted++;
                      return true;
                    });
            if (result.equals("OVER_CAP")) {
              c.loadedTick += 300;
              return;
            }
            if (result.equals("WAITING_IO")) return;
            if (!st.fullSeen) {
              check(
                  result.equals("OUTPUT_FULL")
                      && st.accepted == 0
                      && level.getBlockState(st.source).is(Blocks.DANDELION),
                  "blocked output consumed stock " + result);
              st.fullSeen = true;
              return;
            }
            check(
                result.equals("OK") && st.accepted == 1 && level.getBlockState(st.source).isAir(),
                "machine delivery " + result);
            check(
                BiosphereApi.harvest(
                        level,
                        machine,
                        id(tag + "auto"),
                        c.id,
                        st.source,
                        device,
                        output,
                        (x, t) -> {
                          throw new AssertionError("duplicate machine delivery");
                        })
                    .equals("OK"),
                "missing receipt");
            player.setItemInHand(hand, new ItemStack(Items.IRON_PICKAXE));
            for (var q : tiles) {
              var plant = q.above();
              if (c.beds.get(plant.asLong()).cost > 0) {
                check(player.gameMode.destroyBlock(plant), "legitimate harvest refused");
                st.manual++;
              }
            }
            check(
                st.manual >= 10 && c.book.pressure.intValue() == st.manual + 1,
                "unexpected debt " + c.book.pressure);
            st.phase = 5;
            st.wait = 0;
            System.out.println(
                "ENG-real16 charged machine=1 manual="
                    + st.manual
                    + " postDebit="
                    + c.book.pressure);
          }
          if (st.phase == 5 && c.book.dormant && ash > 0) {
            st.dormant = true;
            st.gray =
                tiles.stream()
                    .filter(q -> level.getBlockState(q).is(FrostRegistry.ASH))
                    .findFirst()
                    .orElseThrow();
            st.phase = 6;
            st.wait = 0;
            System.out.println(
                "ENG-real16 actual wither="
                    + st.gray
                    + " period="
                    + st.period
                    + " physical="
                    + level.getBlockState(st.gray));
          }
          if (st.phase == 6
              && st.dormant
              && !c.book.dormant
              && !level.getBlockState(st.gray).is(FrostRegistry.ASH)) {
            check(c.book.balance.signum() > 0, "false wake");
            System.out.println(
                "ENG-real16 rest repaired same paid column at "
                    + st.gray
                    + " state="
                    + level.getBlockState(st.gray)
                    + " period="
                    + st.period
                    + " full-retry-and-replay delivered exactly="
                    + st.accepted);
            st.phase = 7;
            h.succeed();
            return;
          }
          if (st.phase >= 7) return;
          boolean needWork =
              st.phase == 4 && (c.book.regen.intValue() > 0 || c.book.repair.intValue() > 0)
                  || st.phase == 5 && c.book.dormant && c.book.ashDemand.intValue() > 0
                  || st.phase == 6 && c.book.repair.intValue() > 0;
          if (needWork && ++st.wait < 120) return;
          st.wait = 0;
          for (int i = 0; i < 1200; i++) {
            c.book.advance(families, ash, c.lux(), c.ward());
            c.loadedTick++;
          }
          c.book.settleCredits(false, 0);
          st.period++;
        });
  }
}
