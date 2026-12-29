package com.conval.converttable.biosphere.engine;

import java.io.*;
import java.util.*;

/**
 * Typed, length/CRC protected child records. A single SQLite head transaction publishes all parts.
 */
final class StateParts {
  static final Set<String> TABLES = Set.of("frontier", "parked", "book", "habitat_bed");

  record Key(String table, int slot) {
    Key {
      if (!TABLES.contains(table) || slot < 0 || slot > 2)
        throw new IllegalArgumentException("Unknown state part");
    }
  }

  final Map<Key, byte[]> rows = new HashMap<>();

  @FunctionalInterface
  interface Encoder {
    void write(DataOutputStream out) throws IOException;
  }

  static void write(
      StateParts parts, String table, int slot, DataOutputStream fallback, Encoder encode)
      throws IOException {
    if (parts == null) {
      encode.write(fallback);
      return;
    }
    var bytes = new ByteArrayOutputStream();
    try (var target = new DataOutputStream(bytes)) {
      encode.write(target);
    }
    if (parts.rows.put(new Key(table, slot), bytes.toByteArray()) != null)
      throw new IOException("Duplicate state part");
  }

  static DataInputStream read(StateParts parts, String table, int slot, DataInputStream inline)
      throws IOException {
    if (parts == null) return inline;
    byte[] bytes = parts.rows.get(new Key(table, slot));
    if (bytes == null) throw new IOException("Missing " + table + " head slot " + slot);
    return new DataInputStream(new ByteArrayInputStream(bytes));
  }

  static void consumed(StateParts parts, DataInputStream in) throws IOException {
    if (parts != null && in.available() != 0) throw new IOException("Trailing state subrecord");
  }

  long size() {
    long n = 0;
    for (byte[] data : rows.values()) n += data.length;
    return n;
  }
}
