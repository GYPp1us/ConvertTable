package com.conval.converttable.biosphere.altar;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

final class FrozenRulesTest {
    @Test
    void exhaustiveOrderedSlotsAndCosts() {
        String[] materials = {
            "",
            "amethyst_block",
            "spyglass",
            "gold_block",
            "clock",
            "iron_block",
            "diamond_block",
            "hopper",
            "!"
        };
        int checked = 0;
        for (int l = -2; l <= 3; l++)
            for (int r = -2; r <= 3; r++)
                for (String c : materials)
                    for (int n = 0; n <= 6; n++) {
                        Rite expected = null;
                        if (l >= -1 && r >= -1 && (n == 0) == c.isEmpty()) {
                            boolean both = l >= 0 && r >= 0, one = (l == -1) != (r == -1);
                            if (c.isEmpty() && both && l != r) expected = Rite.SPIRIT;
                            if (c.equals("amethyst_block") && n >= 1 && both && l == r)
                                expected = Rite.RECAST;
                            if (c.equals("spyglass") && one && n >= 1) expected = Rite.OBSERVE;
                            if (c.equals("gold_block") && one && n >= 1) expected = Rite.HASTEN;
                            if (c.equals("clock") && one && n >= 1) expected = Rite.SLOW;
                            if (c.equals("iron_block") && both && l != r && n >= 2)
                                expected = Rite.WARD;
                            if (c.equals("diamond_block")
                                    && n >= 4
                                    && (l == 0 && r == 3 || l == 3 && r == 0))
                                expected = Rite.HARVEST;
                        }
                        assertEquals(
                                expected, Rite.match(l, r, c, n), l + "/" + r + "/" + c + "/" + n);
                        checked++;
                    }
        assertEquals(2268, checked);
    }

    @Test
    void recastIsABijectionOntoOtherThreeAndColdStartNeedsThree() {
        for (int first = 0; first < 4; first++) {
            var choices = new HashSet<Integer>();
            for (int roll = 0; roll < 3; roll++) choices.add(Rite.other(first, roll));
            assertEquals(3, choices.size());
            assertFalse(choices.contains(first));
        }
    }

    @Test
    void independentFloodFillIncludingRowEdges() {
        Random rng = new Random(910051);
        for (int trial = 0; trial < 12000; trial++) {
            long cells = rng.nextLong() & 0x1ffffffffffffL;
            cells &= ~(1L << 24);
            if (trial % 3 == 0) cells |= (rng.nextLong() & 0x1ffffffffffffL) & ~(1L << 24);
            assertEquals(reference(cells), Summit.apron(cells), Long.toHexString(cells));
        }
    }

    static int reference(long field) {
        boolean[][] grid = new boolean[7][7];
        for (int z = 0; z < 7; z++)
            for (int x = 0; x < 7; x++) grid[z][x] = (field & (1L << (7 * z + x))) != 0;
        int max = 0;
        for (int r = 0; r < 7; r++)
            for (int c = 0; c < 7; c++)
                if (grid[r][c]) {
                    var q = new ArrayDeque<Integer>();
                    q.add(7 * r + c);
                    grid[r][c] = false;
                    int xl = 7, xh = -1, zl = 7, zh = -1, count = 0;
                    boolean touches = false;
                    while (!q.isEmpty()) {
                        int p = q.remove(), x = p % 7, z = p / 7;
                        count++;
                        xl = Math.min(xl, x);
                        xh = Math.max(xh, x);
                        zl = Math.min(zl, z);
                        zh = Math.max(zh, z);
                        touches |= Math.abs(x - 3) <= 1 && Math.abs(z - 3) <= 1;
                        for (int[] d : new int[][] {{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
                            int a = x + d[0], b = z + d[1];
                            if (a >= 0 && a < 7 && b >= 0 && b < 7 && grid[b][a]) {
                                grid[b][a] = false;
                                q.add(7 * b + a);
                            }
                        }
                    }
                    if (count >= 25 && xh - xl >= 4 && zh - zl >= 4 && touches) return 25;
                    max = Math.max(max, count);
                }
        return -max;
    }

    @Test
    void summitTracksTheLocalSeaAndWorldRoof() {
        assertEquals(127, Summit.minimum(-64, 320, 63));
        assertEquals(84, Summit.minimum(0, 96, 63));
        assertEquals(40, Summit.minimum(32, 52, 63));
    }
}
