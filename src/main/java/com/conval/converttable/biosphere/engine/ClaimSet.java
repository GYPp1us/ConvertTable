package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import java.util.NoSuchElementException;

/**
 * Already-committed ownership outlives severed frontier generations. Exactly 512 bytes per touched
 * section.
 */
final class ClaimSet extends AbstractLongSet {
  private final Long2ObjectOpenHashMap<long[]> pages = new Long2ObjectOpenHashMap<>();
  private int size;

  @Override
  public boolean add(long p) {
    var words = pages.computeIfAbsent(Wave.section(p), n -> new long[64]);
    int i = Wave.local(p);
    long bit = 1L << (i & 63);
    if ((words[i >>> 6] & bit) != 0) return false;
    words[i >>> 6] |= bit;
    size++;
    return true;
  }

  @Override
  public boolean contains(long p) {
    var words = pages.get(Wave.section(p));
    int i = Wave.local(p);
    return words != null && (words[i >>> 6] & (1L << (i & 63))) != 0;
  }

  void write(java.io.DataOutput out) throws java.io.IOException {
    out.writeInt(pages.size());
    for (var row : pages.long2ObjectEntrySet()) {
      out.writeLong(row.getLongKey());
      var page = new Wave.Page();
      System.arraycopy(row.getValue(), 0, page.reached, 0, 64);
      byte[] packed = page.bits();
      out.writeShort(packed.length);
      out.write(packed);
    }
  }

  void read(java.io.DataInput in) throws java.io.IOException {
    int n = Wave.bound(in.readInt(), 4_000_000);
    for (int j = 0; j < n; j++) {
      long sec = in.readLong();
      int length = Wave.bound(in.readUnsignedShort(), 513);
      byte[] packed = new byte[length];
      in.readFully(packed);
      var page = new Wave.Page();
      page.decode(packed);
      if (pages.put(sec, page.reached) != null)
        throw new java.io.IOException("duplicate ownership section");
      for (long bits : page.reached) size += Long.bitCount(bits);
    }
  }

  long[] words(long section) {
    return pages.get(section);
  }

  long bytes() {
    return pages.size() * 560L;
  }

  @Override
  public int size() {
    return size;
  }

  @Override
  public void clear() {
    pages.clear();
    size = 0;
  }

  @Override
  public LongIterator iterator() {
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
