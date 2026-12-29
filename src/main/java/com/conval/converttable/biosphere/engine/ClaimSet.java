package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import java.util.NoSuchElementException;

/**
 * Already-committed ownership outlives severed frontier generations. Exactly 512 bytes per touched
 * section.
 */
final class ClaimSet extends AbstractLongSet {
  private final Long2ObjectLinkedOpenHashMap<long[]> pages = new Long2ObjectLinkedOpenHashMap<>();
  private final Long2LongOpenHashMap clean = new Long2LongOpenHashMap(),
      cold = new Long2LongOpenHashMap();
  private final Long2ObjectOpenHashMap<java.util.concurrent.CompletableFuture<byte[]>> fetching =
      new Long2ObjectOpenHashMap<>();
  Wave.Pager pager;
  long serial, cacheGeneration;
  private boolean lru;

  private static byte[] packed(long[] words) throws java.io.IOException {
    var pg = new Wave.Page();
    System.arraycopy(words, 0, pg.reached, 0, 64);
    return pg.bits();
  }

  boolean pending(long sec) {
    if (!cold.containsKey(sec)) return false;
    if (pager == null) throw new IllegalStateException("Unbound cold ownership page");
    var f = fetching.get(sec);
    if (f == null) {
      f = pager.get(sec, cold.get(sec));
      fetching.put(sec, f);
    }
    if (!f.isDone()) return true;
    var row = new Wave.Page();
    try {
      row.decode(f.join());
    } catch (java.io.IOException corrupt) {
      throw new java.io.UncheckedIOException(corrupt);
    }
    clean.put(sec, cold.remove(sec));
    fetching.remove(sec);
    pages.putAndMoveToLast(sec, row.reached);
    cacheGeneration++;
    return false;
  }

  boolean anyCold() {
    return !cold.isEmpty();
  }

  boolean spill() {
    if (pager == null || pages.size() < 2) return false;
    lru = true;
    long sec = pages.firstLongKey();
    long[] words = pages.get(sec);
    long stamp = clean.get(sec);
    if (stamp == 0) {
      stamp = ++serial;
      try {
        pager.put(sec, stamp, packed(words));
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    }
    cold.put(sec, stamp);
    clean.remove(sec);
    pages.removeFirst();
    cacheGeneration++;
    return true;
  }

  private int size;

  @Override
  public boolean add(long p) {
    long section = Wave.section(p);
    if (pending(section))
      throw new IllegalStateException("Ownership cannot be modified until its page is ready");
    var words = pages.get(section);
    if (words == null) {
      words = new long[64];
      pages.put(section, words);
      cacheGeneration++;
    }
    int i = Wave.local(p);
    long bit = 1L << (i & 63);
    if ((words[i >>> 6] & bit) != 0) return false;
    words[i >>> 6] |= bit;
    size++;
    clean.remove(section);
    return true;
  }

  @Override
  public boolean contains(long p) {
    long sec = Wave.section(p);
    if (pending(sec))
      throw new IllegalStateException("Unresolved ownership must not be treated as free");
    var words = words(sec);
    int i = Wave.local(p);
    return words != null && (words[i >>> 6] & (1L << (i & 63))) != 0;
  }

  // Embedded form exists only for disk-neutral round-trip tests. A production head has no hot
  // ownership data.
  void write(java.io.DataOutput out, Wave.SavePage target) throws java.io.IOException {
    out.writeInt(size);
    out.writeInt(target == null ? pages.size() : 0);
    for (var row : pages.long2ObjectEntrySet()) {
      long sec = row.getLongKey();
      if (target == null) {
        out.writeLong(sec);
        byte[] bytes = packed(row.getValue());
        out.writeShort(bytes.length);
        out.write(bytes);
      } else if (!clean.containsKey(sec)) {
        long stamp = ++serial;
        target.stage(sec, stamp, packed(row.getValue()));
        clean.put(sec, stamp);
      }
    }
    out.writeLong(serial);
    out.writeInt(cold.size() + (target == null ? 0 : pages.size()));
    for (var row : cold.long2LongEntrySet()) {
      out.writeLong(row.getLongKey());
      out.writeLong(row.getLongValue());
    }
    if (target != null)
      for (long sec : pages.keySet()) {
        out.writeLong(sec);
        out.writeLong(clean.get(sec));
      }
  }

  void read(java.io.DataInput in) throws java.io.IOException {
    size = Wave.bound(in.readInt(), Integer.MAX_VALUE);
    int n = Wave.bound(in.readInt(), 4_000_000), pop = 0;
    for (int j = 0; j < n; j++) {
      long sec = in.readLong();
      int len = Wave.bound(in.readUnsignedShort(), 513);
      byte[] data = new byte[len];
      in.readFully(data);
      var pg = new Wave.Page();
      pg.decode(data);
      if (pages.put(sec, pg.reached) != null)
        throw new java.io.IOException("Duplicate claim section");
      for (long word : pg.reached) pop += Long.bitCount(word);
    }
    serial = in.readLong();
    int tot = Wave.bound(in.readInt(), 4_000_000);
    for (int j = 0; j < tot; j++) {
      long sec = in.readLong(), stamp = in.readLong();
      if (stamp <= 0 || stamp > serial || cold.put(sec, stamp) != 0 || pages.containsKey(sec))
        throw new java.io.IOException("Invalid immutable claim reference");
    }
    if (pop > size || tot == 0 && pop != size)
      throw new java.io.IOException("Claim total mismatch");
  }

  long[] words(long section) {
    return lru ? pages.getAndMoveToLast(section) : pages.get(section);
  }

  long bytes() {
    return pages.size() * 560L + cold.size() * 24L + fetching.size() * 112L;
  }

  @Override
  public int size() {
    return size;
  }

  @Override
  public void clear() {
    pages.clear();
    clean.clear();
    cold.clear();
    fetching.clear();
    cacheGeneration++;
    size = 0;
  }

  @Override
  public LongIterator iterator() {
    if (anyCold())
      throw new IllegalStateException(
          "A cold ownership index may not be enumerated in the game tick");
    var it = pages.long2ObjectEntrySet().iterator();
    return new LongIterator() {
      long sec, bits;
      long[] words;
      int word = 64;

      public boolean hasNext() {
        while (bits == 0) {
          if (word >= 64) {
            if (!it.hasNext()) return false;
            var e = it.next();
            sec = e.getLongKey();
            words = e.getValue();
            word = 0;
          }
          bits = words[word++];
        }
        return true;
      }

      public long nextLong() {
        if (!hasNext()) throw new NoSuchElementException();
        int i = Long.numberOfTrailingZeros(bits);
        bits &= bits - 1;
        return Wave.position(sec, (word - 1) * 64 + i);
      }
    };
  }
}
