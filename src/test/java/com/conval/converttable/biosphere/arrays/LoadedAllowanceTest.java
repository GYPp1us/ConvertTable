package com.conval.converttable.biosphere.arrays;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LoadedAllowanceTest {
  @Test
  void fourWattsPerLoadedMinute() {
    var budget = new LoadedAllowance();
    for (int i = 0; i < 299; i++) budget.tick(1);
    assertFalse(budget.affords(1));
    budget.tick(1);
    assertTrue(budget.affords(1));
    for (int i = 0; i < 900; i++) budget.tick(1);
    for (int i = 0; i < 4; i++) budget.debit(1);
    assertFalse(budget.affords(1));
    assertThrows(IllegalStateException.class, () -> budget.debit(1));
  }

  @Test
  void rareSampleNeedsThreeRealLoadedMinutesAndCannotMakeABurst() {
    var budget = new LoadedAllowance();
    for (int i = 0; i < 3599; i++) budget.tick(12);
    assertFalse(budget.affords(12));
    budget.tick(12);
    assertTrue(budget.affords(12));
    for (int i = 0; i < 7000; i++) budget.tick(12);
    budget.debit(12);
    assertEquals(0, budget.read());
  }

  @Test
  void persistenceNeverCreditsAwayTimeAndSampleChangeResets() {
    var a = new LoadedAllowance();
    for (int i = 0; i < 835; i++) a.tick(11);
    var b = new LoadedAllowance();
    b.restore(a.read(), 11);
    assertEquals(3340, b.read());
    assertFalse(b.affords(11));
    b.reset();
    assertFalse(b.affords(1));
    b.restore(Long.MIN_VALUE, 20);
    assertEquals(0, b.read());
    b.restore(Long.MAX_VALUE, 8);
    assertEquals(9600, b.read());
    b.debit(8);
    assertEquals(0, b.read());
  }

  @Test
  void actualFrozenCatalogPrices() {
    for (int w : new int[] {1, 2, 4, 6, 8, 24, 32}) {
      var a = new LoadedAllowance();
      int required = 300 * w;
      for (int t = 0; t < required - 1; t++) a.tick(w);
      assertFalse(a.affords(w));
      a.tick(w);
      assertTrue(a.affords(w));
      a.debit(w);
      assertEquals(0, a.read());
    }
  }
}
