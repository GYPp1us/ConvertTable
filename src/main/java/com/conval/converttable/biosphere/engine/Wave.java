package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.shorts.Short2IntOpenHashMap;
import java.io.*;
import java.util.*;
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
  }

  interface Visit {
    boolean commit(long pos, int distance);
  }

  record Direction(int x, int y, int z, int cost, int[][] intermediates) {}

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
                  sub.toArray(int[][]::new)));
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
      int n = 0;
      for (long word : reached) n += Long.bitCount(word);
      var raw = new ByteArrayOutputStream();
      var out = new DataOutputStream(raw);
      if (n == 4096) out.writeByte(0);
      else if (n * 2 < 512) {
        out.writeByte(1);
        for (int i = 0; i < 4096; i++) if (reached(i)) out.writeShort(i);
      } else {
        out.writeByte(2);
        for (long word : reached) out.writeLong(Long.reverseBytes(word));
      }
      return raw.toByteArray();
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
    var bytes = new ByteArrayOutputStream();
    try (var out = new DataOutputStream(bytes)) {
      var bits = page.bits();
      out.writeShort(bits.length);
      out.write(bits);
      page.writeDistances(out);
    }
    return bytes.toByteArray();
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

  private static final class HoldPage {
    final Short2IntOpenHashMap points = new Short2IntOpenHashMap();
    int low = Integer.MAX_VALUE;
  }

  private final Long2ObjectOpenHashMap<HoldPage> heldPages = new Long2ObjectOpenHashMap<>();
  int serviceCycle;
  // An unresolved transition is anchored at its REAL source; the target and all guarded substeps
  // are rechecked.
  private final Long2ObjectOpenHashMap<LongOpenHashSet> parked = new Long2ObjectOpenHashMap<>();
  int depth, settled, queued, min, entries;

  // Counts actual pending records (including harmless stale duplicates), rebuildable from the FIFO.
  private static final class FrontPage {
    final long[] pending = new long[64];
    int records;

    boolean has(int loc) {
      return (pending[loc >>> 6] & (1L << (loc & 63))) != 0;
    }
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

  private void track(long pos) {
    var f = frontierSections.computeIfAbsent(section(pos), k -> new FrontPage());
    int i = local(pos);
    f.pending[i >>> 6] |= 1L << (i & 63);
    f.records++;
  }

  private void enqueue(long pos, int d) {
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
    track(pos);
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
    var hp = heldPages.computeIfAbsent(section(pos), k -> new HoldPage());
    hp.points.put(local(pos), d);
    hp.low = Math.min(hp.low, d);
    track(pos);
  }

  private void removeHeld(long pos, int d) {
    holds.remove(pos);
    if (holdCosts.addTo(d, -1) == 1) holdCosts.remove(d);
    long sec = section(pos);
    var hp = heldPages.get(sec);
    hp.points.remove(local(pos));
    if (hp.points.isEmpty()) heldPages.remove(sec);
  }

  int ordinaryHead() {
    return min;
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

  private static int boxDistance(long section, long p) {
    int x = SectionPos.x(section) << 4,
        y = SectionPos.y(section) << 4,
        z = SectionPos.z(section) << 4;
    return Ecosystem.lowerBound(
        p,
        BlockPos.asLong(
            Math.clamp(BlockPos.getX(p), x, x + 15),
            Math.clamp(BlockPos.getY(p), y, y + 15),
            Math.clamp(BlockPos.getZ(p), z, z + 15)));
  }

  // If any unresolved path could strictly shorten the proposed cost, wait. Tests
  // compare every final cell with a settled-from-scratch oracle after the gate opens.
  private boolean heldCanShorten(long pos, int d) {
    if (holds.isEmpty() || holdCosts.firstIntKey() >= d) return false;
    int fuel = 160;
    for (var it = heldPages.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
      var e = it.next();
      long sec = e.getLongKey();
      var hp = e.getValue();
      if ((long) hp.low + boxDistance(sec, pos) >= d) continue;
      for (var it2 = hp.points.short2IntEntrySet().fastIterator(); it2.hasNext(); ) {
        if (--fuel < 0) return true;
        var f = it2.next();
        int cost = f.getIntValue();
        if (cost < d && (long) cost + Ecosystem.lowerBound(position(sec, f.getShortKey()), pos) < d)
          return true;
      }
    }
    return false;
  }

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
          for (int x = Math.max(px - radius, sx << 4);
              x <= Math.min(px + radius, (sx << 4) + 15);
              x++)
            for (int y = Math.max(py - radius, sy << 4);
                y <= Math.min(py + radius, (sy << 4) + 15);
                y++)
              for (int z = Math.max(pz - radius, sz << 4);
                  z <= Math.min(pz + radius, (sz << 4) + 15);
                  z++) {
                int local = (x & 15) | ((z & 15) << 4) | ((y & 15) << 8);
                if (!front.has(local) || pg.reached(local)) continue;
                int d = pg.best((short) local);
                if (d == Integer.MAX_VALUE) continue;
                long q = BlockPos.asLong(x, y, z);
                long dist = (long) Math.max(floor, d) + Ecosystem.lowerBound(q, target);
                if (dist < result) {
                  result = (int) dist;
                  if (result == floor) return result;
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
        long near =
            BlockPos.asLong(
                Math.max(x0, Math.min(x0 + 15, px)),
                Math.max(y0, Math.min(y0 + 15, py)),
                Math.max(z0, Math.min(z0 + 15, pz)));
        int base =
            (int) Math.min(Integer.MAX_VALUE, (long) floor + Ecosystem.lowerBound(near, target));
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
                (long) Math.max(floor, at) + Ecosystem.lowerBound(position(section, index), target);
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
        + holds.size() * 48L
        + heldPages.size() * 144L
        + bands.size() * 96L
        + parked.size() * 128L;
  }

  int parkedSections() {
    return parked.size();
  }

  int step(int maxDistance, Space world, Visit visit) {
    if (head() > maxDistance || head() == Integer.MAX_VALUE) return 0;
    long pos = nextPosition(maxDistance);
    boolean delayed = preferHeld(maxDistance) || min > maxDistance;
    int d = delayed ? holds.get(pos) : min;
    if (!cold.isEmpty())
      for (int x : new int[] {-1, 1})
        for (int y : new int[] {-1, 1})
          for (int z : new int[] {-1, 1}) if (!resident(section(offset(pos, x, y, z)))) return -2;
    serviceCycle++;
    if (delayed) removeHeld(pos, d);
    else {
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
    var section = section(pos);
    var front = frontierSections.get(section);
    if (--front.records == 0) frontierSections.remove(section);
    var pg = pages.get(section(pos));
    short i = local(pos);
    if (pg.reached(i) || pg.best(i) != d) return 1;
    front.pending[i >>> 6] &=
        ~(1L << (i & 63)); // stale entries for other costs cannot resurrect an old candidate
    // Resumed expensive candidates re-enter their exact ordinary band behind any
    // cheaper runnable records; an under-explored ordinary lane cannot be bypassed.
    if (delayed && min < d) {
      enqueue(pos, d);
      return -1;
    }
    Cell here = world.at(pos);
    if (here == Cell.UNKNOWN) {
      park(pos, pos);
      return 1;
    }
    if (here != Cell.PASS) return 1;
    if (heldCanShorten(pos, d) || !visit.commit(pos, d)) {
      hold(pos, d);
      return -1;
    }
    pg.stamp = 0;
    pg.mark(i);
    depth = Math.max(depth, d);
    settled++;
    for (Direction dir : DIRECTIONS) {
      long to = offset(pos, dir.x, dir.y, dir.z);
      int nd = d + dir.cost;
      if (!needs(to, nd)) continue;
      Cell target = world.at(to);
      if (target == Cell.UNKNOWN) {
        park(pos, to);
        continue;
      }
      if (target != Cell.PASS) continue;
      boolean valid = true;
      for (int[] middle : dir.intermediates) {
        long mp = offset(pos, middle[0], middle[1], middle[2]);
        Cell c = world.at(mp);
        if (c != Cell.PASS) {
          if (c == Cell.UNKNOWN) park(pos, mp);
          valid = false;
          break;
        }
      }
      if (valid) offer(to, nd);
    }
    return 1;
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
