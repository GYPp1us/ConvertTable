package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.shorts.Short2IntOpenHashMap;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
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
      cost.defaultReturnValue(INF);
      Arrays.fill(floors, INF);
    }
  }

  // Insertion-linked section iteration has a bounded next operation, even for a sparse hash
  // table after many deletions. It changes only proof order, not which true witnesses qualify.
  private final Long2ObjectLinkedOpenHashMap<Page> pages = new Long2ObjectLinkedOpenHashMap<>();
  static final int PENDING = -1, NO = 0, YES = 1;
  static final int SLICE_UNITS = 192;
  private static final BooleanSupplier UNLIMITED = () -> true;
  private Cursor cursor;
  private int lastSliceUnits, totalPoints;
  private static final int SMALL_MAX = 24;
  private boolean proved;
  private long proofPosition;
  private int proofDistance, proofMinimum, proofResult;

  // A single Wave cannot mutate its held index while its selected, as-yet-undispatched
  // queue head is awaiting this exact proof. The cursor has no influence on persistent state.
  private static final class Cursor {
    long pos, home, section;
    int distance, minimum, x, y, z;
    int lx, hx, ly, hy, lz, hz, cx, cy, cz;
    boolean active, homePending, searchPrepared, cube, cubeDone;
    ObjectIterator<Long2ObjectMap.Entry<Page>> iterator;
    Page page;
    int ox, oy, oz, firstGroup, group, gx, gy, gz;
    long groups, points;

    void clear() {
      active = false;
      page = null;
      iterator = null;
      points = groups = 0;
      firstGroup = -1;
    }
  }

  private void invalidateProof() {
    if (cursor != null) cursor.clear();
    proved = false;
  }

  private int finish(Cursor c, int result, int units) {
    lastSliceUnits = units;
    remember(c.pos, c.distance, c.minimum, result);
    c.clear();
    return result;
  }

  private int remember(long pos, int d, int minimum, int result) {
    proved = true;
    proofPosition = pos;
    proofDistance = d;
    proofMinimum = minimum;
    proofResult = result;
    return result;
  }
  // An exact witness from a previous point often remains closer for neighboring frontier pops.
  // It can prove a positive answer only; removing or replacing it revokes that proof.
  private boolean witnessed;
  private long witnessPosition;
  private int witnessCost, witnessX, witnessY, witnessZ;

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
    invalidateProof();
    if (witnessed && witnessPosition == pos) witnessed = false;
    long sec = Wave.section(pos);
    var p = pages.computeIfAbsent(sec, k -> new Page());
    short i = Wave.local(pos);
    int g = group(i);
    if (p.cost.put(i, distance) == INF) totalPoints++;
    p.points[g] |= 1L << bit(i);
    p.groups |= 1L << g;
    if (distance < p.floors[g]) p.floors[g] = distance;
    if (distance < p.low) p.low = distance;
  }

  void remove(long pos, int distance) {
    invalidateProof();
    if (witnessed && witnessPosition == pos) witnessed = false;
    long sec = Wave.section(pos);
    var p = pages.get(sec);
    short i = Wave.local(pos);
    int g = group(i);
    if (p.cost.remove(i) != INF) totalPoints--;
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
    return 224L + pages.size() * 992L;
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

  /**
   * Exact affirmative/negative result, or PENDING after a bounded piece of a negative proof.
   * Each work unit examines at most one actual section, one 4x4x4 group, or one held point.
   * No clock reading is treated as a distance witness. A new or changed query drops the cursor;
   * the caller may not dispatch the selected frontier record until the proof finishes.
   */
  int earlierBounded(long pos, int d, int minimum, BooleanSupplier time) {
    lastSliceUnits = 0;
    if (pages.isEmpty() || minimum >= d) return NO;
    if (proved && proofPosition == pos && proofDistance == d && proofMinimum == minimum) return proofResult;
    if (witnessed) {
      int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
      if ((long) witnessCost
              + metric(Math.abs(x - witnessX), Math.abs(y - witnessY), Math.abs(z - witnessZ))
          < d) return YES;
      witnessed = false;
    }
    if (!time.getAsBoolean()) return PENDING;
    // At most 24 actual held points means at most 24 occupied sections/groups/points.
    // The cube enumeration is restricted to twice the occupied section count, so the
    // complete direct query examines at most 1 + 4*24 logical units, unlike large proofs.
    if (totalPoints <= SMALL_MAX) {
      if (cursor != null) cursor.clear();
      int result = smallProof(pos, d, minimum) ? YES : NO;
      return remember(pos, d, minimum, result);
    }
    if (cursor == null) cursor = new Cursor();
    var c = cursor;
    if (!c.active || c.pos != pos || c.distance != d || c.minimum != minimum) start(c, pos, d, minimum);
    int unit = 0;
    while (unit < SLICE_UNITS) {
      if ((unit & 15) == 0 && !time.getAsBoolean()) {
        lastSliceUnits = unit;
        return PENDING;
      }
      if (c.points != 0) {
        long points = c.points;
        var costs = c.page.cost;
        int g = c.group, gx = c.gx, gy = c.gy, gz = c.gz;
        while (points != 0 && unit < SLICE_UNITS) {
          if ((unit & 15) == 0 && !time.getAsBoolean()) {
            c.points = points;
            lastSliceUnits = unit;
            return PENDING;
          }
          unit++;
          int at = Long.numberOfTrailingZeros(points);
          points &= points - 1;
          int cost = costs.get((short) local(g, at));
          if (cost >= d) continue;
          int wx = gx + (at & 3), wy = gy + (at >>> 4), wz = gz + ((at >>> 2) & 3);
          if ((long) cost + metric(Math.abs(c.x - wx), Math.abs(c.y - wy), Math.abs(c.z - wz)) < d) {
            setWitness(wx, wy, wz, cost);
            return finish(c, YES, unit);
          }
        }
        c.points = points;
        continue;
      }
      unit++;
      if (c.firstGroup >= 0 || c.groups != 0) {
        int g;
        if (c.firstGroup >= 0) {
          g = c.firstGroup;
          c.firstGroup = -1;
        } else {
          g = Long.numberOfTrailingZeros(c.groups);
          c.groups &= c.groups - 1;
        }
        c.group = g;
        c.gx = c.ox + 4 * (g & 3);
        c.gz = c.oz + 4 * ((g >>> 2) & 3);
        c.gy = c.oy + 4 * (g >>> 4);
        if (c.page.floors[g] < d
            && (long) c.page.floors[g] + box(c.x, c.y, c.z, c.gx, c.gy, c.gz, 4) < d)
          c.points = c.page.points[g];
        continue;
      }
      if (!nextPage(c)) {
        return finish(c, NO, unit);
      }
      if (c.page == null || c.page.low >= d) continue;
      c.ox = SectionPos.x(c.section) << 4;
      c.oy = SectionPos.y(c.section) << 4;
      c.oz = SectionPos.z(c.section) << 4;
      if ((long) c.page.low + box(c.x, c.y, c.z, c.ox, c.oy, c.oz, 16) >= d) continue;
      int nearX = Math.clamp(c.x - c.ox, 0, 15);
      int nearY = Math.clamp(c.y - c.oy, 0, 15);
      int nearZ = Math.clamp(c.z - c.oz, 0, 15);
      int near = (nearX >>> 2) | ((nearZ >>> 2) << 2) | ((nearY >>> 2) << 4);
      long mask = 1L << near;
      c.firstGroup = (c.page.groups & mask) == 0 ? -1 : near;
      c.groups = c.page.groups & ~mask;
    }
    lastSliceUnits = SLICE_UNITS;
    return PENDING;
  }

  private void setWitness(int x, int y, int z, int cost) {
    witnessed = true;
    witnessPosition = BlockPos.asLong(x, y, z);
    witnessCost = cost;
    witnessX = x;
    witnessY = y;
    witnessZ = z;
  }

  private boolean smallGroup(Page p, int g, int x, int y, int z, int d, int ox, int oy, int oz) {
    lastSliceUnits++;
    int gx = ox + 4 * (g & 3), gz = oz + 4 * ((g >>> 2) & 3), gy = oy + 4 * (g >>> 4);
    if (p.floors[g] >= d || (long) p.floors[g] + box(x, y, z, gx, gy, gz, 4) >= d) return false;
    for (long points = p.points[g]; points != 0; points &= points - 1) {
      lastSliceUnits++;
      int at = Long.numberOfTrailingZeros(points), cost = p.cost.get((short) local(g, at));
      if (cost >= d) continue;
      int wx = gx + (at & 3), wy = gy + (at >>> 4), wz = gz + ((at >>> 2) & 3);
      if ((long) cost + metric(Math.abs(x - wx), Math.abs(y - wy), Math.abs(z - wz)) < d) {
        setWitness(wx, wy, wz, cost);
        return true;
      }
    }
    return false;
  }

  private boolean smallPage(Page p, long s, int x, int y, int z, int d) {
    lastSliceUnits++;
    if (p == null || p.low >= d) return false;
    int ox = SectionPos.x(s) << 4, oy = SectionPos.y(s) << 4, oz = SectionPos.z(s) << 4;
    if ((long) p.low + box(x, y, z, ox, oy, oz, 16) >= d) return false;
    int near = (Math.clamp(x - ox,0,15) >>> 2)
        | ((Math.clamp(z - oz,0,15) >>> 2) << 2)
        | ((Math.clamp(y - oy,0,15) >>> 2) << 4);
    long mask = 1L << near;
    if ((p.groups & mask) != 0 && smallGroup(p, near, x,y,z,d,ox,oy,oz)) return true;
    for (long bits = p.groups & ~mask; bits != 0; bits &= bits - 1)
      if (smallGroup(p, Long.numberOfTrailingZeros(bits),x,y,z,d,ox,oy,oz)) return true;
    return false;
  }

  private boolean smallProof(long pos, int d, int minimum) {
    int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
    long home = Wave.section(pos);
    if (smallPage(pages.get(home),home,x,y,z,d)) return true;
    int radius = (d - minimum - 1) / 10;
    int lx = (x-radius)>>4, hx = (x+radius)>>4, ly = (y-radius)>>4, hy = (y+radius)>>4,
        lz = (z-radius)>>4, hz = (z+radius)>>4;
    long sx = (long)hx-lx+1, sy=(long)hy-ly+1, sz=(long)hz-lz+1;
    if (sx<=256&&sy<=256&&sz<=256&&sx*sy*sz<=pages.size()*2L) {
      for (int a=lx;a<=hx;a++)for(int b=ly;b<=hy;b++)for(int c=lz;c<=hz;c++){
        long k=SectionPos.asLong(a,b,c);
        if(k!=home&&smallPage(pages.get(k),k,x,y,z,d))return true;
      }
    } else {
      for(var it=pages.long2ObjectEntrySet().fastIterator();it.hasNext();){
        var e=it.next();long k=e.getLongKey();
        if(k!=home&&smallPage(e.getValue(),k,x,y,z,d))return true;
      }
    }
    return false;
  }

  private void start(Cursor c, long pos, int d, int minimum) {
    c.clear();
    c.active = c.homePending = true;
    c.pos = pos;
    c.home = Wave.section(pos);
    c.distance = d;
    c.minimum = minimum;
    c.x = BlockPos.getX(pos);
    c.y = BlockPos.getY(pos);
    c.z = BlockPos.getZ(pos);
    c.searchPrepared = false;
  }

  private void prepareSearch(Cursor c) {
    c.searchPrepared = true;
    int radius = (c.distance - c.minimum - 1) / 10;
    c.lx = c.cx = (c.x - radius) >> 4;
    c.hx = (c.x + radius) >> 4;
    c.ly = c.cy = (c.y - radius) >> 4;
    c.hy = (c.y + radius) >> 4;
    c.lz = c.cz = (c.z - radius) >> 4;
    c.hz = (c.z + radius) >> 4;
    long sx = (long) c.hx - c.lx + 1, sy = (long) c.hy - c.ly + 1, sz = (long) c.hz - c.lz + 1;
    c.cube = sx <= 256 && sy <= 256 && sz <= 256 && sx * sy * sz <= pages.size() * 2L;
    c.cubeDone = false;
  }

  private boolean nextPage(Cursor c) {
    if (c.homePending) {
      c.homePending = false;
      c.section = c.home;
      c.page = pages.get(c.home);
      return true;
    }
    if (!c.searchPrepared) prepareSearch(c);
    if (c.cube) {
      if (c.cubeDone) return false;
      long key = SectionPos.asLong(c.cx, c.cy, c.cz);
      // Advance exactly one bounded grid coordinate. Home is already inspected.
      if (c.cz < c.hz) c.cz++;
      else {
        c.cz = c.lz;
        if (c.cy < c.hy) c.cy++;
        else {
          c.cy = c.ly;
          if (c.cx < c.hx) c.cx++;
          else c.cubeDone = true;
        }
      }
      c.section = key;
      c.page = key == c.home ? null : pages.get(key);
      return true;
    }
    if (c.iterator == null) c.iterator = pages.long2ObjectEntrySet().fastIterator();
    if (!c.iterator.hasNext()) return false;
    var entry = c.iterator.next();
    c.section = entry.getLongKey();
    c.page = c.section == c.home ? null : entry.getValue();
    return true;
  }

  /** Synchronous compatibility entry used only when the caller has no wall deadline. */
  boolean earlier(long pos, int d, int minimum) {
    int result;
    do result = earlierBounded(pos, d, minimum, UNLIMITED); while (result == PENDING);
    return result == YES;
  }

  int lastSliceUnits() { return lastSliceUnits; }
}
