package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.shorts.Short2IntOpenHashMap;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/**
 * Exact additively weighted clearance from unresolved routes. A section and its 64 four-block cubes
 * store actual minima and nonempty position masks. An inconclusive prefix of an arbitrary hash scan
 * is never a reason to keep an otherwise proved cell waiting forever.
 */
final class HeldDistances {
  private static final int INF = Integer.MAX_VALUE;

  private static final class Page {
    final Short2IntOpenHashMap cost = new Short2IntOpenHashMap();
    final long[] points = new long[64];
    final int[] floors = new int[64];
    long groups;
    int low = INF;

    Page() {
      Arrays.fill(floors, INF);
    }
  }

  private final Long2ObjectOpenHashMap<Page> pages = new Long2ObjectOpenHashMap<>();

  private static int group(int i) {
    return ((i >>> 2) & 3) | ((i >>> 4) & 12) | ((i >>> 6) & 48);
  }

  private static int bit(int i) {
    return (i & 3) | ((i >>> 2) & 12) | ((i >>> 4) & 48);
  }

  private static int local(int g, int b) {
    int x = ((g & 3) << 2) | (b & 3),
        z = (((g >>> 2) & 3) << 2) | ((b >>> 2) & 3),
        y = ((g >>> 4) << 2) | (b >>> 4);
    return x | (z << 4) | (y << 8);
  }

  void put(long pos, int distance) {
    long sec = Wave.section(pos);
    var p = pages.computeIfAbsent(sec, k -> new Page());
    short i = Wave.local(pos);
    int g = group(i);
    p.cost.put(i, distance);
    p.points[g] |= 1L << bit(i);
    p.groups |= 1L << g;
    if (distance < p.floors[g]) p.floors[g] = distance;
    if (distance < p.low) p.low = distance;
  }

  void remove(long pos, int distance) {
    long sec = Wave.section(pos);
    var p = pages.get(sec);
    short i = Wave.local(pos);
    int g = group(i);
    p.cost.remove(i);
    if (p.cost.isEmpty()) {
      pages.remove(sec);
      return;
    }
    p.points[g] &= ~(1L << bit(i));
    if (p.points[g] == 0) p.groups &= ~(1L << g);
    if (distance == p.floors[g]) {
      int min = INF;
      for (long bits = p.points[g]; bits != 0; bits &= bits - 1) {
        int at = Long.numberOfTrailingZeros(bits);
        min = Math.min(min, p.cost.get((short) local(g, at)));
      }
      int old = p.floors[g];
      p.floors[g] = min;
      if (old == p.low && min != old) {
        p.low = INF;
        for (long bits = p.groups; bits != 0; bits &= bits - 1)
          p.low = Math.min(p.low, p.floors[Long.numberOfTrailingZeros(bits)]);
      }
    }
  }

  long bytes() {
    return pages.size() * 976L;
  }

  private static int metric(int x, int y, int z) {
    int lo = Math.min(x, Math.min(y, z)),
        hi = Math.max(x, Math.max(y, z)),
        mid = x + y + z - lo - hi;
    return (int) Math.min(INF - 1L, 10L * hi + 4L * mid + 3L * lo);
  }

  private static int axis(int p, int lo, int width) {
    return p < lo ? lo - p : Math.max(0, p - (lo + width - 1));
  }

  private static int box(int x, int y, int z, int ox, int oy, int oz, int width) {
    return metric(axis(x, ox, width), axis(y, oy, width), axis(z, oz, width));
  }

  private static boolean earlier(Page p, long section, int x, int y, int z, int d) {
    if (p == null || p.low >= d) return false;
    int ox = SectionPos.x(section) << 4,
        oy = SectionPos.y(section) << 4,
        oz = SectionPos.z(section) << 4;
    if ((long) p.low + box(x, y, z, ox, oy, oz, 16) >= d) return false;
    for (long groups = p.groups; groups != 0; groups &= groups - 1) {
      int g = Long.numberOfTrailingZeros(groups);
      int gx = ox + 4 * (g & 3), gz = oz + 4 * ((g >>> 2) & 3), gy = oy + 4 * (g >>> 4);
      if (p.floors[g] >= d || (long) p.floors[g] + box(x, y, z, gx, gy, gz, 4) >= d) continue;
      for (long points = p.points[g]; points != 0; points &= points - 1) {
        int at = Long.numberOfTrailingZeros(points), cost = p.cost.get((short) local(g, at));
        if (cost >= d) continue;
        int dx = Math.abs(x - (gx + (at & 3))),
            dy = Math.abs(y - (gy + (at >>> 4))),
            dz = Math.abs(z - (gz + ((at >>> 2) & 3)));
        if ((long) cost + metric(dx, dy, dz) < d) return true;
      }
    }
    return false;
  }

  boolean earlier(long pos, int d, int minimum) {
    if (pages.isEmpty() || minimum >= d) return false;
    int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
    // Any unseen point beyond this cube has at least the full remaining cost on just ONE axis.
    int radius = (d - minimum - 1) / 10;
    int lx = (x - radius) >> 4,
        hx = (x + radius) >> 4,
        ly = (y - radius) >> 4,
        hy = (y + radius) >> 4,
        lz = (z - radius) >> 4,
        hz = (z + radius) >> 4;
    long sx = (long) hx - lx + 1, sy = (long) hy - ly + 1, sz = (long) hz - lz + 1;
    if (sx <= 256 && sy <= 256 && sz <= 256 && sx * sy * sz <= pages.size() * 2L) {
      for (int cx = lx; cx <= hx; cx++)
        for (int cy = ly; cy <= hy; cy++)
          for (int cz = lz; cz <= hz; cz++) {
            long s = SectionPos.asLong(cx, cy, cz);
            if (earlier(pages.get(s), s, x, y, z, d)) return true;
          }
    } else {
      for (var it = pages.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
        var e = it.next();
        if (earlier(e.getValue(), e.getLongKey(), x, y, z, d)) return true;
      }
    }
    return false;
  }
}
