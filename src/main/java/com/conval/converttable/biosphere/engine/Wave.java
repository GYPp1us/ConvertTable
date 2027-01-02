package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.shorts.Short2IntOpenHashMap;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/** A resumable Dial wave. A step commits ONE pop; no boxed per-voxel frontier or forced loads. */
final class Wave {
  enum Cell {
    PASS,
    WALL,
    UNKNOWN,
    FOREIGN
  }

  interface Space {
    Cell at(long pos);

    // Only the synchronous real server read path opts in. Generic callers may have
    // interleaved mutations, so their observations are never memoized implicitly.
    default boolean stableDuringExpansion() { return false; }

    default void beginExpansion(long center) {}

    default Cell atNeighbor(long pos) { return at(pos); }
  }

  interface Visit {
    boolean commit(long pos, int distance);
  }

  record Direction(int x, int y, int z, int cost, int index, int[][] intermediates,
      int[] intermediateIndices) {}

  private static int neighborIndex(int x, int y, int z) {
    return (x + 1) * 9 + (y + 1) * 3 + z + 1;
  }

  private static final Cell[] CELLS = Cell.values();

  static final Direction[] DIRECTIONS;

  static {
    var dirs = new ArrayList<Direction>();
    for (int x = -1; x <= 1; x++)
      for (int y = -1; y <= 1; y++)
        for (int z = -1; z <= 1; z++) {
          int mask = (x != 0 ? 1 : 0) | (y != 0 ? 2 : 0) | (z != 0 ? 4 : 0);
          if (mask == 0) continue;
          var sub = new ArrayList<int[]>();
          for (int m = 1; m < mask; m++)
            if ((m & mask) == m)
              sub.add(new int[] {(m & 1) != 0 ? x : 0, (m & 2) != 0 ? y : 0, (m & 4) != 0 ? z : 0});
          dirs.add(
              new Direction(
                  x,
                  y,
                  z,
                  new int[] {0, 10, 14, 17}[Integer.bitCount(mask)],
                  neighborIndex(x, y, z),
                  sub.toArray(int[][]::new),
                  sub.stream().mapToInt(a -> neighborIndex(a[0], a[1], a[2])).toArray()));
        }
    DIRECTIONS = dirs.toArray(Direction[]::new);
  }

  static long offset(long p, int x, int y, int z) {
    return BlockPos.asLong(BlockPos.getX(p) + x, BlockPos.getY(p) + y, BlockPos.getZ(p) + z);
  }

  static long section(long p) {
    return SectionPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getY(p) >> 4, BlockPos.getZ(p) >> 4);
  }

  static short local(long p) {
    return (short)
        ((BlockPos.getX(p) & 15) | ((BlockPos.getZ(p) & 15) << 4) | ((BlockPos.getY(p) & 15) << 8));
  }

  static long position(long sec, int loc) {
    return BlockPos.asLong(
        (SectionPos.x(sec) << 4) + (loc & 15),
        (SectionPos.y(sec) << 4) + (loc >> 8),
        (SectionPos.z(sec) << 4) + ((loc >> 4) & 15));
  }

  static final class Page {
    long stamp;
    private Short2IntOpenHashMap sparse = new Short2IntOpenHashMap();
    private int[] dense; // 0 = absent; live path cost is always < INT_MAX-17
    private int count;
    final long[] reached = new long[64];

    Page() {
      sparse.defaultReturnValue(Integer.MAX_VALUE);
    }

    int best(short ix) {
      if (dense == null) return sparse.get(ix);
      int v = dense[ix];
      return v == 0 ? Integer.MAX_VALUE : v - 1;
    }

    void put(short ix, int value) {
      if (value == Integer.MAX_VALUE)
        throw new IllegalArgumentException("unfinished path cannot be offered");
      if (dense != null) {
        if (dense[ix] == 0) count++;
        dense[ix] = value + 1;
      } else {
        if (sparse.put(ix, value) == Integer.MAX_VALUE) count++;
        if (count == 1024) {
          dense = new int[4096];
          for (var it = sparse.short2IntEntrySet().fastIterator(); it.hasNext(); ) {
            var e = it.next();
            dense[e.getShortKey()] = e.getIntValue() + 1;
          }
          sparse = null;
        }
      }
    }

    private int distanceBytes() {
      return 2 + count * 6;
    }

    private void encodeDistances(ByteBuffer out) {
      out.putShort((short) count);
      if (dense != null) {
        for (short i = 0; i < 4096; i++)
          if (dense[i] != 0) out.putShort(i).putInt(dense[i] - 1);
      } else
        for (var it = sparse.short2IntEntrySet().fastIterator(); it.hasNext(); ) {
          var e = it.next();
          out.putShort(e.getShortKey()).putInt(e.getIntValue());
        }
    }

    void writeDistances(DataOutput out) throws IOException {
      out.writeShort(count);
      if (dense != null) {
        for (short i = 0; i < 4096; i++)
          if (dense[i] != 0) {
            out.writeShort(i);
            out.writeInt(dense[i] - 1);
          }
      } else
        for (var it = sparse.short2IntEntrySet().fastIterator(); it.hasNext(); ) {
          var e = it.next();
          out.writeShort(e.getShortKey());
          out.writeInt(e.getIntValue());
        }
    }

    boolean reached(int i) {
      return (reached[i >>> 6] & (1L << (i & 63))) != 0;
    }

    void mark(int i) {
      reached[i >>> 6] |= 1L << (i & 63);
    }

    byte[] bits() throws IOException {
      return encodeBits(reached);
    }

    static byte[] encodeBits(long[] reached) throws IOException {
      int n = 0;
      for (long word : reached) n += Long.bitCount(word);
      if (n == 4096) return new byte[] {0};
      if (n * 2 < 512) {
        // Exact old sparse layout: ascending occupied indices, big-endian 16-bit values.
        var raw = ByteBuffer.allocate(1 + n * 2);
        raw.put((byte) 1);
        for (int w = 0; w < reached.length; w++)
          for (long bits = reached[w]; bits != 0; bits &= bits - 1)
            raw.putShort((short) (w * 64 + Long.numberOfTrailingZeros(bits)));
        return raw.array();
      }
      var raw = ByteBuffer.allocate(513);
      raw.put((byte) 2);
      for (long word : reached) raw.putLong(Long.reverseBytes(word));
      return raw.array();
    }

    void decode(byte[] b) throws IOException {
      if (b.length == 0) throw new IOException("empty page payload");
      Arrays.fill(reached, 0);
      try (var in = new DataInputStream(new ByteArrayInputStream(b))) {
        switch (in.readUnsignedByte()) {
          case 0 -> {
            if (b.length != 1) throw new IOException("full page length");
            Arrays.fill(reached, -1L);
          }
          case 1 -> {
            if ((b.length & 1) != 1 || b.length > 513) throw new IOException("sparse page length");
            int last = -1;
            while (in.available() > 0) {
              int next = in.readUnsignedShort();
              if (next <= last || next >= 4096) throw new IOException("sparse index");
              mark(next);
              last = next;
            }
          }
          case 2 -> {
            if (b.length != 513) throw new IOException("raw page length");
            for (int i = 0; i < 64; i++) reached[i] = Long.reverseBytes(in.readLong());
          }
          default -> throw new IOException("unknown page codec");
        }
      }
    }
  }

  private static final int N = 18;

  interface Pager {
    java.util.concurrent.CompletableFuture<Void> put(long section, long stamp, byte[] bytes);

    java.util.concurrent.CompletableFuture<byte[]> get(long section, long stamp);
  }

  private final Long2ObjectLinkedOpenHashMap<Page> pages = new Long2ObjectLinkedOpenHashMap<>();
  private final LongOpenHashSet cold = new LongOpenHashSet();
  private final Long2ObjectOpenHashMap<java.util.concurrent.CompletableFuture<byte[]>> fetching =
      new Long2ObjectOpenHashMap<>();
  Pager pager;
  private long serial;
  private final Long2LongOpenHashMap versions = new Long2LongOpenHashMap();

  interface SavePage {
    void stage(long section, long stamp, byte[] contents);
  }

  private static byte[] packed(Page page) throws IOException {
    // Cold-page storage is still exactly: bit-payload length, bit-payload, distance count,
    // then the original sparse iteration (or dense ascending) cell/cost pairs. Allocate the
    // immutable final array once instead of growing and copying a stream on the server thread.
    var bits = page.bits();
    var bytes = ByteBuffer.allocate(2 + bits.length + page.distanceBytes());
    bytes.putShort((short) bits.length).put(bits);
    page.encodeDistances(bytes);
    return bytes.array();
  }

  private static Page unpack(byte[] raw) throws IOException {
    var in = new DataInputStream(new ByteArrayInputStream(raw));
    var page = new Page();
    int length = bound(in.readUnsignedShort(), 513);
    page.decode(in.readNBytes(length));
    int entries = bound(in.readUnsignedShort(), 4096);
    for (int i = 0; i < entries; i++) {
      short cell = in.readShort();
      if (cell < 0 || cell >= 4096 || page.best(cell) != Integer.MAX_VALUE)
        throw new IOException("Invalid cold cell");
      page.put(cell, bound(in.readInt(), Integer.MAX_VALUE - 1));
    }
    if (in.available() != 0) throw new IOException("Trailing cold data");
    return page;
  }

  private boolean trackLru;
  private long recentSection = Long.MIN_VALUE;
  private Page recentPage;

  private Page working(long s) {
    if (trackLru) return pages.getAndMoveToLast(s);
    if (s == recentSection) return recentPage;
    recentSection = s;
    return recentPage = pages.get(s);
  }

  private boolean needs(long p, int distance) {
    long s = section(p);
    if (!cold.isEmpty() && !resident(s)) return false;
    var page = working(s);
    short i = local(p);
    return page == null || !page.reached(i) && page.best(i) > distance;
  }

  private boolean resident(long sec) {
    if (!cold.contains(sec)) return true;
    if (pager == null) throw new IllegalStateException("Cold page has no journal");
    var f = fetching.computeIfAbsent(sec, k -> pager.get(k, versions.get(k)));
    if (!f.isDone()) return false;
    try {
      var page = unpack(f.join());
      page.stamp = versions.remove(sec);
      cold.remove(sec);
      fetching.remove(sec);
      pages.putAndMoveToLast(sec, page);
      if (recentSection == sec) recentPage = page;
      entries += page.count;
      return true;
    } catch (IOException err) {
      throw new UncheckedIOException(err);
    }
  }

  private static final long[] EMPTY_OBSERVATION_PAGE = new long[64];

  /** One already committed page. Null means cold; zero means known not committed at this sample.
   * This path deliberately never calls resident(), pending(), working() or the page journal. */
  long[] observationPage(long section) {
    if (cold.contains(section)) return null;
    var page = pages.get(section);
    return page == null ? EMPTY_OBSERVATION_PAGE : page.reached.clone();
  }

  static boolean neverAllocated(long[] observed) { return observed == EMPTY_OBSERVATION_PAGE; }

  int coldCount() {
    return cold.size();
  }

  boolean spill() {
    if (pager == null || pages.size() < 2) return false;
    trackLru = true;
    long s = pages.firstLongKey();
    var page = pages.removeFirst();
    try {
      if (page.stamp == 0) {
        page.stamp = ++serial;
        pager.put(s, page.stamp, packed(page));
      }
      versions.put(s, page.stamp);
      cold.add(s);
      entries -= page.count;
      return true;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  // Normal Dial ring is 18 slots. Distinct absolute-cost overflow lanes let an old
  // externally blocked band return after a distant independent branch advanced.
  private final LongArrayFIFOQueue[] lanes = new LongArrayFIFOQueue[N];
  private final int[] laneCost = new int[N];
  private final Int2ObjectAVLTreeMap<LongArrayFIFOQueue> bands = new Int2ObjectAVLTreeMap<>();
  private final Long2IntLinkedOpenHashMap holds = new Long2IntLinkedOpenHashMap();
  private final Int2IntAVLTreeMap holdCosts = new Int2IntAVLTreeMap();

  private final HeldDistances heldIndex = new HeldDistances();
  int serviceCycle;
  // An unresolved transition is anchored at its REAL source; the target and all guarded substeps
  // are rechecked.
  private final Long2ObjectOpenHashMap<LongOpenHashSet> parked = new Long2ObjectOpenHashMap<>();
  int depth, settled, queued, min, entries;

  // Counts actual pending records (including harmless stale duplicates), rebuildable from the FIFO.
  private static final class FrontPage {
    final long[] pending = new long[64];
    int records;

  }

  private final Long2ObjectOpenHashMap<FrontPage> frontierSections = new Long2ObjectOpenHashMap<>();

  Wave(long root) {
    this();
    offer(root, 0);
  }

  private Wave() {
    Arrays.fill(laneCost, -1);
    holds.defaultReturnValue(Integer.MAX_VALUE);
    min = Integer.MAX_VALUE;
  }

  private void offer(long pos, int d) {
    long sec = section(pos);
    if (!resident(sec)) throw new IllegalStateException("Page not prefetched");
    var pg = working(sec);
    if (pg == null) {
      pg = new Page();
      pages.put(sec, pg);
      if (recentSection == sec) recentPage = pg;
    }
    short i = local(pos);
    int old = pg.best(i);
    if (d >= old || pg.reached(i)) return;
    if (old == Integer.MAX_VALUE) entries++;
    pg.stamp = 0;
    pg.put(i, d);
    enqueue(pos, d);
  }

  /**
   * Only called after the stable neighbor read contract: needs and all intervening physical
   * checks refer to the same, unmodified Wave. There is exactly one Direction for this target.
   * Preserve the same first-page allocation, dirty stamp, distance, FIFO and pending-bit order.
   */
  private void offerPrepared(long pos, int d, long sec, short i, Page page, int previous) {
    if (page == null) {
      page = new Page();
      pages.put(sec, page);
      if (recentSection == sec) recentPage = page;
    }
    if (previous == Integer.MAX_VALUE) entries++;
    page.stamp = 0;
    page.put(i, d);
    enqueue(pos, d, sec, i);
  }

  private void track(long pos) {
    track(section(pos), local(pos));
  }

  private void track(long section, int index) {
    var f = frontierSections.computeIfAbsent(section, k -> new FrontPage());
    f.pending[index >>> 6] |= 1L << (index & 63);
    f.records++;
  }

  private void enqueue(long pos, int d) {
    enqueue(pos, d, section(pos), local(pos));
  }

  private void enqueue(long pos, int d, long section, short index) {
    int slot = d % N;
    LongArrayFIFOQueue bucket = lanes[slot];
    if (bucket == null || laneCost[slot] != d) {
      bucket = bands.get(d);
      if (bucket == null) {
        bucket = new LongArrayFIFOQueue();
        bands.put(d, bucket);
      }
      lanes[slot] = bucket;
      laneCost[slot] = d;
    }
    track(section, index);
    bucket.enqueue(pos);
    queued++;
    if (d < min) min = d;
  }

  private void hold(long pos, int d) {
    int old = holds.get(pos);
    if (old != Integer.MAX_VALUE) {
      if (old <= d) return;
      removeHeld(pos, old);
      var fr = frontierSections.get(section(pos));
      if (--fr.records == 0) frontierSections.remove(section(pos));
    }
    holds.put(pos, d);
    holdCosts.addTo(d, 1);
    heldIndex.put(pos, d);
    track(pos);
  }

  private void removeHeld(long pos, int d) {
    holds.remove(pos);
    if (holdCosts.addTo(d, -1) == 1) holdCosts.remove(d);
    heldIndex.remove(pos, d);
  }

  int ordinaryHead() {
    return min;
  }

  int witnessedGrantHorizon() {
    return min == Integer.MAX_VALUE && !holdCosts.isEmpty() ? holdCosts.lastIntKey() : min;
  }

  int deferredCount() {
    return holds.size();
  }

  int head() {
    return holdCosts.isEmpty() ? min : Math.min(min, holdCosts.firstIntKey());
  }

  private boolean preferHeld(int limit) {
    return !holds.isEmpty()
        && (min > limit || ((serviceCycle & 7) == 0))
        && holds.get(holds.firstLongKey()) <= limit;
  }

  long nextPosition(int limit) {
    if (preferHeld(limit)) return holds.firstLongKey();
    if (min <= limit) return bands.get(min).firstLong();
    // Only relevant to a caller lowering a limit without issuing a new generation.
    for (var it = holds.long2IntEntrySet().fastIterator(); it.hasNext(); ) {
      var e = it.next();
      if (e.getIntValue() <= limit) return e.getLongKey();
    }
    throw new NoSuchElementException("no eligible position");
  }

  private static final BooleanSupplier UNLIMITED = () -> true;

  /**
   * Every still admissible path has a first not-yet-settled site on the current Dial frontier. The
   * route still needs at least the 10/14/17 metric from there to the contested target. Search only
   * the small authorized band; cold pages or an unusually large band stay conservative. No
   * synchronous reads or world scans.
   */
  int contenderBound(long target, int floor, int cap) {
    if (floor > cap) return Integer.MAX_VALUE;
    int radius = Math.min(2, (cap - floor) / 10);
    int cutoff = (int) Math.min(cap, (long) floor + radius * 10 + 9);
    int px = BlockPos.getX(target), py = BlockPos.getY(target), pz = BlockPos.getZ(target);
    int result = cutoff == Integer.MAX_VALUE ? Integer.MAX_VALUE : cutoff + 1;
    for (int sx = (px - radius) >> 4; sx <= (px + radius) >> 4; sx++)
      for (int sy = (py - radius) >> 4; sy <= (py + radius) >> 4; sy++)
        for (int sz = (pz - radius) >> 4; sz <= (pz + radius) >> 4; sz++) {
          long key = SectionPos.asLong(sx, sy, sz);
          FrontPage front = frontierSections.get(key);
          if (front == null) continue;
          if (cold.contains(key)) return floor;
          Page pg = pages.get(key);
          if (pg == null) return floor;
          // Each local x row is a contiguous 16-bit slice of the page's actual
          // frontier/reached words. Scan only eligible points inside the same near box.
          int x0 = sx << 4;
          int lx = Math.max(px - radius, x0) - x0;
          int hx = Math.min(px + radius, x0 + 15) - x0;
          int clip = ((1 << (hx - lx + 1)) - 1) << lx;
          for (int y = Math.max(py - radius, sy << 4);
              y <= Math.min(py + radius, (sy << 4) + 15);
              y++)
            for (int z = Math.max(pz - radius, sz << 4);
                z <= Math.min(pz + radius, (sz << 4) + 15);
                z++) {
              int row = ((z & 15) << 4) | ((y & 15) << 8);
              int word = row >>> 6, shift = row & 63;
              int bits =
                  clip
                      & (int) (front.pending[word] >>> shift)
                      & ~(int) (pg.reached[word] >>> shift);
              while (bits != 0) {
                int localX = Integer.numberOfTrailingZeros(bits);
                bits &= bits - 1;
                int d = pg.best((short) (row | localX));
                if (d == Integer.MAX_VALUE) continue;
                long dist = (long) Math.max(floor, d)
                    + Ecosystem.lowerBoundDelta(Math.abs(x0 + localX - px), Math.abs(y - py), Math.abs(z - pz));
                if (dist < result) {
                  result = (int) dist;
                  if (result == floor) return result;
                }
              }
            }
        }
    // Unexamined sites lie at Chebyshev radius+1 or farther, costing >= 10*(radius+1).
    if (cap - floor > 29) {
      // Slower rival, wider virtual horizon: bound the unfinished path by sections on its
      // ACTUAL frontier. A small allocation-free bit scan tightens close boxes. On cold or
      // crowded pages the whole box remains a conservative witness, not an invented claim.
      int broad = cap == Integer.MAX_VALUE ? Integer.MAX_VALUE : cap + 1, inspect = 80;
      for (var iterator = frontierSections.long2ObjectEntrySet().fastIterator();
          iterator.hasNext(); ) {
        var e = iterator.next();
        long section = e.getLongKey();
        var f = e.getValue();
        int x0 = SectionPos.x(section) << 4,
            y0 = SectionPos.y(section) << 4,
            z0 = SectionPos.z(section) << 4;
        int ax = Math.max(x0, Math.min(x0 + 15, px)),
            ay = Math.max(y0, Math.min(y0 + 15, py)),
            az = Math.max(z0, Math.min(z0 + 15, pz));
        int base =
            (int) Math.min(Integer.MAX_VALUE, (long) floor
                + Ecosystem.lowerBoundDelta(Math.abs(ax - px), Math.abs(ay - py), Math.abs(az - pz)));
        if (base >= broad) continue;
        var pg = pages.get(section);
        if (inspect <= 0 || cold.contains(section) || pg == null) {
          broad = base;
          continue;
        }
        int localBest = broad;
        for (int word = 0; word < 64; word++) {
          long bits = f.pending[word];
          while (bits != 0) {
            if (--inspect < 0) {
              localBest = base;
              break;
            }
            int index = word * 64 + Long.numberOfTrailingZeros(bits);
            bits &= bits - 1;
            if (pg.reached(index)) continue;
            int at = pg.best((short) index);
            if (at == Integer.MAX_VALUE) continue;
            long v =
                (long) Math.max(floor, at) + Ecosystem.lowerBoundDelta(
                    Math.abs(x0 + (index & 15) - px),
                    Math.abs(y0 + (index >> 8) - py),
                    Math.abs(z0 + ((index >> 4) & 15) - pz));
            if (v < localBest) localBest = (int) v;
          }
          if (inspect < 0 || localBest == base) break;
        }
        broad = Math.min(broad, localBest);
        if (broad == floor) break;
      }
      result = Math.max(result, broad);
    }
    return result;
  }

  boolean reached(long p) {
    long s = section(p);
    if (!resident(s)) return false;
    var pg = working(s);
    return pg != null && pg.reached(local(p));
  }

  int distance(long p) {
    long s = section(p);
    if (!resident(s)) return Integer.MAX_VALUE;
    var pg = working(s);
    return pg == null ? Integer.MAX_VALUE : pg.best(local(p));
  }

  long bytes() {
    return pages.size() * 720L
        + entries * 16L
        + queued * 16L
        + frontierSections.size() * 600L
        + holds.size() * 64L
        + heldIndex.bytes()
        + bands.size() * 96L
        + parked.size() * 128L;
  }

  int parkedSections() {
    return parked.size();
  }

  int step(int maxDistance, Space world, Visit visit) {
    // The synchronous test/standalone path finishes the exact proof within this call.
    int r;
    do r = stepBudgeted(maxDistance, world, visit, UNLIMITED); while (r == -3);
    return r;
  }

  int stepBudgeted(int maxDistance, Space world, Visit visit, BooleanSupplier time) {
    if (head() > maxDistance || head() == Integer.MAX_VALUE) return 0;
    long pos = nextPosition(maxDistance);
    boolean delayed = preferHeld(maxDistance) || min > maxDistance;
    int d = delayed ? holds.get(pos) : min;
    if (!cold.isEmpty())
      for (int x = -1; x <= 1; x += 2)
        for (int y = -1; y <= 1; y += 2)
          for (int z = -1; z <= 1; z += 2) if (!resident(section(offset(pos, x, y, z)))) return -2;
    var section = section(pos);
    var pg = pages.get(section);
    short i = local(pos);
    boolean stale = pg.reached(i) || pg.best(i) != d;
    boolean requeue = delayed && min < d;
    Cell here = null;
    boolean heldEarlier = false;
    // Stage the exact held proof BEFORE taking the queue record, changing serviceCycle,
    // marking a claim or mutating world state. Other cores may advance between slices;
    // on resume this physical/ownership read is fresh. This wave has not changed at all.
    if (!stale && !requeue) {
      here = world.at(pos);
      if (here == Cell.PASS && !holdCosts.isEmpty()) {
        int minimum = holdCosts.firstIntKey();
        int proof = time == UNLIMITED
            ? (heldIndex.earlier(pos, d, minimum) ? HeldDistances.YES : HeldDistances.NO)
            : heldIndex.earlierBounded(pos, d, minimum, time);
        if (proof == HeldDistances.PENDING) return -3; // a charged real proof slice, not a frontier commit
        heldEarlier = proof == HeldDistances.YES;
      }
    }
    // A completed immutable negative proof survives this admission pause; it will be
    // re-used only for the same query on the same unmodified held index, after a fresh
    // world/ownership read. Do not start the indivisible dispatch after its deadline.
    if (!time.getAsBoolean()) return -3;
    serviceCycle++;
    if (!delayed) {
      var queue = bands.get(d);
      queue.dequeueLong();
      queued--;
      if (queue.isEmpty()) {
        bands.remove(d);
        if (laneCost[d % N] == d) {
          laneCost[d % N] = -1;
          lanes[d % N] = null;
        }
        min = bands.isEmpty() ? Integer.MAX_VALUE : bands.firstIntKey();
      }
    }
    var front = frontierSections.get(section);
    // A held retry is only removed after its result is known. The point's exact cost plus
    // distance to itself equals d, never strictly less than d, so leaving it temporarily in
    // the held search cannot turn a denial into a positive proof. During the one synchronous
    // visit, the scheduler inspects other waves, not this wave's transient record.
    if (!delayed && --front.records == 0) frontierSections.remove(section);
    if (stale) {
      if (delayed) finishHeld(pos, d, section, front);
      return 1;
    }
    if (!delayed) front.pending[i >>> 6] &= ~(1L << (i & 63));
    // Resumed expensive candidates re-enter their exact ordinary band behind any
    // cheaper runnable records; an under-explored ordinary lane cannot be bypassed.
    if (requeue) {
      finishHeld(pos, d, section, front);
      front.pending[i >>> 6] &= ~(1L << (i & 63));
      enqueue(pos, d);
      return -1;
    }
    if (here != Cell.PASS) {
      if (delayed) {
        finishHeld(pos, d, section, front);
        front.pending[i >>> 6] &= ~(1L << (i & 63));
      }
      if (here == Cell.UNKNOWN) park(pos, pos);
      return 1;
    }
    if (heldEarlier || !visit.commit(pos, d)) {
      if (!delayed) hold(pos, d);
      else {
        holds.getAndMoveToLast(pos);
        // A former last record would have removed this FrontierPage in the original
        // dequeue/requeue, dropping all stale pending bits. Keep that exact behavior.
        if (front.records == 1) {
          frontierSections.remove(section);
          track(pos);
        } else front.pending[i >>> 6] |= 1L << (i & 63);
      }
      return -1;
    }
    if (delayed) {
      finishHeld(pos, d, section, front);
      front.pending[i >>> 6] &= ~(1L << (i & 63));
    }
    pg.stamp = 0;
    pg.mark(i);
    depth = Math.max(depth, d);
    settled++;
    // The real server thread has completed visit.commit, and the expansion below only
    // changes this Wave's own frontier/parks. Reuse a real neighbor observation within this
    // single pop; never between pops, across world/claim mutations, or for generic callers.
    boolean stable = world.stableDuringExpansion();
    world.beginExpansion(pos);
    long known = 0, values = 0;
    int px = BlockPos.getX(pos), py = BlockPos.getY(pos), pz = BlockPos.getZ(pos);
    for (Direction dir : DIRECTIONS) {
      long to = BlockPos.asLong(px + dir.x, py + dir.y, pz + dir.z);
      int nd = d + dir.cost;
      long targetSection = 0;
      short targetIndex = 0;
      Page targetPage = null;
      int previous = Integer.MAX_VALUE;
      if (stable) {
        targetSection = section(to);
        if (!cold.isEmpty() && !resident(targetSection)) continue;
        targetPage = working(targetSection);
        targetIndex = local(to);
        if (targetPage != null) {
          if (targetPage.reached(targetIndex)) continue;
          previous = targetPage.best(targetIndex);
          if (previous <= nd) continue;
        }
      } else if (!needs(to, nd)) continue;
      long bit = 1L << dir.index;
      Cell target;
      if (stable && (known & bit) != 0) target = CELLS[(int) (values >>> (2 * dir.index)) & 3];
      else {
        target = world.atNeighbor(to);
        if (stable) {
          known |= bit;
          values |= (long) target.ordinal() << (2 * dir.index);
        }
      }
      if (target == Cell.UNKNOWN) {
        park(pos, to);
        continue;
      }
      if (target != Cell.PASS) continue;
      boolean valid = true;
      for (int mi = 0; mi < dir.intermediates.length; mi++) {
        int[] middle = dir.intermediates[mi];
        long mp = BlockPos.asLong(px + middle[0], py + middle[1], pz + middle[2]);
        int index = dir.intermediateIndices[mi];
        bit = 1L << index;
        Cell c;
        if (stable && (known & bit) != 0) c = CELLS[(int) (values >>> (2 * index)) & 3];
        else {
          c = world.atNeighbor(mp);
          if (stable) {
            known |= bit;
            values |= (long) c.ordinal() << (2 * index);
          }
        }
        if (c != Cell.PASS) {
          if (c == Cell.UNKNOWN) park(pos, mp);
          valid = false;
          break;
        }
      }
      if (valid) {
        if (stable) offerPrepared(to, nd, targetSection, targetIndex, targetPage, previous);
        else offer(to, nd);
      }
    }
    return 1;
  }

  private void finishHeld(long pos, int distance, long section, FrontPage front) {
    removeHeld(pos, distance);
    if (--front.records == 0) frontierSections.remove(section);
  }

  private void park(long source, long target) {
    parked.computeIfAbsent(section(target), k -> new LongOpenHashSet()).add(source);
  }

  // Revisiting a loaded boundary starts a new generation from the root. It cannot revive a cut-off
  // island.
  boolean touchesChunk(int cx, int cz) {
    for (long s : pages.keySet()) if (SectionPos.x(s) == cx && SectionPos.z(s) == cz) return true;
    for (long s : cold) if (SectionPos.x(s) == cx && SectionPos.z(s) == cz) return true;
    for (long s : parked.keySet()) if (SectionPos.x(s) == cx && SectionPos.z(s) == cz) return true;
    return false;
  }

  void write(DataOutputStream out) throws IOException {
    write(out, null);
  }

  void write(DataOutputStream out, SavePage toDisk) throws IOException {
    write(out, toDisk, null, 0);
  }

  void write(DataOutputStream out, SavePage toDisk, StateParts parts, int slot) throws IOException {
    if (toDisk != null)
      for (var e : pages.long2ObjectEntrySet()) {
        var page = e.getValue();
        if (page.stamp == 0) {
          page.stamp = ++serial;
          toDisk.stage(e.getLongKey(), page.stamp, packed(page));
        }
      }

    out.writeInt(depth);
    out.writeInt(settled);
    out.writeInt(toDisk == null ? pages.size() : 0);
    if (toDisk == null)
      for (var e : pages.long2ObjectEntrySet()) {
        out.writeLong(e.getLongKey());
        var pg = e.getValue();
        byte[] bits = pg.bits();
        out.writeShort(bits.length);
        out.write(bits);
        pg.writeDistances(out);
      }
    out.writeLong(serial);
    out.writeInt(cold.size() + (toDisk != null ? pages.size() : 0));
    for (long s : cold) {
      out.writeLong(s);
      out.writeLong(versions.get(s));
    }
    if (toDisk != null)
      for (var e : pages.long2ObjectEntrySet()) {
        out.writeLong(e.getLongKey());
        out.writeLong(e.getValue().stamp);
      }
    StateParts.write(
        parts,
        "frontier",
        slot,
        out,
        section -> {
          section.writeInt(~queued);
          for (var e : bands.int2ObjectEntrySet()) {
            var bucket = e.getValue();
            int n = bucket.size();
            for (int k = 0; k < n; k++) {
              long p = bucket.dequeueLong();
              section.writeLong(p);
              section.writeInt(e.getIntKey());
              bucket.enqueue(p);
            }
          }
          section.writeInt(holds.size());
          for (var it = holds.long2IntEntrySet().fastIterator(); it.hasNext(); ) {
            var e = it.next();
            section.writeLong(e.getLongKey());
            section.writeInt(e.getIntValue());
          }
          section.writeInt(serviceCycle);
        });
    StateParts.write(
        parts,
        "parked",
        slot,
        out,
        section -> {
          section.writeInt(parked.size());
          for (var e : parked.long2ObjectEntrySet()) {
            section.writeLong(e.getLongKey());
            section.writeInt(e.getValue().size());
            for (long src : e.getValue()) section.writeLong(src);
          }
        });
  }

  static Wave read(DataInputStream in) throws IOException {
    return read(in, null, 0);
  }

  static Wave read(DataInputStream in, StateParts parts, int slot) throws IOException {
    var w = new Wave();
    w.depth = bound(in.readInt(), Integer.MAX_VALUE);
    w.settled = bound(in.readInt(), 8_000_000);
    int pages = bound(in.readInt(), 110000);
    for (int i = 0; i < pages; i++) {
      long s = in.readLong();
      var p = new Page();
      int len = bound(in.readUnsignedShort(), 513);
      p.decode(in.readNBytes(len));
      int n = bound(in.readUnsignedShort(), 4096);
      for (int j = 0; j < n; j++) {
        short loc = in.readShort();
        if (loc < 0 || loc >= 4096 || p.best(loc) != Integer.MAX_VALUE)
          throw new IOException("bad page distance");
        p.put(loc, bound(in.readInt(), Integer.MAX_VALUE - 1));
      }
      w.entries += n;
      w.pages.put(s, p);
    }
    w.serial = in.readLong();
    int cold = bound(in.readInt(), 8_000_000);
    for (int i = 0; i < cold; i++) {
      long s = in.readLong(), v = in.readLong();
      if (v <= 0 || v > w.serial || !w.cold.add(s))
        throw new IOException("invalid immutable page reference");
      w.versions.put(s, v);
    }
    var frontierIn = StateParts.read(parts, "frontier", slot, in);
    int token = frontierIn.readInt();
    boolean parkedContest = token < 0;
    int queued = bound(parkedContest ? ~token : token, 8_000_000);
    for (int j = 0; j < queued; j++)
      w.enqueue(frontierIn.readLong(), bound(frontierIn.readInt(), Integer.MAX_VALUE - 1));
    if (parkedContest) {
      int count = bound(frontierIn.readInt(), 8_000_000 - queued);
      for (int j = 0; j < count; j++) {
        long pos = frontierIn.readLong();
        int distance = bound(frontierIn.readInt(), Integer.MAX_VALUE - 1);
        if (w.holds.containsKey(pos)) throw new IOException("duplicate deferred cell");
        w.hold(pos, distance);
      }
      w.serviceCycle = frontierIn.readInt();
    }
    StateParts.consumed(parts, frontierIn);
    var parkedIn = StateParts.read(parts, "parked", slot, in);
    int parked = bound(parkedIn.readInt(), 110000);
    for (int j = 0; j < parked; j++) {
      long s = parkedIn.readLong();
      int n = bound(parkedIn.readInt(), 8_000_000);
      var set = new LongOpenHashSet();
      for (int k = 0; k < n; k++) set.add(parkedIn.readLong());
      w.parked.put(s, set);
    }
    StateParts.consumed(parts, parkedIn);
    return w;
  }

  static int bound(int n, int max) throws IOException {
    if (n < 0 || n > max) throw new IOException("invalid record length: " + n);
    return n;
  }

  static long crc(byte[] bytes) {
    var crc = new CRC32();
    crc.update(bytes);
    return crc.getValue();
  }
}
