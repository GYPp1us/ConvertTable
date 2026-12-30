package com.conval.converttable.biosphere.engine;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/** An immutable same-tick sample and its interruptible geometry walk. Does not retain a level or a wave. */
final class ContourSlice {
  static final int SIDE = SurveyContours.SIDE, GRID = SIDE + 2;
  static final int LINES = (SIDE + 1) * (SIDE + 1);
  static final int FILL = GRID * GRID;
  static final int TOTAL = FILL + 3 * LINES;

  interface Sections {
    /** Must return an immutable 4096-bit page, null for cold, without initiating a read. */
    long[] copy(int ring, long section);
  }

  /** All arrays below are private copies, except shared read-only all-zero pages. */
  static final class Photo {
    final BlockPos origin;
    final long tick, generation, commits;
    final int noData, loaded, nx, ny, nz, sx, sy, sz, minY, maxY;
    final long[][][] pages;
    int unloaded, cold;

    // The halo straddles at most 3x3x3 sections (2x2x2 for the regular aperture).
    Photo(BlockPos origin, long tick, long generation, long commits, int noData,
        int loaded, int minY, int maxY, Sections source) {
      this.origin = origin.immutable();
      this.tick = tick;
      this.generation = generation;
      this.commits = commits;
      this.noData = noData;
      this.loaded = loaded;
      this.minY = minY;
      this.maxY = maxY;
      sx = (origin.getX() - 1) >> 4; sy = (origin.getY() - 1) >> 4; sz = (origin.getZ() - 1) >> 4;
      nx = ((origin.getX() + SIDE) >> 4) - sx + 1;
      ny = ((origin.getY() + SIDE) >> 4) - sy + 1;
      nz = ((origin.getZ() + SIDE) >> 4) - sz + 1;
      pages = new long[nx * ny * nz][3][];
      for (int dy = 0; dy < ny; dy++) {
        int by = (sy + dy) * 16;
        if (by + 15 < minY || by > maxY) continue;
        for (int dz = 0; dz < nz; dz++) for (int dx = 0; dx < nx; dx++) {
          int col = dz * nx + dx;
          if ((loaded & (1 << col)) == 0) { unloaded |= 7 & ~noData; continue; }
          var rr = pages[dy * nz * nx + col];
          long section = SectionPos.asLong(sx + dx, sy + dy, sz + dz);
          for (int r = 0; r < 3; r++) if ((noData & (1 << r)) == 0) {
            rr[r] = source.copy(r, section);
            if (rr[r] == null) cold |= 1 << r;
          }
        }
      }
    }

    /** Low three bits are committed membership; the next three are unknown membership. */
    int cell(int x, int y, int z) {
      if (y < minY || y > maxY) return 0;
      var rr = pages[(((y >> 4) - sy) * nz + ((z >> 4) - sz)) * nx + ((x >> 4) - sx)];
      int slot = (x & 15) | ((z & 15) << 4) | ((y & 15) << 8);
      long mask = 1L << (slot & 63);
      int result = 0;
      for (int r = 0; r < 3; r++) {
        if (rr[r] == null) result |= 1 << (3 + r);
        else if ((rr[r][slot >>> 6] & mask) != 0) result |= 1 << r;
      }
      return result;
    }
  }

  private final Photo photo;
  private final byte[] volume = new byte[GRID * GRID * GRID];
  private final ArrayList<SurveyContours.Segment> out = new ArrayList<>();
  private final int[] counts = new int[3], start = new int[3];
  int cursor, clipped, window;

  ContourSlice(Photo sample) { photo = sample; }

  /** At most workRows of 18 cells/16 edges each. Never combines samples from different ticks. */
  void step(int workRows) {
    int end = Math.min(TOTAL, cursor + workRows);
    while (cursor < end) {
      int row = cursor++;
      if (row < FILL) {
        int y = row / GRID - 1, z = row % GRID - 1;
        for (int x = -1; x <= SIDE; x++) {
          int v = photo.cell(photo.origin.getX() + x, photo.origin.getY() + y, photo.origin.getZ() + z);
          volume[row * GRID + x + 1] = (byte) v;
          if (x >= 0 && x < SIDE && y >= 0 && y < SIDE && z >= 0 && z < SIDE
              && (x == 0 || y == 0 || z == 0 || x == SIDE-1 || y == SIDE-1 || z == SIDE-1))
            window |= v & 7;
        }
      } else {
        int n = row - FILL, axis = n / LINES, u = (n % LINES) / (SIDE + 1), v = n % (SIDE + 1);
        int slot = index(axis == 0 ? 0 : axis == 1 ? v : u,
            axis == 0 ? u : axis == 1 ? 0 : v, axis == 0 ? v : axis == 1 ? u : 0);
        int stride = axis == 0 ? 1 : axis == 1 ? GRID * GRID : GRID;
        int du = axis == 0 ? GRID * GRID : axis == 1 ? GRID : 1;
        int dv = axis == 0 ? GRID : axis == 1 ? 1 : GRID * GRID;
        int previous = 0;
        for (int at = 0; at <= SIDE; at++, slot += stride) {
          int edges = 0;
          if (at < SIDE) {
            int a=volume[slot], b=volume[slot-du], c=volume[slot-dv], d=volume[slot-du-dv];
            // A genuine surface crease changes occupancy along both perpendicular axes.
            // Suppress any edge whose four-cell stencil crosses unobserved data.
            edges=((a^b) | (c^d)) & ((a^c) | (b^d)) & ~((a|b|c|d) >>> 3) & 7;
          }
          int changes = edges ^ previous;
          while (changes != 0) {
            int ring = Integer.numberOfTrailingZeros(changes);
            changes &= changes - 1;
            if ((edges & (1 << ring)) != 0) start[ring] = at;
            else if (counts[ring] == SurveyContours.PER_RING) clipped |= 1 << ring;
            else {
              counts[ring]++;
              out.add(new SurveyContours.Segment(ring, point(axis, start[ring], u, v), point(axis, at, u, v)));
            }
          }
          previous = edges;
        }
      }
    }
  }

  private static int index(int x, int y, int z) { return ((y+1)*GRID+(z+1))*GRID+x+1; }
  private BlockPos point(int axis, int at, int u, int v) {
    return switch (axis) {
      case 0 -> photo.origin.offset(at,u,v);
      case 1 -> photo.origin.offset(v,at,u);
      default -> photo.origin.offset(u,v,at);
    };
  }

  boolean done() { return cursor == TOTAL; }
  SurveyContours.Frame finish(java.util.UUID core) {
    if (!done()) throw new IllegalStateException("Contour frame is incomplete");
    return new SurveyContours.Frame(SurveyContours.State.READY, core, photo.tick, photo.generation,
        photo.commits, photo.origin, photo.noData, photo.unloaded, photo.cold, clipped, window, out);
  }
}
