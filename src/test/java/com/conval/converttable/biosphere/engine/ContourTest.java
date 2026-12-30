package com.conval.converttable.biosphere.engine;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import java.io.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

final class ContourTest {
  private static final UUID CORE = UUID.fromString("5ae56eab-2247-4b9d-97f3-a4e779588ea2");
  private static final int SIDE = SurveyContours.SIDE;

  private record World(Wave[] wave, List<Set<BlockPos>> cells) {}

  private record Edge(int ring, BlockPos a, int axis) {}

  private static World run(BlockPos root, Wave.Space space, int... limits) {
    var waves = new Wave[3];
    var sets = new ArrayList<Set<BlockPos>>();
    for (int i = 0; i < 3; i++) {
      var w = waves[i] = new Wave(root.asLong());
      var actual = new HashSet<BlockPos>();
      sets.add(actual);
      for (int k = 0; w.head() <= limits[i]; k++) {
        assertTrue(k < 100000);
        w.step(
            limits[i],
            space,
            (p, c) -> {
              actual.add(BlockPos.of(p));
              return true;
            });
      }
    }
    return new World(waves, sets);
  }

  private static ContourSlice.Photo take(World world, BlockPos origin, int loaded) {
    int noData = 0;
    for (int i = 0; i < 3; i++) if (world.wave[i].settled == 0) noData |= 1 << i;
    return new ContourSlice.Photo(
        origin,
        12345,
        7,
        193,
        noData,
        loaded,
        -512,
        511,
        (r, s) -> world.wave[r].observationPage(s));
  }

  private static SurveyContours.Frame walk(ContourSlice.Photo photo, int rows) {
    var w = new ContourSlice(photo);
    if (rows < ContourSlice.TOTAL) {
      w.step(rows);
      assertThrows(IllegalStateException.class, () -> w.finish(CORE));
    }
    while (!w.done()) w.step(rows);
    return w.finish(CORE);
  }

  private static BlockPos along(BlockPos p, int axis, int n) {
    return p.offset(axis == 0 ? n : 0, axis == 1 ? n : 0, axis == 2 ? n : 0);
  }

  private static Set<Edge> expand(SurveyContours.Frame frame) {
    var edges = new HashSet<Edge>();
    for (var s : frame.segments()) {
      int axis =
          s.start().getX() != s.end().getX() ? 0 : s.start().getY() != s.end().getY() ? 1 : 2;
      int n = s.start().distManhattan(s.end());
      for (int i = 0; i < n; i++)
        assertTrue(
            edges.add(new Edge(s.ring(), along(s.start(), axis, i), axis)), "duplicated edge");
    }
    return edges;
  }

  /**
   * Independent face oracle: enumerate exposed voxel squares and retain edges incident to faces
   * with more than one normal axis. No stencil, compact encoding or Wave query from production.
   */
  private static Set<Edge> oracle(List<Set<BlockPos>> rings, BlockPos o) {
    Map<Edge, Set<Integer>> normals = new HashMap<>();
    for (int r = 0; r < 3; r++) {
      var occupied = rings.get(r);
      for (var p : occupied)
        for (int a = 0; a < 3; a++)
          for (int sign : new int[] {-1, 1}) {
            if (occupied.contains(along(p, a, sign))) continue;
            var base = sign > 0 ? along(p, a, 1) : p;
            int b = (a + 1) % 3, c = (a + 2) % 3;
            for (int t = 0; t <= 1; t++) {
              normals
                  .computeIfAbsent(new Edge(r, along(base, b, t), c), x -> new HashSet<>())
                  .add(a);
              normals
                  .computeIfAbsent(new Edge(r, along(base, c, t), b), x -> new HashSet<>())
                  .add(a);
            }
          }
    }
    var ans = new HashSet<Edge>();
    for (var e : normals.entrySet()) {
      if (e.getValue().size() < 2) continue;
      var a = e.getKey().a.subtract(o);
      var b = along(a, e.getKey().axis, 1);
      if (a.getX() >= 0
          && a.getY() >= 0
          && a.getZ() >= 0
          && b.getX() <= SIDE
          && b.getY() <= SIDE
          && b.getZ() <= SIDE) ans.add(e.getKey());
    }
    return ans;
  }

  private static World hall(int dir, BlockPos root) {
    return run(
        root,
        p -> {
          int x = (BlockPos.getX(p) - root.getX()) * dir, z = BlockPos.getZ(p) - root.getZ();
          return BlockPos.getY(p) == root.getY()
                  && ((z == 0 && x >= 0 && x <= 7) || (x == 7 && z >= 0 && z <= 5))
              ? Wave.Cell.PASS
              : Wave.Cell.WALL;
        },
        100,
        75,
        40);
  }

  private static void exhibit(String label, SurveyContours.Frame frame) {
    StringJoiner data = new StringJoiner(";");
    for (var e : frame.segments()) {
      data.add(
          e.ring()
              + ","
              + e.start().getX()
              + ","
              + e.start().getY()
              + ","
              + e.start().getZ()
              + ","
              + e.end().getX()
              + ","
              + e.end().getY()
              + ","
              + e.end().getZ());
    }
    System.out.println("CON_GEOMETRY " + label + " " + data);
  }

  @Test
  void mirroredBentCorridorsRetainIdentityAtEqualDepths() {
    var center = new BlockPos(2, 50, 2);
    var origin = SurveyContours.aperture(center);
    var east = hall(1, center);
    var west = hall(-1, center);
    assertArrayEquals(
        new int[] {100, 70, 40}, Arrays.stream(east.wave).mapToInt(w -> w.depth).toArray());
    assertArrayEquals(
        new int[] {100, 70, 40}, Arrays.stream(west.wave).mapToInt(w -> w.depth).toArray());
    var a = walk(take(east, origin, -1), 1);
    var b = walk(take(west, origin, -1), 7);
    exhibit("east", a);
    exhibit("west", b);
    var ea = expand(a);
    var eb = expand(b);
    assertEquals(oracle(east.cells, origin), ea);
    assertEquals(oracle(west.cells, origin), eb);
    assertNotEquals(ea, eb);
    var reflection = new HashSet<Edge>();
    for (var e : ea)
      reflection.add(
          new Edge(
              e.ring,
              new BlockPos(
                  2 * center.getX() + 1 - e.a.getX() - (e.axis == 0 ? 1 : 0),
                  e.a.getY(),
                  e.a.getZ()),
              e.axis));
    assertEquals(eb, reflection);
    System.out.println(
        "CON mirror edges "
            + ea.size()
            + " / "
            + eb.size()
            + ", wire "
            + a.byteSize()
            + " / "
            + b.byteSize());
  }

  @Test
  void closedShellDoorForeignCoreAndNegativeCoordinates() throws Exception {
    var root = new BlockPos(-16, -17, -33);
    var origin = root.offset(-7, -7, -7);
    var observations = new ArrayList<Set<Edge>>();
    for (int door = 0; door < 3; door++) {
      final int mode = door;
      Wave.Space space =
          p -> {
            int x = BlockPos.getX(p) - root.getX(),
                y = BlockPos.getY(p) - root.getY(),
                z = BlockPos.getZ(p) - root.getZ();
            if (Math.abs(x) > 5 || Math.abs(y) > 3 || Math.abs(z) > 5) return Wave.Cell.WALL;
            if (mode == 2 && x > 1 && z == 0) return Wave.Cell.FOREIGN;
            if (x == 1 && !(mode != 0 && y == 0 && z == 0)) return Wave.Cell.WALL;
            return Wave.Cell.PASS;
          };
      World w = run(root, space, 150, 100, 60);
      var f = walk(take(w, origin, -1), 13);
      var got = expand(f);
      var expected = oracle(w.cells, origin);
      int mask = 0;
      for (int r = 0; r < 3; r++) {
        final int ring = r;
        var truth =
            expected.stream()
                .filter(e -> e.ring == ring)
                .collect(java.util.stream.Collectors.toSet());
        long runCount =
            truth.stream()
                .filter(e -> !truth.contains(new Edge(ring, along(e.a, e.axis, -1), e.axis)))
                .count();
        var returned =
            got.stream().filter(e -> e.ring == ring).collect(java.util.stream.Collectors.toSet());
        assertEquals(
            truth,
            returned,
            "a ring inherits spare body budget rather than clipping geometry that fits");
        assertEquals(runCount, f.segments().stream().filter(e -> e.ring() == ring).count());
        System.out.println(
            "CON_APERTURE mode="
                + mode
                + " ring="
                + ring
                + " oracleRuns="
                + runCount
                + " exactUnitEdges="
                + truth.size()
                + " returnedUnits="
                + returned.size());
      }
      assertEquals(
          mask,
          f.clippedMask(),
          "only prove truncation when the independent oracle exceeds the published format budget");
      var settled = run(root, space, 280, 240, 190);
      var full = walk(take(settled, origin, -1), 17);
      assertEquals(0, full.clippedMask());
      assertEquals(
          oracle(settled.cells, origin),
          expand(full),
          "all three converged door/shell surfaces must match exactly");
      exhibit("settled" + mode, full);
      exhibit("room" + mode, f);
      observations.add(got);
      for (int i = 0; i < 3; i++) {
        var data = new ByteArrayOutputStream();
        w.wave[i].write(new DataOutputStream(data));
        w.wave[i] = Wave.read(new DataInputStream(new ByteArrayInputStream(data.toByteArray())));
      }
      assertEquals(f, walk(take(w, origin, -1), 11), "same committed geometry after reload");
    }
    assertNotEquals(observations.get(0), observations.get(1));
    assertNotEquals(observations.get(1), observations.get(2));
  }

  @Test
  void aFrozenPictureCannotMixNewCommitsAndAnUnloadedSeamCannotBecomeAnEdge() {
    var root = new BlockPos(13, 30, 4);
    var o = root.offset(-4, -7, -4);
    var w = hall(1, root);
    var old = take(w, o, -1);
    var before = oracle(w.cells, o);
    for (int r = 0; r < 3; r++) {
      var wave = w.wave[r];
      var cells = w.cells.get(r);
      while (wave.head() <= 115)
        wave.step(
            115,
            p -> Wave.Cell.PASS,
            (p, c) -> {
              cells.add(BlockPos.of(p));
              return true;
            });
    }
    assertEquals(before, expand(walk(old, 6)), "no post-capture mutation");
    int nx = ((o.getX() + SIDE) >> 4) - ((o.getX() - 1) >> 4) + 1;
    int full = 0;
    for (int z = 0; z < 3; z++) full |= 1 << (z * nx); // x>=16 unloaded; no lookup there.
    int wanted = full;
    int[] reads = {0};
    var partial =
        new ContourSlice.Photo(
            o,
            124,
            2,
            3,
            0,
            wanted,
            -64,
            319,
            (r, s) -> {
              assertEquals(0, net.minecraft.core.SectionPos.x(s));
              reads[0]++;
              return w.wave[r].observationPage(s);
            });
    var f = walk(partial, 9);
    assertEquals(7, f.unloadedMask());
    assertTrue(reads[0] > 0);
    var allowed = oracle(w.cells, o);
    for (var e : expand(f)) {
      assertTrue(e.a.getX() < 16, "no fake cap on missing chunk");
      assertTrue(allowed.contains(e));
    }
  }

  @Test
  void coldPagesNeverStartIoAndMissingRingNeverMeansComplete() {
    var root = new BlockPos(13, 21, -10);
    var w = hall(1, root);
    final int[] puts = {0}, gets = {0};
    for (var wave : w.wave) {
      wave.pager =
          new Wave.Pager() {
            public CompletableFuture<Void> put(long s, long st, byte[] b) {
              puts[0]++;
              return CompletableFuture.completedFuture(null);
            }

            public CompletableFuture<byte[]> get(long s, long st) {
              gets[0]++;
              throw new AssertionError("observation started IO");
            }
          };
      assertTrue(wave.spill());
    }
    int written = puts[0];
    var f = walk(take(w, root.offset(-8, -8, -8), -1), 2);
    assertEquals(7, f.coldMask());
    assertEquals(0, gets[0]);
    assertEquals(written, puts[0]);
    assertTrue(oracle(w.cells, f.origin()).containsAll(expand(f)));
    var a = run(root, p -> Wave.Cell.PASS, 0, -1, -1);
    assertEquals(6, walk(take(a, root.offset(-8, -8, -8), -1), 16).noDataMask());
    assertEquals(1, walk(take(a, root.offset(40, 0, 0), -1), 16).unobservedMask());
  }

  @Test
  void adversarialDensityBoundsEveryRingAndPacket() {
    var origin = new BlockPos(-8, 9, -9);
    var photo =
        new ContourSlice.Photo(
            origin,
            887,
            4,
            999,
            0,
            -1,
            -512,
            511,
            (r, s) -> {
              var bits = new long[64];
              var noise = new Random(s ^ (29L * r + 927));
              for (int i = 0; i < bits.length; i++) bits[i] = noise.nextLong();
              return bits;
            });
    var f = walk(photo, 6);
    assertEquals(7, f.clippedMask());
    assertEquals(7, f.windowMask());
    assertEquals(3 * SurveyContours.PER_RING, f.segments().size());
    var b = new FriendlyByteBuf(Unpooled.buffer());
    try {
      SurveyContours.CODEC.encode(b, f);
      assertEquals(f.byteSize(), b.readableBytes());
      assertEquals(SurveyContours.MAX_BYTES, b.readableBytes());
      assertEquals(f, SurveyContours.CODEC.decode(b));
      assertEquals(0, b.readableBytes());
      b.clear();
      SurveyContours.CODEC.encode(b, f);
      b.setShort(SurveyContours.WIRE_HEADER - 2, 4096);
      assertThrows(IllegalArgumentException.class, () -> SurveyContours.CODEC.decode(b));
      b.clear();
      SurveyContours.CODEC.encode(b, f);
      b.setMedium(SurveyContours.WIRE_HEADER, 0xffffff);
      assertThrows(IllegalArgumentException.class, () -> SurveyContours.CODEC.decode(b));
      System.out.println(
          "CON cap " + f.segments().size() + " segments, " + f.byteSize() + " bytes");
    } finally {
      b.release();
    }
  }
}
