package com.conval.converttable.biosphere.core;

import static org.junit.jupiter.api.Assertions.*;

import com.conval.converttable.biosphere.engine.ClimateCatalog;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ClimateRulesTest {
  private ClimateWire.Catalog frozen() {
    var input = getClass().getResourceAsStream("/data/convert_table/biosphere/catalog.json");
    assertNotNull(input);
    return ClimateWire.Catalog.from(
        new ClimateCatalog(new InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8)));
  }

  @Test
  void everyPresetIsReachableFromEveryOtherWithoutAKey() {
    var c = frozen();
    assertEquals(16, c.pools().size());
    assertEquals(57, c.pools().stream().mapToInt(p -> p.members().size()).sum());
    for (var start : c.pools()) {
      Set<String> seen = new HashSet<>();
      Deque<String> todo = new ArrayDeque<>();
      todo.add(start.id());
      while (!todo.isEmpty()) {
        String x = todo.removeFirst();
        if (!seen.add(x)) continue;
        for (boolean terrain : List.of(false, true))
          for (int step : List.of(-1, 1)) todo.add(c.step(x, terrain, step));
      }
      assertEquals(16, seen.size());
    }
  }

  @Test
  void onlyTheLivePoolKeysAreOfferedAndOnlyOneTerrainIsCycled() {
    var c = frozen();
    for (var p : c.pools()) {
      assertFalse(p.accepts("minecraft:bedrock"));
      assertFalse(p.accepts(""));
      assertTrue(p.members().stream().allMatch(m -> p.accepts(m.item())));
      assertEquals(p.id(), c.step(c.step(p.id(), false, 1), false, -1));
      assertEquals(p.terrain(), c.pool(c.step(p.id(), false, 1)).terrain());
      assertNotEquals(p.terrain(), c.pool(c.step(p.id(), true, -1)).terrain());
    }
  }

  @Test
  void noFalseSteadyStateWhenDormantOrUnloaded() {
    assertEquals(ArmillaryState.Pose.WITHERING, ArmillaryState.pose("DORMANT", true));
    for (String s : List.of("SUSPENDED", "RETIRED", "unknown"))
      assertEquals(ArmillaryState.Pose.IDLE, ArmillaryState.pose(s, true));
    assertEquals(ArmillaryState.Pose.EXPANDING, ArmillaryState.pose("SPROUTING", false));
    assertEquals(ArmillaryState.Pose.EXPANDING, ArmillaryState.pose("HEALTHY", true));
    assertEquals(ArmillaryState.Pose.STABLE, ArmillaryState.pose("STRAINED", false));
  }

  @Test
  void interruptingRotationPreservesBothAngleAndSpeed() {
    var a = new ArmillaryState.Motion(0, 24, 0, .78);
    for (long t = 0; t < 120; t++) {
      var b = a.to(t, .025);
      assertEquals(a.angleAt(t) % 360, b.angleAt(t), 1e-8);
      assertEquals(a.speedAt(t), b.speedAt(t), 1e-8);
      assertEquals(.025, b.speedAt(t + 24), 1e-8);
      assertTrue(b.angleAt(t + 60) >= b.angleAt(t));
    }
  }

  @Test
  void stoppedMotionDoesNotCreepOrRollOverAtTheMinute() {
    var a = new ArmillaryState.Motion(2000, 23, .8, 0);
    assertEquals(a.angleAt(2024), a.angleAt(90000000), 1e-8);
    assertEquals(23, a.angleAt(1999), 1e-8);
  }
}
