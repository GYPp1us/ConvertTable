package com.conval.converttable.biosphere.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

final class EngineTest {
  static long p(int x, int y, int z) {
    return BlockPos.asLong(x, y, z);
  }

  static byte[] snapshot(Wave w) throws Exception {
    var a = new ByteArrayOutputStream();
    w.write(new DataOutputStream(a));
    return a.toByteArray();
  }

  static void run(Wave w, int limit, Wave.Space space) {
    for (int i = 0; w.head() <= limit; i++) {
      assertTrue(i < 2_000_000, "stalled bucket");
      w.step(limit, space, (p, d) -> true);
    }
  }

  @Test
  void independentClocksAt80() {
    var c = new CoreState(UUID.randomUUID(), UUID.randomUUID(), p(-15, 0, -16), 0);
    var line =
        (Wave.Space)
            (p ->
                BlockPos.getY(p) == 0 && BlockPos.getZ(p) == -16 ? Wave.Cell.PASS : Wave.Cell.WALL);
    c.clock100 = 8000;
    for (int i = 0; i < 3; i++) run(c.rings[i], c.limit(i), line);
    assertArrayEquals(
        new int[] {400, 350, 120}, Arrays.stream(c.rings).mapToInt(r -> r.depth).toArray());
  }

  @Test
  void guardCornersAndResumeAtNegativeSection() throws Exception {
    long base = p(-16, 0, -16);
    var blocked =
        (Wave.Space)
            (q -> {
              int x = BlockPos.getX(q) + 16, y = BlockPos.getY(q), z = BlockPos.getZ(q) + 16;
              return Math.abs(x) + Math.abs(y) + Math.abs(z) > 10
                      || x == 1 && y == 0 && z == 0
                      || x == 0 && y == 1 && z == 0
                  ? Wave.Cell.WALL
                  : Wave.Cell.PASS;
            });
    var a = new Wave(base);
    run(a, 17, blocked);
    assertFalse(a.reached(p(-15, 1, -16)));
    assertFalse(a.reached(p(-15, 1, -15)));
    var b = Wave.read(new DataInputStream(new ByteArrayInputStream(snapshot(a))));
    run(a, 94, blocked);
    run(b, 94, blocked);
    assertEquals(a.settled, b.settled);
    for (int x = -26; x < -5; x++)
      for (int y = -10; y < 11; y++)
        for (int z = -26; z < -5; z++) assertEquals(a.distance(p(x, y, z)), b.distance(p(x, y, z)));
  }

  @Test
  void pageFormatsAndCRC() throws Exception {
    var pg = new Wave.Page();
    pg.mark(0);
    pg.mark(4095);
    assertArrayEquals(new byte[] {1, 0, 0, 15, -1}, pg.bits());
    var r = new Wave.Page();
    r.decode(pg.bits());
    assertTrue(r.reached(4095));
    for (int i = 0; i < 4096; i += 2) pg.mark(i);
    assertEquals(513, pg.bits().length);
    r.decode(pg.bits());
    assertTrue(r.reached(2048));
    for (int i = 0; i < 4096; i++) pg.mark(i);
    assertArrayEquals(new byte[] {0}, pg.bits());
    assertThrows(IOException.class, () -> r.decode(new byte[] {1, 0, 1, 0, 1}));
    assertThrows(IOException.class, () -> r.decode(new byte[] {4}));
    assertNotEquals(Wave.crc(new byte[] {1}), Wave.crc(new byte[] {2}));
  }

  static class Room implements Closure.Space {
    Set<Long> holes = new HashSet<>();
    boolean missing;

    public Wave.Cell at(long q) {
      int x = BlockPos.getX(q), y = BlockPos.getY(q), z = BlockPos.getZ(q);
      if (missing && x == 2 && y == 0 && z == 0) return Wave.Cell.UNKNOWN;
      return Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) == 3 && !holes.contains(q)
          ? Wave.Cell.WALL
          : Wave.Cell.PASS;
    }

    public boolean exterior(long q) {
      return Math.abs(BlockPos.getX(q)) > 3
          || Math.abs(BlockPos.getY(q)) > 3
          || Math.abs(BlockPos.getZ(q)) > 3;
    }
  }

  private static Closure.Seal seal(Room s) {
    var q = new Closure(p(0, 0, 0));
    for (int i = 0; i < 5000 && q.pending(); i++) q.step(s);
    return q.state();
  }

  @Test
  void trueSealGapSideProofAndUnknown() {
    var r = new Room();
    long gap = p(3, 0, 0);
    assertEquals(Closure.Seal.CLOSED, seal(r));
    r.holes.add(gap);
    assertEquals(Closure.Seal.OPEN, seal(r));
    assertEquals(1, Closure.aperture(p(0, 0, 0), gap, r, 4096));
    r.holes.add(p(-3, 1, 0));
    assertEquals(0, Closure.aperture(p(0, 0, 0), gap, r, 4096));
    r.holes.clear();
    r.missing = true;
    assertEquals(Closure.Seal.UNKNOWN, seal(r));
  }

  @Test
  void certificateHasAnIndependentLoadedAndColdChunkWitness() {
    long origin = p(-16, 0, 0);
    Closure q = new Closure(origin);
    Closure.Space space =
        new Closure.Space() {
          public Wave.Cell at(long k) {
            int x = BlockPos.getX(k), y = BlockPos.getY(k), z = BlockPos.getZ(k);
            if (x == -17 && y == 0 && z == 0) return Wave.Cell.UNKNOWN;
            return y == 0 && z == 0 && x >= -16 && x < -13 ? Wave.Cell.PASS : Wave.Cell.WALL;
          }

          public boolean exterior(long k) {
            return false;
          }
        };
    while (q.pending()) q.step(space);
    assertEquals(3, q.popped());
    assertEquals(0, q.queued());
    assertEquals(1, q.missingColumns());
    assertEquals(Closure.Seal.UNKNOWN, q.state());
    assertTrue(q.touchesChunk(-2, 0));
    assertTrue(q.touchesChunk(-1, 0));
    assertFalse(q.touchesChunk(0, 0));
  }

  @Test
  void denseHeldSpatialBoundsMatchAnExhaustiveOracleAfterExactDeletions() {
    var origin = p(-13, 112, -3);
    var index = new HeldDistances();
    var pts = new java.util.HashMap<Long, Integer>();
    for (int y = -7; y < 8; y++)
      for (int x = -9; x <= 9; x++)
        for (int z = -8; z <= 8; z++) {
          long pos = p(-13 + x, 112 + y, -3 + z);
          int cost = Ecosystem.lowerBound(origin, pos) + (x == 1 && y == 0 ? 47 : 0);
          index.put(pos, cost);
          pts.put(pos, cost);
        }
    for (int phase = 0; phase < 2; phase++) {
      if (phase == 1)
        for (var it = pts.entrySet().iterator(); it.hasNext(); ) {
          var e = it.next();
          if ((BlockPos.getX(e.getKey()) & 3) != 0) continue;
          index.remove(e.getKey(), e.getValue());
          it.remove();
        }
      int global = java.util.Collections.min(pts.values());
      for (int j = 0; j < 79; j++) {
        long pos = p(-26 + j % 28, 107 + j % 13, -12 + (j * 7) % 22);
        int lower = Ecosystem.lowerBound(origin, pos);
        int exact = Integer.MAX_VALUE;
        for (var e : pts.entrySet())
          exact = Math.min(exact, e.getValue() + Ecosystem.lowerBound(e.getKey(), pos));
        for (int query : new int[] {lower, exact - 1, exact, exact + 1, exact + 30})
          assertEquals(exact < query, index.earlier(pos, query, global));
      }
    }
  }

  @Test
  void exactHeldWitnessIsRevokedWhenItsCellDisappearsOrIsReplaced() {
    var index = new HeldDistances();
    long near = p(-16, 112, -17), next = p(-15, 112, -17), distant = p(-40, 112, -40);
    index.put(near, 10);
    index.put(distant, 0);
    assertTrue(index.earlier(near, 11, 0));
    assertTrue(index.earlier(next, 21, 0));
    assertFalse(index.earlier(next, 20, 0)); // exact weighted equality is not earlier
    index.remove(near, 10);
    assertFalse(index.earlier(next, 21, 0));
    index.put(near, 12);
    assertTrue(index.earlier(next, 23, 0));
    index.put(near, 80);
    assertFalse(index.earlier(next, 23, 0));
    index.remove(near, 80);
    index.remove(distant, 0);
    assertFalse(index.earlier(next, 100, 0));
  }

  static void minute(Book b, int area, int ash) {
    for (int i = 0; i < 1200; i++) b.advance(new int[] {area, 0, 0, 0}, ash, 0, false);
    b.settleCredits(false, 0);
  }

  @Test
  void oneColumnCarriesAndLargeAreaIsLinear() {
    var tiny = new Book();
    for (int n = 0; n < 15; n++) {
      minute(tiny, 1, 0);
      assertEquals(0, tiny.regen.intValue());
    }
    minute(tiny, 1, 0);
    assertEquals(1, tiny.regen.intValue());
    var small = new Book();
    var big = new Book();
    minute(small, 256, 0);
    minute(big, 512, 0);
    assertEquals(16, small.regen.intValue());
    assertEquals(32, big.regen.intValue());
    assertEquals(0, small.stock.intValue());
    for (int i = 0; i < 600; i++) tiny.advance(new int[4], 0, 0, false);
    assertEquals(0, tiny.ticks);
  }

  @Test
  void overspendRestsAndSlateFundsAreNotDuplicated() {
    var b = new Book();
    for (int i = 0; i < 6; i++) {
      minute(b, 256, 0);
      if (b.regen.intValue() > 0) b.paid(b.regen.intValue(), false);
    }
    assertTrue(b.slates[0].signum() > 0);
    b.harvested(256);
    minute(b, 256, 0);
    assertTrue(b.dormant);
    assertTrue(b.ashDemand.signum() > 0);
    int n = 0;
    while (b.dormant && n++ < 50) {
      minute(b, 256, 24);
    }
    assertFalse(b.dormant);
    assertTrue(n >= 7);
    assertTrue(b.repair.signum() > 0);
  }

  @Test
  void sealedBookRoundTrip() throws Exception {
    var c = new CoreState(UUID.randomUUID(), UUID.randomUUID(), p(-17, 13, 22), 55);
    c.clock100 = 777;
    c.book.harvested(8);
    c.claims.add(p(0, 0, 0));
    c.beds.put(
        p(-19, 13, 22),
        new CoreState.Bed(
            "host", "minecraft:plains", "minecraft:stone", CoreState.Origin.ENROLLED, false));
    c.protectedEdits.add(p(8, 0, 0));
    var d = CoreState.decode(c.encode());
    assertEquals(c.id, d.id);
    assertEquals(c.book.pressure, d.book.pressure);
    assertEquals(c.protectedEdits, d.protectedEdits);
    assertEquals(c.beds.get(p(-19, 13, 22)).role, d.beds.get(p(-19, 13, 22)).role);
  }

  @Test
  void sqliteFenceBackupCorruptionAndUnacknowledged(@TempDir Path root) throws Exception {
    UUID id = UUID.randomUUID(), world;
    byte[] state = {9, 3, 5};
    try (var j = new Journal(root, "minecraft:overworld")) {
      world = j.initial.join().world();
      assertEquals("PREPARED", j.prepare("ticket", "one").join().state());
      assertEquals("one", j.prepare("ticket", "two").join().fingerprint());
      j.checkpoint(Map.of(id, state), Map.of("ticket", "OK"), false).join();
      j.backup(root.resolve("backup.sqlite")).join();
    }
    try (var j = new Journal(root, "minecraft:overworld")) {
      var r = j.initial.join();
      assertEquals(world, r.world());
      assertArrayEquals(state, r.cores().get(id));
      assertEquals("APPLIED", r.operations().get("ticket").state());
      j.checkpoint(Map.of(), Map.of("ticket", "OK"), true).join();
    }
    try (var j = new Journal(root, "minecraft:overworld")) {
      assertFalse(j.initial.join().operations().containsKey("ticket"));
      assertEquals("ACK", j.prepare("ticket", "one").join().state());
    }
    try (var db =
            DriverManager.getConnection(
                "jdbc:sqlite:" + root.resolve("minecraft_overworld.sqlite"));
        var s = db.createStatement()) {
      s.executeUpdate("UPDATE core SET crc=0");
    }
    try (var j = new Journal(root, "minecraft:overworld")) {
      assertThrows(java.util.concurrent.CompletionException.class, j.initial::join);
      assertNotNull(j.fault);
    }
  }

  @Test
  void climateDeckAndExactFrozenResources() throws Exception {
    try (var r =
        new InputStreamReader(
            getClass().getResourceAsStream("/data/convert_table/biosphere/catalog.json"))) {
      var c = new ClimateCatalog(r);
      assertEquals(57, c.biomes().size());
      assertEquals(16, c.pools().size());
      var w = UUID.fromString("12345678-1234-5678-1234-567812345678");
      var found = new HashSet<String>();
      for (int i = 0; i < 3; i++) found.add(c.choose(w, w, "meadow", "", i).biome());
      assertEquals(3, found.size());
      assertEquals("minecraft:desert", c.choose(w, w, "dryland", "minecraft:cactus", 2).biome());
      assertEquals(
          "convert_table:litura_andasa",
          c.transition(
              "minecraft:plains", "minecraft:desert", "surface", "minecraft:grass_block", true));
      assertNull(
          c.transition("mod:unknown", "minecraft:desert", "surface", "minecraft:dirt", true));
    }
  }

  @Test
  void sqliteColdPageEvictionReloadAndTamper(@TempDir Path dir) throws Exception {
    var id = UUID.randomUUID();
    long start = p(-32, 0, 0);
    var space =
        (Wave.Space)
            (q ->
                BlockPos.getZ(q) == 0
                        && BlockPos.getY(q) == 0
                        && BlockPos.getX(q) >= -32
                        && BlockPos.getX(q) < 33
                    ? Wave.Cell.PASS
                    : Wave.Cell.WALL);
    byte[] state;
    try (var db = new Journal(dir, "minecraft:overworld")) {
      db.initial.join();
      var w = new Wave(start);
      w.pager = db.pager(id, 0, 1);
      run(w, 650, space);
      assertTrue(w.spill());
      assertTrue(w.spill());
      assertEquals(2, w.coldCount());
      state = snapshot(w);
    }
    try (var db = new Journal(dir, "minecraft:overworld")) {
      db.initial.join();
      var w = Wave.read(new DataInputStream(new ByteArrayInputStream(state)));
      w.pager = db.pager(id, 0, 1);
      for (int x = -32; x <= 32; x++) {
        long at = p(x, 0, 0);
        for (int n = 0; n < 1000 && !w.reached(at); n++) Thread.sleep(1);
        assertTrue(w.reached(at));
      }
      assertEquals(0, w.coldCount());
    }
    try (var db =
            DriverManager.getConnection(
                "jdbc:sqlite:" + dir.resolve("minecraft_overworld.sqlite"));
        var u = db.createStatement()) {
      u.executeUpdate("UPDATE page SET crc=crc+1");
    }
    try (var db = new Journal(dir, "minecraft:overworld")) {
      db.initial.join();
      var w = Wave.read(new DataInputStream(new ByteArrayInputStream(state)));
      w.pager = db.pager(id, 0, 1);
      assertThrows(
          java.util.concurrent.CompletionException.class,
          () -> {
            for (int n = 0; n < 1000; n++) {
              for (int x = -32; x <= 32; x++) w.reached(p(x, 0, 0));
              Thread.sleep(1);
            }
          });
      assertNotNull(db.fault);
    }
  }

  @Test
  void offlineSlotSampleAndMachineQuotaSurviveRestart() throws Exception {
    var c = new CoreState(UUID.randomUUID(), UUID.randomUUID(), p(1, 64, -17), 101);
    var machine = UUID.randomUUID();
    c.lastObserved = 147;
    c.keySlot = new BiosphereApi.Slot("minecraft:cactus", 1, "{\"quantity\":1}");
    c.outputSlot =
        new BiosphereApi.Slot("convert_table:unwrought_facet", 3, "{\"componentWitness\":true}");
    c.meters.put(machine, new CoreState.Meter("complete-sample", 126, 487));
    var r = CoreState.decode(c.encode());
    assertEquals(147, r.lastObserved);
    assertEquals(c.keySlot, r.keySlot);
    assertEquals(c.outputSlot, r.outputSlot);
    assertEquals(c.meters.get(machine), r.meters.get(machine));
  }

  @Test
  void durableHeadDoesNotSeeOrphanedFuturePages(@TempDir Path root) throws Exception {
    var id = UUID.randomUUID();
    var c = new CoreState(id, UUID.randomUUID(), p(0, 0, 0), 42);
    var corridor =
        (Wave.Space)
            (q ->
                BlockPos.getY(q) == 0
                        && BlockPos.getZ(q) == 0
                        && BlockPos.getX(q) >= 0
                        && BlockPos.getX(q) < 97
                    ? Wave.Cell.PASS
                    : Wave.Cell.WALL);
    run(c.rings[0], 200, corridor);
    byte[] committed;
    try (var j = new Journal(root, "overworld")) {
      j.initial.join();
      var pages = new ArrayList<Journal.DiskPage>();
      committed =
          c.encode(
              (ring, sec, stamp, data) ->
                  pages.add(new Journal.DiskPage(id, ring, c.sealRev, sec, stamp, data)));
      checkPages(pages);
      j.storePages(pages).join();
      j.checkpoint(Map.of(id, committed), Map.of(), true).join();
      run(c.rings[0], 650, corridor);
      pages.clear();
      c.encode(
          (ring, sec, stamp, data) ->
              pages.add(new Journal.DiskPage(id, ring, c.sealRev, sec, stamp, data)));
      checkPages(pages);
      j.storePages(pages).join();
    }
    try (var j = new Journal(root, "overworld")) {
      var old = CoreState.decode(j.initial.join().cores().get(id));
      var w = old.rings[0];
      assertTrue(w.coldCount() >= 2);
      w.pager = j.pager(id, 0, old.sealRev);
      for (int n = 0; n < 800 && !w.reached(p(19, 0, 0)); n++) Thread.sleep(1);
      assertTrue(w.reached(p(19, 0, 0)));
      assertFalse(
          w.reached(p(22, 0, 0)), "future prepared page leaked through an older commit head");
      assertFalse(w.reached(p(55, 0, 0)));
    }
  }

  private static void checkPages(java.util.List<Journal.DiskPage> pages) {
    assertFalse(pages.isEmpty());
  }

  @Test
  void localCompetitionUsesWeightedBoundAndActualEligibilityEpochs() throws Exception {
    long root = p(-16, 4, -16);
    assertEquals(17, Ecosystem.lowerBound(root, p(-15, 5, -15)));
    assertEquals(41, Ecosystem.lowerBound(root, p(-13, 6, -15)));
    var c = new CoreState(UUID.randomUUID(), UUID.randomUUID(), root, 100);
    c.grant(100);
    c.clock100 = 200;
    c.grant(104);
    c.clock100 = 400;
    c.grant(106);
    c.clock100 = 600;
    c.grant(119);
    assertEquals(106, c.arrival(15));
    assertEquals(119, c.arrival(30));
    assertEquals(Long.MAX_VALUE, c.arrival(40));
    var re = CoreState.decode(c.encode());
    assertEquals(104, re.arrival(10));
    assertEquals(119, re.arrival(30));
  }

  @Test
  void normalizedColdClaimsAndOldReceiptsAreFetchedOnDemand(@TempDir Path root) throws Exception {
    UUID id = UUID.randomUUID();
    var c = new CoreState(id, UUID.randomUUID(), p(-17, 80, -1), 1);
    long old = p(-17, 80, -1), later = p(-18, 80, -1);
    c.claims.add(old);
    try (var j = new Journal(root, "minecraft:overworld")) {
      j.initial.join();
      var rows = new ArrayList<Journal.DiskPage>();
      byte[] head =
          c.encode(
              (band, sec, stamp, bytes) ->
                  rows.add(
                      new Journal.DiskPage(
                          id, band, band == 3 ? 0 : c.sealRev, sec, stamp, bytes)));
      assertTrue(rows.stream().anyMatch(r -> r.ring() == 3));
      j.storePages(rows).join();
      j.prepare("persisted", "do-not-redeliver").join();
      j.checkpoint(Map.of(id, head), Map.of("persisted", "OK"), true).join();
      c.claims.add(later);
      rows.clear();
      c.encode(
          (band, sec, stamp, bytes) ->
              rows.add(
                  new Journal.DiskPage(id, band, band == 3 ? 0 : c.sealRev, sec, stamp, bytes)));
      j.storePages(rows).join();
    }
    try (var j = new Journal(root, "minecraft:overworld")) {
      var prev = j.initial.join();
      assertFalse(prev.operations().containsKey("persisted"));
      assertEquals("ACK", j.prepare("persisted", "do-not-redeliver").join().state());
      var d = CoreState.decode(prev.cores().get(id));
      assertTrue(d.claims.anyCold());
      assertNull(d.claims.words(Wave.section(old)));
      d.claims.pager = j.pager(id, 3, 0);
      for (int k = 0; k < 1500 && d.claims.pending(Wave.section(old)); k++) Thread.sleep(1);
      assertTrue(d.claims.contains(old));
      assertFalse(d.claims.contains(later), "unpublished future ownership must not leak");
    }
  }

  @Test
  void typedHeadAndUniqueEconomicColumnRoundtrip(@TempDir Path path) throws Exception {
    var id = UUID.randomUUID();
    var c = new CoreState(id, UUID.randomUUID(), p(-17, 2, -1), 42);
    var parts = new StateParts();
    long key = net.minecraft.world.level.ChunkPos.pack(-17, -1);
    c.book.stock = java.math.BigDecimal.valueOf(3);
    try (var j = new Journal(path, "test:world")) {
      j.initial.join();
      var pages = new ArrayList<Journal.DiskPage>();
      byte[] head =
          c.encode(
              (kind, sec, stamp, b) ->
                  pages.add(
                      new Journal.DiskPage(id, kind, kind == 3 ? 0 : c.sealRev, sec, stamp, b)),
              parts);
      assertEquals(8, parts.rows.size());
      j.storePages(pages).join();
      j.checkpoint(
              Map.of(id, head),
              Map.of(),
              true,
              Map.of(id, parts),
              List.of(new Journal.Column(key, id, 19, 8, "sand", 2)))
          .join();
    }
    try (var j = new Journal(path, "test:world")) {
      var i = j.initial.join();
      var recovered = CoreState.decode(i.cores().get(id), i.parts().get(id));
      assertEquals(0, recovered.book.stock.compareTo(java.math.BigDecimal.valueOf(3)));
      assertEquals(19, j.column(key).join().orElseThrow().bedY());
      assertTrue(j.column(key + 1).join().isEmpty());
    }
    try (var db = DriverManager.getConnection("jdbc:sqlite:" + path.resolve("test_world.sqlite"));
        var st = db.createStatement()) {
      st.executeUpdate("UPDATE frontier SET crc=crc+1 WHERE slot=0");
    }
    try (var j = new Journal(path, "test:world")) {
      assertThrows(java.util.concurrent.CompletionException.class, j.initial::join);
      assertNotNull(j.fault);
    }
  }

  @Test
  void actualPendingSitesBoundContendersAcrossSignedSeams() throws Exception {
    long root = p(-1, 0, -16);
    var w = new Wave(root);
    assertEquals(0, w.contenderBound(root, 0, 20));
    assertEquals(14, w.contenderBound(p(0, 1, -16), 0, 20));
    assertTrue(w.contenderBound(p(32, 0, -16), 0, 20) > 20);
    Wave.Space tunnel =
        pos ->
            BlockPos.getY(pos) == 0 && BlockPos.getZ(pos) == -16 && BlockPos.getX(pos) >= -1
                ? Wave.Cell.PASS
                : Wave.Cell.WALL;
    run(w, 100, tunnel);
    assertEquals(110, w.head());
    assertEquals(110, w.contenderBound(p(10, 0, -16), 110, 130));
    assertEquals(120, w.contenderBound(p(11, 0, -16), 110, 130));
    assertTrue(w.contenderBound(p(-1, 0, -16), 110, 130) > 130);
    var re = Wave.read(new DataInputStream(new ByteArrayInputStream(snapshot(w))));
    assertEquals(
        w.contenderBound(p(11, 0, -16), 110, 130), re.contenderBound(p(11, 0, -16), 110, 130));
    assertEquals(-1, w.step(130, tunnel, (pos, d) -> false));
    assertEquals(110, w.head());
  }

  @Test
  void denseTentativeDistancesCostNoAdditionalScratchPages() throws Exception {
    var page = new Wave.Page();
    for (short i = 0; i < 2000; i++) page.put(i, (i * 7) % 501);
    page.put((short) 28, 4);
    var raw = new ByteArrayOutputStream();
    page.writeDistances(new DataOutputStream(raw));
    assertEquals(2 + 2000 * 6, raw.size());
    assertEquals(Integer.MAX_VALUE, page.best((short) 2000));
    try (var input = new DataInputStream(new ByteArrayInputStream(raw.toByteArray()))) {
      assertEquals(2000, input.readUnsignedShort());
      for (short i = 0; i < 2000; i++) {
        assertEquals(i, input.readShort());
        assertEquals(i == 28 ? 4 : (i * 7) % 501, input.readInt());
      }
      assertEquals(0, input.available());
    }
  }

  @Test
  void spatialFrontierBoundNeverExcludesAnActualPendingRoute() {
    Wave w = new Wave(p(-16, 0, -16));
    Wave.Space room =
        q -> {
          int x = BlockPos.getX(q) + 16, z = BlockPos.getZ(q) + 16;
          return BlockPos.getY(q) == 0 && Math.abs(x) <= 6 && Math.abs(z) <= 6 && !(x == 1 && z < 3)
              ? Wave.Cell.PASS
              : Wave.Cell.WALL;
        };
    for (int stage = 0; stage < 12; stage++) {
      int floor = w.head();
      assertNotEquals(Integer.MAX_VALUE, floor);
      int cap = floor + 20;
      for (int tx = -6; tx <= 6; tx++)
        for (int tz = -6; tz <= 6; tz++) {
          long target = p(-16 + tx, 0, -16 + tz);
          int exact = Integer.MAX_VALUE;
          for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++) {
              long at = p(-16 + x, 0, -16 + z);
              int known = w.distance(at);
              if (!w.reached(at) && known != Integer.MAX_VALUE)
                exact = Math.min(exact, known + Ecosystem.lowerBound(at, target));
            }
          int lower = w.contenderBound(target, floor, cap);
          if (exact <= cap)
            assertTrue(lower <= exact, "a reachable pending contender was excluded");
        }
      for (int n = 0; n < 10; n++) w.step(900, room, (q, d) -> true);
    }
  }

  @Test
  void clippedNearRowsMatchTheExactPendingCellScanAcrossNegativeSectionEdges() {
    long root = p(-16, 112, -16);
    Wave w = new Wave(root);
    Wave.Space room =
        q ->
            Math.abs(BlockPos.getX(q) + 16) <= 5
                    && Math.abs(BlockPos.getY(q) - 112) <= 5
                    && Math.abs(BlockPos.getZ(q) + 16) <= 5
                ? Wave.Cell.PASS
                : Wave.Cell.WALL;
    for (int stage = 0; stage < 12; stage++) {
      int floor = w.head();
      assertNotEquals(Integer.MAX_VALUE, floor);
      for (int j = 0; j < 15; j++) {
        int px = -19 + (j % 6), py = 109 + ((j * 3 + stage) % 7),
            pz = -19 + ((j * 5 + stage) % 7);
        long target = p(px, py, pz);
        for (int gap : new int[] {0, 9, 10, 19, 20, 29}) {
          int cap = floor + gap, radius = Math.min(2, gap / 10);
          int expected = Math.min(cap, floor + radius * 10 + 9) + 1;
          for (int x = px - radius; x <= px + radius; x++)
            for (int y = py - radius; y <= py + radius; y++)
              for (int z = pz - radius; z <= pz + radius; z++) {
                long cell = p(x, y, z);
                int d = w.distance(cell);
                if (!w.reached(cell) && d != Integer.MAX_VALUE)
                  expected = Math.min(expected, Math.max(floor, d) + Ecosystem.lowerBound(cell, target));
              }
          assertEquals(expected, w.contenderBound(target, floor, cap));
        }
      }
      for (int n = 0; n < 15; n++) w.step(300, room, (q, d) -> true);
    }
  }

  @Test
  void cpuDelayCannotTurnARealTiedFrontIntoAnEarlierGrant() throws Exception {
    var a = new CoreState(UUID.randomUUID(), UUID.randomUUID(), p(-19, 112, -16), 90);
    var b = new CoreState(UUID.randomUUID(), UUID.randomUUID(), p(-13, 112, -16), 90);
    // Two very different physical service schedules; only actual eligible steps are counted.
    for (int wall = 1; wall <= 180; wall++) {
      if (wall % 3 == 0 && a.clock100 < 1200) a.earn(a.tempo());
      if (wall % 11 == 0 && b.clock100 < 1200) b.earn(b.tempo());
      for (int d : new int[] {0, 10, 14, 17, 20, 30, 40, 60}) {
        long at = 90 + 2 * ((d + 9) / 10);
        assertEquals(at, a.prospectiveArrival(d));
        assertEquals(at, b.prospectiveArrival(d));
        assertTrue(a.distanceByEpoch(at) >= d && b.distanceByEpoch(at) >= d);
        if (d > 0) {
          assertTrue(a.distanceByEpoch(at - 1) < d);
          assertTrue(b.distanceByEpoch(at - 1) < d);
        }
      }
    }
    assertEquals(96, a.arrival(30));
    assertEquals(a.arrival(30), b.arrival(30));
    a.externalEvent(1000);
    assertEquals(96, a.prospectiveArrival(30));
    assertEquals(1002, a.prospectiveArrival(70));
    a.earn(a.tempo());
    a.earn(a.tempo());
    assertEquals(1002, a.arrival(70));
    var re = CoreState.decode(a.encode());
    assertEquals(a.effectiveEpoch, re.effectiveEpoch);
    assertEquals(1002, re.arrival(70));
  }

  @Test
  void slowGearProjectsOnlyItsActualFutureRateAndNeverGrantsAWrite() {
    var c = new CoreState(UUID.randomUUID(), UUID.randomUUID(), p(0, 0, 0), 200);
    c.stones.put(101, "SLOW");
    long projected = c.prospectiveArrival(10);
    assertEquals(206, projected);
    assertEquals(-1, c.distanceByEpoch(199));
    assertEquals(0, c.distanceByEpoch(205));
    assertEquals(10, c.distanceByEpoch(206));
    assertEquals(0, c.limit(0));
    for (int k = 0; k < 6; k++) c.earn(c.tempo());
    assertEquals(206, c.arrival(10));
    c.stones.put(102, "FROZEN");
    c.externalEvent(240);
    assertEquals(Long.MAX_VALUE, c.prospectiveArrival(20));
    assertEquals(10, c.distanceByEpoch(10000));
    assertEquals(10, c.limit(0));
  }

  @Test
  void contestedWestCannotHeadOfLineBlockUnrelatedEastAndSurvivesStorage() throws Exception {
    long origin = p(-16, 81, -16), lock = Wave.offset(origin, -1, 0, 0);
    Wave.Space line =
        q ->
            BlockPos.getY(q) == 81
                    && BlockPos.getZ(q) == -16
                    && Math.abs(BlockPos.getX(q) + 16) <= 26
                ? Wave.Cell.PASS
                : Wave.Cell.WALL;
    var w = new Wave(origin);
    for (int n = 0; n < 380; n++) w.step(240, line, (q, d) -> q != lock);
    assertTrue(
        w.reached(Wave.offset(origin, 24, 0, 0)),
        "east must keep really committing with west unresolved");
    assertFalse(w.reached(Wave.offset(origin, -2, 0, 0)));
    assertTrue(w.deferredCount() > 0);
    var saved = Wave.read(new DataInputStream(new ByteArrayInputStream(snapshot(w))));
    assertEquals(w.deferredCount(), saved.deferredCount());
    run(saved, 260, line);
    for (int x = -26; x <= 26; x++) {
      long q = Wave.offset(origin, x, 0, 0);
      assertTrue(saved.reached(q));
      assertEquals(Math.abs(x) * 10, saved.distance(q));
    }
  }

  @Test
  void reopeningAnUnresolvedShortcutNeverLeavesASettledLongDetour() throws Exception {
    long origin = p(-16, 13, -32),
        lock = Wave.offset(origin, 1, 0, 0),
        target = Wave.offset(origin, 9, 0, 0);
    Wave.Space graph =
        q -> {
          int x = BlockPos.getX(q) + 16, z = BlockPos.getZ(q) + 32;
          boolean floor =
              z == 0 && x >= -10 && x <= 10
                  || z == 3 && x >= 0 && x <= 10
                  || (x == 0 || x == 10) && z >= 0 && z <= 3;
          return BlockPos.getY(q) == 13 && floor ? Wave.Cell.PASS : Wave.Cell.WALL;
        };
    var w = new Wave(origin);
    for (int n = 0; n < 850; n++) w.step(210, graph, (q, d) -> q != lock);
    assertTrue(w.reached(Wave.offset(origin, -10, 0, 0)));
    assertFalse(
        w.reached(target), "a proposed detour must wait if the postponed shortcut could beat it");
    var restored = Wave.read(new DataInputStream(new ByteArrayInputStream(snapshot(w))));
    var gold = new Wave(origin);
    run(gold, 210, graph);
    run(restored, 210, graph);
    for (int x = -10; x <= 10; x++)
      for (int z = 0; z <= 3; z++) {
        long q = Wave.offset(origin, x, 0, z);
        assertEquals(gold.reached(q), restored.reached(q));
        assertEquals(gold.distance(q), restored.distance(q));
      }
    assertEquals(90, restored.distance(target));
  }
}
