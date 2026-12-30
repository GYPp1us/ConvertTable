package com.conval.converttable.biosphere.arrays;

import static org.junit.jupiter.api.Assertions.*;

import com.conval.converttable.biosphere.engine.BiosphereApi.Stone;
import java.util.*;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class ArrayRankingTest {
  @Test
  void wardChoosesPathNotCoordinateDistance() {
    var near = new ArrayState.Ranked(new BlockPos(1, 0, 0), 104);
    var reachable = new ArrayState.Ranked(new BlockPos(3, 0, 0), 30);
    assertFalse(ArrayState.active(Stone.WARD, near.position(), List.of(near, reachable)));
    assertTrue(ArrayState.active(Stone.WARD, reachable.position(), List.of(near, reachable)));
  }

  @Test
  void lexicographicTiesAreStableAtNegativeCoordinates() {
    var p = new ArrayState.Ranked(new BlockPos(-1, 2, -9), 34);
    var q = new ArrayState.Ranked(new BlockPos(-1, 2, -8), 34);
    assertTrue(ArrayState.active(Stone.WARD, p.position(), List.of(q, p)));
    assertFalse(ArrayState.active(Stone.WARD, q.position(), List.of(q, p)));
  }

  @Test
  void threeHasteStonesAreEffectiveAndStandbyTakesTheirPlace() {
    var stones = new ArrayList<ArrayState.Ranked>();
    for (int i = 0; i < 6; i++) stones.add(new ArrayState.Ranked(new BlockPos(1, 1, i - 3), 10));
    assertEquals(
        3, stones.stream().filter(r -> ArrayState.active(Stone.LUX, r.position(), stones)).count());
    var fourth = stones.get(3);
    assertFalse(ArrayState.active(Stone.LUX, fourth.position(), stones));
    stones.removeFirst();
    assertTrue(ArrayState.active(Stone.LUX, fourth.position(), stones));
  }
}
