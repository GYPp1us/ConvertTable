package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.*;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/**
 * Isolated test-only fast clock/occupancy input to the real upstream monthly ledger. No tests
 * inject a render state, style or packet. The reporting explicitly distinguishes this controlled
 * series from the upstream natural overharvest GameTest and the normal UI journey.
 */
final class PortraitFixture {
  static void productiveMonth(ServerLevel level, UUID core, int harvest) {
    try {
      var lm = EngineModule.class.getDeclaredMethod("level", ServerLevel.class);
      lm.setAccessible(true);
      var env = lm.invoke(null, level);
      var sm = env.getClass().getDeclaredMethod("stored", UUID.class);
      sm.setAccessible(true);
      var c = sm.invoke(env, core);
      var bf = c.getClass().getDeclaredField("book");
      bf.setAccessible(true);
      var book = bf.get(c);
      var hm = book.getClass().getDeclaredMethod("harvested", int.class);
      hm.setAccessible(true);
      if (harvest != 0) hm.invoke(book, harvest);
      var advance =
          book.getClass()
              .getDeclaredMethod("advance", int[].class, int.class, int.class, boolean.class);
      advance.setAccessible(true);
      int[] units = {16, 0, 0, 0};
      for (int i = 0; i < 1200; i++) advance.invoke(book, units, 0, 0, false);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError("Frozen real accounting fixture contract changed", e);
    }
  }
}
