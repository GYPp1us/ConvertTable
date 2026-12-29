package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/** Six faces, no bounding-box-as-wall shortcut. Incomplete/revoked certificates never pay. */
final class Closure {
  enum Seal {
    UNKNOWN,
    OPEN,
    CLOSED
  }

  interface Space extends Wave.Space {
    boolean exterior(long p);
  }

  static final int[][] FACES = {
    {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
  };
  private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
  private final ClaimSet seen = new ClaimSet();
  // Unknown regions are witnessed as actual chunk keys so a later chunk event re-certifies
  // the enclosure even if the visible advancing wave hasn't reached this far.
  private final LongOpenHashSet missingColumns = new LongOpenHashSet(),
      observedColumns = new LongOpenHashSet();
  private long lastObservedColumn = Long.MIN_VALUE;
  private int popped;
  private boolean missing;

  private void missing(long pos) {
    missing = true;
    missingColumns.add(
        net.minecraft.world.level.ChunkPos.pack(
            net.minecraft.core.BlockPos.getX(pos) >> 4,
            net.minecraft.core.BlockPos.getZ(pos) >> 4));
  }

  boolean touchesChunk(int x, int z) {
    return missingColumns.contains(net.minecraft.world.level.ChunkPos.pack(x, z))
        || observedColumns.contains(net.minecraft.world.level.ChunkPos.pack(x, z));
  }

  int popped() {
    return popped;
  }

  int queued() {
    return queue.size();
  }

  int missingColumns() {
    return missingColumns.size();
  }

  private Seal state = Seal.UNKNOWN;

  Closure(long root) {
    seen.add(root);
    queue.enqueue(root);
  }

  boolean pending() {
    return !queue.isEmpty() && state == Seal.UNKNOWN;
  }

  Seal state() {
    return state;
  }

  long bytes() {
    return seen.bytes()
        + queue.size() * 12L
        + (missingColumns.size() + observedColumns.size()) * 24L;
  }

  boolean includes(long p) {
    return state == Seal.CLOSED && seen.contains(p);
  }

  int step(Space space) {
    if (!pending()) return 0;
    long here = queue.dequeueLong();
    popped++;
    long column =
        net.minecraft.world.level.ChunkPos.pack(
            net.minecraft.core.BlockPos.getX(here) >> 4,
            net.minecraft.core.BlockPos.getZ(here) >> 4);
    if (lastObservedColumn != column) {
      lastObservedColumn = column;
      observedColumns.add(column);
    }
    var c = space.at(here);
    if (c == Wave.Cell.UNKNOWN) {
      missing(here);
    } else if (c != Wave.Cell.WALL) {
      if (space.exterior(here)) {
        state = Seal.OPEN;
        queue.clear();
        seen.clear();
        return 1;
      }
      for (int[] d : FACES) {
        long next = Wave.offset(here, d[0], d[1], d[2]);
        if (seen.contains(next)) continue;
        var n = space.at(next);
        if (n == Wave.Cell.UNKNOWN) {
          missing(next);
          continue;
        }
        // A foreign core does not constitute a physical barrier.
        if (n != Wave.Cell.WALL) {
          seen.add(next);
          queue.enqueue(next);
        }
      }
    }
    if (queue.isEmpty() && !missing) state = Seal.CLOSED;
    return 1;
  }

  /**
   * Find an axis-normal 1..9 cell aperture surrounded by actual seals, then prove the two sides.
   * Both searches share a cap. A bypass, two openings or unknown chunks is inconclusive.
   */
  static int aperture(long root, long opening, Space space, int cap) {
    var p = new Aperture(root, opening, space, cap);
    while (!p.done) p.step();
    return p.area;
  }

  static boolean neck(long p, Space world) {
    int walls = 0;
    for (int n = 0; n < 6; n++) {
      int[] d = FACES[n];
      if (world.at(Wave.offset(p, d[0], d[1], d[2])) == Wave.Cell.WALL) walls |= 1 << n;
    }
    if (Integer.bitCount(walls) < 3) return false;
    return (walls & 3) == 0 || (walls & 12) == 0 || (walls & 48) == 0;
  }

  /**
   * One bounded interface search or one certificate pop per call; large chambers cannot block one
   * tick.
   */
  static final class Aperture {
    final long root, opening;
    final Space space;
    int remaining, axis, area;
    boolean done;
    LongOpenHashSet holes;
    Space filled;
    Closure inside, outside;

    Aperture(long root, long opening, Space space, int cap) {
      this.root = root;
      this.opening = opening;
      this.space = space;
      remaining = cap;
    }

    void step() {
      if (done) return;
      if (--remaining < 0 || space.at(opening) != Wave.Cell.PASS) {
        done = true;
        return;
      }
      if (inside == null) {
        if (axis >= 3) {
          done = true;
          return;
        }
        int b = (axis + 1) % 3, c = (axis + 2) % 3;
        var mask = new LongOpenHashSet();
        var q = new LongArrayFIFOQueue();
        mask.add(opening);
        q.enqueue(opening);
        boolean bounded = true;
        while (!q.isEmpty() && mask.size() <= 9 && bounded) {
          long p = q.dequeueLong();
          for (int t : new int[] {b, c})
            for (int sign : new int[] {-1, 1}) {
              long next = axis(p, t, sign);
              var f = space.at(next);
              if (f == Wave.Cell.UNKNOWN) {
                bounded = false;
                break;
              }
              if (f != Wave.Cell.WALL && mask.add(next)) q.enqueue(next);
            }
        }
        if (!bounded || mask.size() > 9) {
          axis++;
          return;
        }
        holes = mask;
        filled =
            new Space() {
              public Wave.Cell at(long p) {
                return mask.contains(p) ? Wave.Cell.WALL : space.at(p);
              }

              public boolean exterior(long p) {
                return space.exterior(p);
              }
            };
        inside = new Closure(root);
        return;
      }
      if (inside.pending()) {
        inside.step(filled);
        return;
      }
      if (inside.state() != Seal.CLOSED) {
        next();
        return;
      }
      long neg = axis(opening, axis, -1), pos = axis(opening, axis, 1);
      if (inside.includes(neg) == inside.includes(pos)) {
        next();
        return;
      }
      if (outside == null) outside = new Closure(inside.includes(neg) ? pos : neg);
      if (outside.pending()) {
        outside.step(filled);
        return;
      }
      if (outside.state() == Seal.OPEN) {
        area = holes.size();
        done = true;
      } else next();
    }

    private void next() {
      axis++;
      inside = null;
      outside = null;
    }
  }

  private static long axis(long p, int axis, int sign) {
    return Wave.offset(p, axis == 0 ? sign : 0, axis == 1 ? sign : 0, axis == 2 ? sign : 0);
  }
}
