package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * An actual Fabric server world with two contending cores, server-side players, ordinary lens
 * items, and the production incremental scheduler + codec. No fake network or renderer is counted.
 */
public final class ContourObservationGameTest {
  private static final int SPAN = 300, WARM = 60;

  private static void verify(boolean ok, String text) {
    if (!ok) throw new AssertionError(text);
  }

  private static long percentile(List<Long> values, double f) {
    var a = new ArrayList<>(values);
    Collections.sort(a);
    return a.isEmpty() ? 0 : a.get((int) Math.ceil(a.size() * f) - 1);
  }

  private static void locate(ServerPlayer p, BlockPos pos) {
    p.setPos(pos.getX() + 1.55, pos.getY(), pos.getZ() + .50);
  }

  private static final class Series {
    List<Long> scheduler = new ArrayList<>(),
        request = new ArrayList<>(),
        perTick = new ArrayList<>(),
        sizes = new ArrayList<>();
    int calls, ready, missing, wireCount;
    long sentBytes, beforeSamples = -1, lastSamples;

    void print(String label) {
      System.out.printf(
          Locale.ROOT,
          "CON_NATIVE mode=%s ticks=%d calls=%d ready=%d no_response=%d codec_frames=%d"
              + " body_bytes=%d sample_delta=%d scheduler_p95_ns=%d scheduler_p99_ns=%d"
              + " poll_encode_p95_ns=%d poll_encode_p99_ns=%d total_p95_ns=%d total_p99_ns=%d"
              + " bytes_p95=%d bytes_max=%d%n",
          label,
          perTick.size(),
          calls,
          ready,
          missing,
          wireCount,
          sentBytes,
          Math.max(0, lastSamples - beforeSamples),
          percentile(scheduler, .95),
          percentile(scheduler, .99),
          percentile(request, .95),
          percentile(request, .99),
          percentile(perTick, .95),
          percentile(perTick, .99),
          percentile(sizes, .95),
          percentile(sizes, 1));
    }
  }

  @GameTest(maxTicks = 4200)
  public void boundedHolderFramesInCompetingAirway(GameTestHelper h) {
    var l = h.getLevel();
    var server = l.getServer();
    var a = h.absolutePos(new BlockPos(0, 52, 0));
    var b = a.east(8);
    for (int x = -3; x <= 11; x++)
      for (int y = -2; y <= 2; y++)
        for (int z = -2; z <= 2; z++)
          if (x == -3 || x == 11 || y == -2 || y == 2 || z == -2 || z == 2)
            l.setBlockAndUpdate(a.offset(x, y, z), Blocks.GLASS.defaultBlockState());
    var ps = new ArrayList<ServerPlayer>();
    for (int i = 0; i < 4; i++) {
      var p = h.makeMockServerPlayerInLevel();
      p.setNoGravity(true);
      locate(p, a);
      ps.add(p);
    }
    var controller = ps.getFirst();
    controller.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FrostRegistry.WAND));
    var ops = List.of(UUID.randomUUID(), UUID.randomUUID());
    var escorts = List.of(UUID.randomUUID(), UUID.randomUUID());
    var ids = new UUID[2];
    var m =
        new Object() {
          int seeded, tick, awaited, quiet;
          long signature = Long.MIN_VALUE;
          boolean proof;
          final Series[] series = {new Series(), new Series(), new Series(), new Series()};
        };
    h.onEachTick(
        () -> {
          if (m.seeded < 2) {
            var center = m.seeded == 0 ? a : b;
            locate(controller, center);
            var res =
                BiosphereApi.seed(controller, ops.get(m.seeded), escorts.get(m.seeded), center);
            if (res.equals("WAITING_IO")) return;
            verify(res.equals("OK"), "seed " + m.seeded + " " + res);
            ids[m.seeded] = ((CoreEntity) l.getBlockEntity(center)).coreId();
            if (++m.seeded == 2)
              controller.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return;
          }
          if (!m.proof) {
            var e = EngineModule.observed(l);
            var ca = e.stored(ids[0]);
            var cb = e.stored(ids[1]);
            long signature = ca.frontierCommits + cb.frontierCommits;
            for (int band = 0; band < 3; band++)
              signature = signature * 257 + ca.rings[band].settled * 131 + cb.rings[band].settled;
            m.quiet = signature == m.signature ? m.quiet + 1 : 0;
            m.signature = signature;
            if (!e.observationReady()
                || ca.rings[2].settled < 10
                || cb.rings[2].settled < 10
                || ca.rings[0].settled + cb.rings[0].settled < 117
                || m.quiet < 80) {
              verify(++m.awaited < 2400, "two native cores did not acquire three active rings");
              return;
            }
            int[] occupied = new int[2];
            int intersection = 0;
            for (int x = -2; x <= 10; x++)
              for (int y = -1; y <= 1; y++)
                for (int z = -1; z <= 1; z++) {
                  long v = a.offset(x, y, z).asLong();
                  boolean first = e.stored(ids[0]).rings[0].reached(v),
                      second = e.stored(ids[1]).rings[0].reached(v);
                  if (first) occupied[0]++;
                  if (second) occupied[1]++;
                  if (first && second) intersection++;
                }
            verify(
                occupied[0] > 0 && occupied[1] > 0 && intersection == 0,
                "competing cores must not share outer cells");
            System.out.printf(
                Locale.ROOT,
                "CON_NATIVE shared_airway ownership=%d,%d overlap=%d%n",
                occupied[0],
                occupied[1],
                intersection);
            for (var p : ps) {
              locate(p, a.east(3));
              verify(
                  SurveyContours.query(p, ids[0]).isEmpty(), "non-holder obtained an observation");
            }
            var far = ps.get(3);
            far.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FrostRegistry.SURVEY));
            far.setPos(a.getX() + 98, a.getY(), a.getZ());
            verify(SurveyContours.query(far, ids[0]).isEmpty(), "distance gate");
            locate(far, b);
            verify(
                SurveyContours.query(far, UUID.randomUUID()).isEmpty(),
                "unknown/foreign core returned data");
            far.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            m.proof = true;
          }
          if (m.tick >= 4 * SPAN) {
            for (int i = 0; i < 4; i++)
              m.series[i].print(
                  new String[] {
                        "no_lens", "one_reader", "four_readers_same_core", "four_readers_two_cores"
                      }
                      [i]);
            verify(
                m.series[0].wireCount == 0 && m.series[0].missing == m.series[0].calls,
                "non-holder wrote a body");
            for (int i = 1; i < 4; i++)
              verify(m.series[i].ready > 0, "no genuine sampled frame for mode " + i);
            for (var p : ps) {
              p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
              p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
              verify(SurveyContours.query(p, ids[0]).isEmpty(), "post-stow request had data");
            }
            h.succeed();
            return;
          }
          int mode = m.tick / SPAN, at = m.tick % SPAN;
          if (at == 0) {
            for (int i = 0; i < 4; i++) {
              var p = ps.get(i);
              locate(p, a.east(3));
              p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
              p.setItemInHand(
                  InteractionHand.OFF_HAND,
                  mode == 0 || mode == 1 && i > 0
                      ? ItemStack.EMPTY
                      : new ItemStack(FrostRegistry.SURVEY));
            }
          }
          var group = m.series[mode];
          var metrics = SurveyContours.workMeter(server);
          long onPoll = 0;
          if (at % 12 == 0) {
            int readers = mode == 1 ? 1 : 4;
            for (int j = 0; j < readers; j++) {
              long start = System.nanoTime();
              var core = ids[mode == 3 && j % 2 == 1 ? 1 : 0];
              var answer = SurveyContours.query(ps.get(j), core);
              int n = 0;
              boolean usable = false;
              if (answer.isPresent()) {
                var f = answer.get();
                usable = f.state() == SurveyContours.State.READY && !f.segments().isEmpty();
                var buf = new FriendlyByteBuf(Unpooled.buffer(f.byteSize()));
                try {
                  SurveyContours.CODEC.encode(buf, f);
                  n = buf.readableBytes();
                  verify(n == f.byteSize() && n <= SurveyContours.MAX_BYTES, "contour byte limit");
                  if (at < WARM)
                    verify(f.equals(SurveyContours.CODEC.decode(buf)), "native round trip");
                } finally {
                  buf.release();
                }
                verify(f.core().equals(core), "cache crossed selected core");
              }
              long elapsed = System.nanoTime() - start;
              if (at >= WARM) {
                onPoll += elapsed;
                group.calls++;
                group.request.add(elapsed);
                if (n != 0) {
                  group.wireCount++;
                  group.sentBytes += n;
                  group.sizes.add((long) n);
                } else group.missing++;
                if (usable) group.ready++;
              }
            }
          }
          if (at >= WARM) {
            group.scheduler.add(metrics.tickNanos());
            group.perTick.add(metrics.tickNanos() + onPoll);
            if (group.beforeSamples < 0) group.beforeSamples = metrics.samples();
            group.lastSamples = metrics.samples();
          }
          m.tick++;
        });
  }
}
