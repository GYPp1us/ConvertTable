package com.conval.converttable.biosphere.engine;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One dimension, one disk writer. PREPARED and world-save ACK are separate commits. A surviving
 * PREPARED operation is never blindly redelivered after a crash.
 */
final class Journal implements AutoCloseable {
  record Action(String id, String fingerprint, String state, String result) {}

  record Initial(
      UUID world,
      Map<UUID, byte[]> cores,
      Map<String, Action> operations,
      Map<UUID, StateParts> parts) {}

  record Column(long key, UUID owner, long bedY, long period, String habitat, long revision) {}

  final ExecutorService writer =
      Executors.newSingleThreadExecutor(
          r -> {
            var t = new Thread(r, "Snowline ledger");
            t.setDaemon(true);
            return t;
          });
  final CompletableFuture<Initial> initial;
  private Connection db;
  final AtomicLong queuedBytes = new AtomicLong();
  volatile Throwable fault;
  static final long MAX_QUEUE = 8L * 1024 * 1024;

  Journal(Path root, String dimension) {
    initial = task(0, () -> open(root, dimension));
  }

  private Initial open(Path root, String dimension) throws Exception {
    Files.createDirectories(root);
    Path idFile = root.resolve("world.id");
    UUID world;
    synchronized (Journal.class) {
      if (Files.notExists(idFile))
        Files.writeString(
            idFile,
            UUID.randomUUID().toString(),
            StandardCharsets.US_ASCII,
            StandardOpenOption.CREATE_NEW);
      world = UUID.fromString(Files.readString(idFile).trim());
    }
    Path d = root.resolve(dimension.replace(':', '_').replace('/', '_') + ".sqlite");
    Class.forName("org.sqlite.JDBC");
    db = DriverManager.getConnection("jdbc:sqlite:" + d.toAbsolutePath());
    try (var s = db.createStatement()) {
      s.execute("PRAGMA journal_mode=WAL");
      s.execute("PRAGMA synchronous=FULL");
      s.execute("PRAGMA busy_timeout=3000");
      try (var r = s.executeQuery("PRAGMA user_version")) {
        if (r.next() && r.getInt(1) > 1)
          throw new IOException("Unsupported biosphere ledger schema");
      }
      s.execute(
          "CREATE TABLE IF NOT EXISTS meta(world TEXT NOT NULL,dimension TEXT NOT NULL, generation"
              + " INTEGER NOT NULL, PRIMARY KEY(world,dimension))");
      s.execute(
          "CREATE TABLE IF NOT EXISTS core(id TEXT PRIMARY KEY, payload BLOB NOT NULL, size INTEGER"
              + " NOT NULL, crc INTEGER NOT NULL)");
      s.execute(
          "CREATE TABLE IF NOT EXISTS operation(id TEXT PRIMARY KEY, fingerprint TEXT NOT NULL,"
              + " stage TEXT NOT NULL, result TEXT NOT NULL)");
      s.execute(
          "CREATE TABLE IF NOT EXISTS page(core TEXT NOT NULL,ring INTEGER NOT NULL,revision"
              + " INTEGER NOT NULL,section INTEGER NOT NULL,stamp INTEGER NOT NULL,payload BLOB NOT"
              + " NULL,size INTEGER NOT NULL,crc INTEGER NOT NULL,PRIMARY"
              + " KEY(core,ring,revision,section,stamp))");
      s.execute(
          "CREATE TABLE IF NOT EXISTS provenance(chunk INTEGER NOT NULL,pos INTEGER PRIMARY"
              + " KEY,role TEXT NOT NULL,biome TEXT NOT NULL,block TEXT NOT NULL)");
      s.execute("CREATE INDEX IF NOT EXISTS witness_chunk ON provenance(chunk)");
      try (var cols = s.executeQuery("PRAGMA table_info(page)")) {
        boolean stamped = false;
        while (cols.next()) stamped |= cols.getString("name").equals("stamp");
        if (!stamped)
          throw new IOException(
              "Unversioned development page table; preserve and migrate the whole world offline");
      }
      s.execute("PRAGMA user_version=1");
      try (var r = s.executeQuery("PRAGMA quick_check")) {
        if (!r.next() || !r.getString(1).equals("ok"))
          throw new IOException("Biosphere journal integrity check failed");
      }
      try (var p =
          db.prepareStatement(
              "INSERT INTO meta SELECT ?,?,0 WHERE NOT EXISTS (SELECT 1 FROM meta)")) {
        p.setString(1, world.toString());
        p.setString(2, dimension);
        p.executeUpdate();
      }
      s.execute(
          "CREATE INDEX IF NOT EXISTS pending_operation ON operation(stage) WHERE stage<>'ACK'");
      try (var r = s.executeQuery("SELECT world,dimension FROM meta")) {
        if (!r.next()
            || !world.toString().equals(r.getString(1))
            || !dimension.equals(r.getString(2))) throw new IOException("World/ledger mismatch");
      }
    }
    try (var stmt = db.createStatement()) {
      for (String table : StateParts.TABLES)
        stmt.execute(
            "CREATE TABLE IF NOT EXISTS "
                + table
                + "(core TEXT NOT NULL,slot INTEGER NOT NULL,payload BLOB NOT NULL,size INTEGER NOT"
                + " NULL,crc INTEGER NOT NULL,PRIMARY KEY(core,slot))");
      stmt.execute(
          "CREATE TABLE IF NOT EXISTS column(xz INTEGER PRIMARY KEY,owner TEXT NOT NULL,bed_y"
              + " INTEGER NOT NULL,last_period INTEGER NOT NULL,habitat TEXT NOT NULL,seal_revision"
              + " INTEGER NOT NULL)");
    }
    var parts = new HashMap<UUID, StateParts>();
    for (String table : StateParts.TABLES) {
      try (var st = db.createStatement();
          var row = st.executeQuery("SELECT core,slot,payload,size,crc FROM " + table)) {
        while (row.next()) {
          byte[] data = row.getBytes(3);
          if (data.length != row.getInt(4) || Wave.crc(data) != row.getLong(5))
            throw new IOException("Corrupt " + table + " state");
          var id = UUID.fromString(row.getString(1));
          var key = new StateParts.Key(table, row.getInt(2));
          if (parts.computeIfAbsent(id, k -> new StateParts()).rows.put(key, data) != null)
            throw new IOException("Duplicate stable state row");
        }
      }
    }
    var cores = new HashMap<UUID, byte[]>();
    var ops = new HashMap<String, Action>();
    try (var s = db.createStatement();
        var r = s.executeQuery("SELECT id,payload,size,crc FROM core")) {
      while (r.next()) {
        byte[] data = r.getBytes(2);
        if (data.length != r.getInt(3) || Wave.crc(data) != r.getLong(4))
          throw new IOException("Corrupt biosphere record " + r.getString(1));
        cores.put(UUID.fromString(r.getString(1)), data);
      }
    }
    try (var s = db.createStatement();
        var r =
            s.executeQuery(
                "SELECT id,fingerprint,stage,result FROM operation WHERE stage<>'ACK'")) {
      while (r.next())
        ops.put(
            r.getString(1),
            new Action(r.getString(1), r.getString(2), r.getString(3), r.getString(4)));
    }
    if (!cores.keySet().containsAll(parts.keySet()))
      throw new IOException("Orphaned current head roles");
    return new Initial(world, Map.copyOf(cores), Map.copyOf(ops), Map.copyOf(parts));
  }

  private <T> CompletableFuture<T> task(long bytes, Callable<T> work) {
    queuedBytes.addAndGet(bytes);
    return CompletableFuture.supplyAsync(
        () -> {
          try {
            if (fault != null) throw new IOException("Biosphere circuit is open", fault);
            return work.call();
          } catch (Exception e) {
            fault = e;
            com.example.converttable.ConvertTable.LOGGER.error(
                "Biosphere ledger halted; world writes suspended", e);
            throw new CompletionException(e);
          } finally {
            queuedBytes.addAndGet(-bytes);
          }
        },
        writer);
  }

  CompletableFuture<Action> prepare(String id, String fp) {
    return task(
        128 + fp.length() * 2L,
        () -> {
          try (var p =
              db.prepareStatement("INSERT OR IGNORE INTO operation VALUES(?,?,'PREPARED','')")) {
            p.setString(1, id);
            p.setString(2, fp);
            p.executeUpdate();
          }
          try (var p =
              db.prepareStatement("SELECT fingerprint,stage,result FROM operation WHERE id=?")) {
            p.setString(1, id);
            try (var r = p.executeQuery()) {
              if (!r.next()) throw new IOException("Missing prepared operation");
              return new Action(id, r.getString(1), r.getString(2), r.getString(3));
            }
          }
        });
  }

  CompletableFuture<Void> checkpoint(
      Map<UUID, byte[]> immutable, Map<String, String> applied, boolean worldFence) {
    return checkpoint(immutable, applied, worldFence, Map.of(), null);
  }

  CompletableFuture<Void> checkpoint(
      Map<UUID, byte[]> immutable,
      Map<String, String> applied,
      boolean worldFence,
      Map<UUID, StateParts> parts,
      List<Column> columns) {
    long size =
        immutable.values().stream().mapToLong(a -> a.length).sum()
            + parts.values().stream().mapToLong(StateParts::size).sum()
            + (columns == null ? 0 : columns.size() * 88L);
    return task(
        size,
        () -> {
          db.setAutoCommit(false);
          try {
            try (var p =
                db.prepareStatement(
                    "INSERT INTO core VALUES(?,?,?,?) ON CONFLICT(id) DO UPDATE SET"
                        + " payload=excluded.payload,size=excluded.size,crc=excluded.crc")) {
              for (var e : immutable.entrySet()) {
                p.setString(1, e.getKey().toString());
                p.setBytes(2, e.getValue());
                p.setInt(3, e.getValue().length);
                p.setLong(4, Wave.crc(e.getValue()));
                p.addBatch();
              }
              p.executeBatch();
            }
            for (String table : StateParts.TABLES)
              try (var p =
                  db.prepareStatement("INSERT OR REPLACE INTO " + table + " VALUES(?,?,?,?,?)")) {
                for (var owner : parts.entrySet())
                  for (var part : owner.getValue().rows.entrySet())
                    if (table.equals(part.getKey().table())) {
                      byte[] v = part.getValue();
                      p.setString(1, owner.getKey().toString());
                      p.setInt(2, part.getKey().slot());
                      p.setBytes(3, v);
                      p.setInt(4, v.length);
                      p.setLong(5, Wave.crc(v));
                      p.addBatch();
                    }
                p.executeBatch();
              }
            if (columns != null) {
              try (var clear = db.createStatement()) {
                clear.executeUpdate("DELETE FROM column");
              }
              try (var p = db.prepareStatement("INSERT INTO column VALUES(?,?,?,?,?,?)")) {
                for (var c : columns) {
                  p.setLong(1, c.key);
                  p.setString(2, c.owner.toString());
                  p.setLong(3, c.bedY);
                  p.setLong(4, c.period);
                  p.setString(5, c.habitat);
                  p.setLong(6, c.revision);
                  p.addBatch();
                }
                p.executeBatch();
              }
            }
            try (var p =
                db.prepareStatement(
                    "UPDATE operation SET stage=?,result=? WHERE id=? AND stage<>'ACK'")) {
              for (var e : applied.entrySet()) {
                p.setString(1, worldFence ? "ACK" : "APPLIED");
                p.setString(2, e.getValue());
                p.setString(3, e.getKey());
                p.addBatch();
              }
              p.executeBatch();
            }
            try (var s = db.createStatement()) {
              s.executeUpdate("UPDATE meta SET generation=generation+1");
            }
            db.commit();
            return null;
          } catch (Exception e) {
            db.rollback();
            throw e;
          } finally {
            db.setAutoCommit(true);
          }
        });
  }

  record Source(long pos, String role, String biome, String block) {}

  CompletableFuture<List<Source>> witnesses(long chunk) {
    return task(
        0,
        () -> {
          var ret = new ArrayList<Source>();
          try (var p =
              db.prepareStatement("SELECT pos,role,biome,block FROM provenance WHERE chunk=?")) {
            p.setLong(1, chunk);
            try (var r = p.executeQuery()) {
              while (r.next())
                ret.add(new Source(r.getLong(1), r.getString(2), r.getString(3), r.getString(4)));
            }
          }
          return List.copyOf(ret);
        });
  }

  void newWitness(long chunk, List<Source> rows) {
    if (rows.isEmpty()) return;
    var copy = List.copyOf(rows);
    task(
        copy.size() * 180L,
        () -> {
          try (var p = db.prepareStatement("INSERT OR IGNORE INTO provenance VALUES(?,?,?,?,?)")) {
            for (var r : copy) {
              p.setLong(1, chunk);
              p.setLong(2, r.pos);
              p.setString(3, r.role);
              p.setString(4, r.biome);
              p.setString(5, r.block);
              p.addBatch();
            }
            p.executeBatch();
          }
          return null;
        });
  }

  void invalidateWitness(long[] keys) {
    if (keys.length == 0) return;
    task(
        keys.length * 8L,
        () -> {
          try (var p = db.prepareStatement("DELETE FROM provenance WHERE pos=?")) {
            for (var k : keys) {
              p.setLong(1, k);
              p.addBatch();
            }
            p.executeBatch();
          }
          return null;
        });
  }

  record DiskPage(UUID core, int ring, long revision, long section, long stamp, byte[] bytes) {}

  CompletableFuture<Void> storePages(List<DiskPage> rows) {
    var immutable = List.copyOf(rows);
    long bytes = 0;
    for (var r : immutable) bytes += r.bytes.length;
    return task(
        bytes,
        () -> {
          db.setAutoCommit(false);
          try (var p = db.prepareStatement("INSERT OR REPLACE INTO page VALUES(?,?,?,?,?,?,?,?)")) {
            for (var r : immutable) {
              p.setString(1, r.core.toString());
              p.setInt(2, r.ring);
              p.setLong(3, r.revision);
              p.setLong(4, r.section);
              p.setLong(5, r.stamp);
              p.setBytes(6, r.bytes);
              p.setInt(7, r.bytes.length);
              p.setLong(8, Wave.crc(r.bytes));
              p.addBatch();
            }
            p.executeBatch();
            db.commit();
            return null;
          } catch (Exception fail) {
            db.rollback();
            throw fail;
          } finally {
            db.setAutoCommit(true);
          }
        });
  }

  CompletableFuture<Void> barrier() {
    return task(0, () -> null);
  }

  Wave.Pager pager(UUID id, int ring, long rev) {
    return new Wave.Pager() {
      public CompletableFuture<Void> put(long section, long stamp, byte[] bytes) {
        return storePages(List.of(new DiskPage(id, ring, rev, section, stamp, bytes)));
      }

      public CompletableFuture<byte[]> get(long section, long stamp) {
        return task(
            0,
            () -> {
              try (var p =
                  db.prepareStatement(
                      "SELECT payload,size,crc FROM page WHERE core=? AND ring=? AND revision=? AND"
                          + " section=? AND stamp=?")) {
                p.setString(1, id.toString());
                p.setInt(2, ring);
                p.setLong(3, rev);
                p.setLong(4, section);
                p.setLong(5, stamp);
                try (var r = p.executeQuery()) {
                  if (!r.next())
                    throw new IOException("Missing biosphere page " + section + "/" + stamp);
                  var bytes = r.getBytes(1);
                  if (bytes.length != r.getInt(2) || Wave.crc(bytes) != r.getLong(3))
                    throw new IOException("Biosphere page CRC/length: " + section + "/" + stamp);
                  return bytes;
                }
              }
            });
      }
    };
  }

  CompletableFuture<Optional<Column>> column(long key) {
    return task(
        0,
        () -> {
          try (var p =
              db.prepareStatement(
                  "SELECT owner,bed_y,last_period,habitat,seal_revision FROM column WHERE xz=?")) {
            p.setLong(1, key);
            try (var r = p.executeQuery()) {
              return r.next()
                  ? Optional.of(
                      new Column(
                          key,
                          UUID.fromString(r.getString(1)),
                          r.getLong(2),
                          r.getLong(3),
                          r.getString(4),
                          r.getLong(5)))
                  : Optional.empty();
            }
          }
        });
  }

  CompletableFuture<Void> backup(Path target) {
    return task(
        0,
        () -> {
          if (Files.exists(target)) throw new IOException("Backup target already exists");
          try (var st = db.createStatement()) {
            st.execute(
                "VACUUM INTO '" + target.toAbsolutePath().toString().replace("'", "''") + "'");
          }
          return null;
        });
  }

  public void close() {
    try {
      writer
          .submit(
              () -> {
                if (db != null) db.close();
                return null;
              })
          .get();
    } catch (Exception e) {
      throw new IllegalStateException("Cannot close biosphere ledger", e);
    } finally {
      writer.shutdown();
    }
  }
}
