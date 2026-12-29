package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import java.io.*;
import java.util.*;

/**
 * Persisted core identity, monotonic revisions, three independent waves, exact bed provenance and
 * one book.
 */
final class CoreState {
  enum Origin {
    WORLDGEN,
    ENROLLED,
    ECO,
    HARVEST_VOID,
    PLAYER,
    UNKNOWN
  }

  enum Ring {
    OUTER,
    MIDDLE,
    INNER
  }

  static final class Bed {
    String role, initialBiome, state, slate, original;
    Origin origin;
    int cost;
    long revision, ashSince = -1;
    boolean ash, clear;

    Bed(String role, String biome, String state, Origin origin, boolean clear) {
      this.role = role;
      this.initialBiome = biome;
      this.state = state;
      this.original = state;
      this.origin = origin;
      this.clear = clear;
      this.slate = "open";
    }

    void write(DataOutput out) throws IOException {
      out.writeUTF(role);
      out.writeUTF(initialBiome);
      out.writeUTF(state);
      out.writeUTF(original);
      out.writeUTF(slate);
      out.writeByte(origin.ordinal());
      out.writeInt(cost);
      out.writeLong(revision);
      out.writeLong(ashSince);
      out.writeBoolean(ash);
      out.writeBoolean(clear);
    }

    static Bed read(DataInput in) throws IOException {
      String role = in.readUTF(),
          b = in.readUTF(),
          s = in.readUTF(),
          orig = in.readUTF(),
          sl = in.readUTF();
      var bed = new Bed(role, b, s, Origin.values()[in.readUnsignedByte()], false);
      bed.original = orig;
      bed.slate = sl;
      bed.cost = in.readInt();
      bed.revision = in.readLong();
      bed.ashSince = in.readLong();
      bed.ash = in.readBoolean();
      bed.clear = in.readBoolean();
      return bed;
    }
  }

  final UUID id, owner;
  final long root, birth;
  long speedRemainder, effectiveEpoch;

  // CPU dispatch delay is not a world event. Only earned logical ticks age this coordinate.
  void externalEvent(long at) {
    effectiveEpoch = Math.max(effectiveEpoch, at);
  }

  void earn(int rate) {
    if (rate <= 0) return;
    effectiveEpoch++;
    speedRemainder += rate;
    clock100 += speedRemainder / 100;
    speedRemainder %= 100;
    grant(effectiveEpoch);
  }

  long prospectiveArrival(int distance) {
    long earned = arrival(distance);
    if (earned != Long.MAX_VALUE) return earned;
    int rate = tempo();
    if (rate <= 0) return Long.MAX_VALUE;
    long need = ((distance + 9L) / 10) * 20000L - (clock100 * 100L + speedRemainder);
    long ticks = Math.max(0, (need + rate - 1) / rate);
    return effectiveEpoch > Long.MAX_VALUE - ticks ? Long.MAX_VALUE : effectiveEpoch + ticks;
  }

  int distanceByEpoch(long t) {
    if (t < birth) return -1;
    if (t >= effectiveEpoch) {
      long delta = Math.min(1_000_000_000L, t - effectiveEpoch);
      long raw = clock100 * 100L + speedRemainder + delta * tempo();
      return (int) Math.min(Integer.MAX_VALUE - 18L, Math.max(0, raw / 20000) * 10);
    }
    int lo = 0, hi = grants.size() - 1, band = 0;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      Span span = grants.get(mid);
      if (span.at > t) hi = mid - 1;
      else {
        band =
            span.every == 0
                ? span.last
                : span.first
                    + (int) Math.min((long) span.last - span.first, (t - span.at) / span.every);
        lo = mid + 1;
      }
    }
    return (int) Math.min(Integer.MAX_VALUE - 18L, 10L * band);
  }

  long rev = 1, climateRev = 1, sealRev = 1, loadedTick, clock100, frontierCommits, seq = 1;
  boolean retired;
  String pool = "meadow", key = "";
  final Map<String, Long> cursors = new HashMap<>();
  final Wave[] rings = new Wave[3];
  Closure closure;
  Closure.Aperture probe;
  final LongOpenHashSet testedHoles = new LongOpenHashSet();
  Long2ObjectLinkedOpenHashMap<Bed> beds = new Long2ObjectLinkedOpenHashMap<>();
  final Long2ObjectOpenHashMap<String> stones = new Long2ObjectOpenHashMap<>();
  final ClaimSet claims = new ClaimSet();
  final LongOpenHashSet protectedEdits = new LongOpenHashSet();
  final Long2IntOpenHashMap leaks = new Long2IntOpenHashMap();
  final LongOpenHashSet candidates = new LongOpenHashSet();

  record Meter(String sample, long seen, long units) {}

  final Map<UUID, Meter> meters = new HashMap<>();
  long lastObserved = -1, lastClockSample;

  /** Run-length encoded authorization epochs, indexed by an outer 10-distance band. */
  record Span(int first, int last, long at, long every) {}

  final ArrayList<Span> grants = new ArrayList<>();

  void grant(long now) {
    int max = limit(0) / 10;
    if (grants.isEmpty()) grants.add(new Span(0, 0, birth, 0));
    Span prev = grants.getLast();
    int n = prev.last + 1;
    for (; n <= max; n++) {
      long step = now - (prev.at + (prev.last - prev.first) * prev.every);
      if (prev.first == prev.last || step == prev.every) {
        prev = new Span(prev.first, n, prev.at, step);
        grants.set(grants.size() - 1, prev);
      } else {
        prev = new Span(n, n, now, 0);
        grants.add(prev);
      }
    }
  }

  long arrival(int d) {
    int at = (int) ((d + 9L) / 10);
    if (grants.isEmpty()) return d == 0 ? birth : Long.MAX_VALUE;
    int lo = 0, hi = grants.size() - 1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      var g = grants.get(mid);
      if (at < g.first) hi = mid - 1;
      else if (at > g.last) lo = mid + 1;
      else return g.at + (at - g.first) * g.every;
    }
    return Long.MAX_VALUE;
  }

  BiosphereApi.Slot keySlot = BiosphereApi.Slot.empty(), outputSlot = BiosphereApi.Slot.empty();
  net.minecraft.world.item.ItemStack lastKey, lastOutput;

  static void large(DataOutput out, String value) throws IOException {
    byte[] data = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    if (data.length > 2_000_000) throw new IOException("oversized component data");
    out.writeInt(data.length);
    out.write(data);
  }

  static String large(DataInput in) throws IOException {
    int n = Wave.bound(in.readInt(), 2_000_000);
    byte[] bytes = new byte[n];
    in.readFully(bytes);
    return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
  }

  private static void slot(DataOutput out, BiosphereApi.Slot s) throws IOException {
    out.writeUTF(s.item());
    out.writeInt(s.count());
    large(out, s.stackJson());
  }

  private static BiosphereApi.Slot slot(DataInput in) throws IOException {
    return new BiosphereApi.Slot(in.readUTF(), Wave.bound(in.readInt(), 9999), large(in));
  }

  Book book = new Book();
  String reason = "SPROUTING";

  CoreState(UUID id, UUID owner, long root, long birth) {
    this.id = id;
    this.owner = owner;
    this.root = root;
    this.birth = birth;
    this.effectiveEpoch = birth;
    restart();
  }

  void restart() {
    for (int i = 0; i < 3; i++) rings[i] = new Wave(root);
    closure = new Closure(root);
    probe = null;
    testedHoles.clear();
    leaks.clear();
    seq++;
  }

  int limit(int ring) {
    long t = clock100 / 100;
    long delay = ring * 10L;
    if (t < delay) return -1;
    return (int) Math.min(Integer.MAX_VALUE - 18, (t - delay) / (ring == 2 ? 5 : 2) * 10);
  }

  int lux() {
    return stones.isEmpty()
        ? 0
        : (int) Math.min(3, stones.values().stream().filter("LUX"::equals).count());
  }

  boolean ward() {
    return stones.containsValue("WARD");
  }

  int tempo() {
    if (stones.isEmpty()) return 10000;
    if (stones.containsValue("FROZEN")) return 0;
    return (100 + 15 * lux()) * (stones.containsValue("SLOW") ? 35 : 100);
  }

  interface SavePages {
    void stage(int ring, long section, long stamp, byte[] contents);
  }

  byte[] encode() throws IOException {
    return encode(null);
  }

  byte[] encode(SavePages target) throws IOException {
    return encode(target, null);
  }

  byte[] encode(SavePages target, StateParts parts) throws IOException {
    var bytes = new ByteArrayOutputStream();
    try (var o = new DataOutputStream(bytes)) {
      o.writeInt(0x454e4707);
      o.writeBoolean(parts != null);
      uuid(o, id);
      uuid(o, owner);
      o.writeLong(root);
      o.writeLong(birth);
      o.writeLong(rev);
      o.writeLong(climateRev);
      o.writeLong(sealRev);
      o.writeLong(loadedTick);
      o.writeLong(clock100);
      o.writeLong(speedRemainder);
      o.writeLong(effectiveEpoch);
      o.writeLong(frontierCommits);
      o.writeLong(seq);
      o.writeBoolean(retired);
      o.writeUTF(pool);
      o.writeUTF(key);
      o.writeInt(cursors.size());
      for (var e : cursors.entrySet()) {
        o.writeUTF(e.getKey());
        o.writeLong(e.getValue());
      }
      StateParts.write(
          parts,
          "habitat_bed",
          0,
          o,
          part -> {
            part.writeInt(beds.size());
            for (var e : beds.long2ObjectEntrySet()) {
              part.writeLong(e.getLongKey());
              e.getValue().write(part);
            }
          });
      o.writeInt(stones.size());
      for (var e : stones.long2ObjectEntrySet()) {
        o.writeLong(e.getLongKey());
        o.writeUTF(e.getValue());
      }
      claims.write(
          o, target == null ? null : (sec, stamp, data) -> target.stage(3, sec, stamp, data));
      o.writeInt(protectedEdits.size());
      for (long v : protectedEdits) o.writeLong(v);
      o.writeInt(grants.size());
      for (var g : grants) {
        o.writeInt(g.first);
        o.writeInt(g.last);
        o.writeLong(g.at);
        o.writeLong(g.every);
      }
      o.writeLong(lastClockSample);
      o.writeLong(lastObserved);
      slot(o, keySlot);
      slot(o, outputSlot);
      o.writeInt(meters.size());
      for (var e : meters.entrySet()) {
        uuid(o, e.getKey());
        large(o, e.getValue().sample);
        o.writeLong(e.getValue().seen);
        o.writeLong(e.getValue().units);
      }
      StateParts.write(parts, "book", 0, o, book::write);
      for (int i = 0; i < rings.length; i++) {
        final int band = i;
        rings[i].write(
            o,
            target == null
                ? null
                : (sec, stamp, contents) -> target.stage(band, sec, stamp, contents),
            parts,
            i);
      }
    }
    return bytes.toByteArray();
  }

  static CoreState decode(byte[] bytes) throws IOException {
    return decode(bytes, null);
  }

  static CoreState decode(byte[] bytes, StateParts parts) throws IOException {
    try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
      int schema = in.readInt();
      if (schema != 0x454e4706 && schema != 0x454e4707)
        throw new IOException("Unknown core state schema");
      boolean split = in.readBoolean();
      if (split != (parts != null)) throw new IOException("Incomplete or mismatched head parts");
      var c = new CoreState(uuid(in), uuid(in), in.readLong(), in.readLong());
      c.rev = in.readLong();
      c.climateRev = in.readLong();
      c.sealRev = in.readLong();
      c.loadedTick = in.readLong();
      c.clock100 = in.readLong();
      c.speedRemainder = in.readLong();
      if (schema == 0x454e4707) {
        c.effectiveEpoch = in.readLong();
        if (c.effectiveEpoch < c.birth) throw new IOException("invalid effective epoch");
      }
      c.frontierCommits = in.readLong();
      c.seq = in.readLong();
      c.retired = in.readBoolean();
      c.pool = in.readUTF();
      c.key = in.readUTF();
      int deck = Wave.bound(in.readInt(), 1 << 15);
      for (int i = 0; i < deck; i++) c.cursors.put(in.readUTF(), in.readLong());
      var bedStream = StateParts.read(parts, "habitat_bed", 0, in);
      int n = Wave.bound(bedStream.readInt(), 2_000_000);
      for (int i = 0; i < n; i++) c.beds.put(bedStream.readLong(), Bed.read(bedStream));
      StateParts.consumed(parts, bedStream);
      n = Wave.bound(in.readInt(), 1 << 18);
      for (int i = 0; i < n; i++) c.stones.put(in.readLong(), in.readUTF());
      c.claims.read(in);
      n = Wave.bound(in.readInt(), 8_000_000);
      for (int j = 0; j < n; j++) c.protectedEdits.add(in.readLong());
      n = Wave.bound(in.readInt(), 2_000_000);
      int last = -1;
      for (int j = 0; j < n; j++) {
        var g = new Span(in.readInt(), in.readInt(), in.readLong(), in.readLong());
        if (g.first != last + 1 || g.last < g.first || g.every < 0)
          throw new IOException("invalid effective epoch span");
        c.grants.add(g);
        last = g.last;
      }
      if (schema == 0x454e4706 && !c.grants.isEmpty()) {
        var g = c.grants.getLast();
        c.effectiveEpoch = Math.max(c.birth, g.at + (g.last - g.first) * g.every);
      }
      c.lastClockSample = in.readLong();
      c.lastObserved = in.readLong();
      c.keySlot = slot(in);
      c.outputSlot = slot(in);
      n = Wave.bound(in.readInt(), 1 << 20);
      for (int k = 0; k < n; k++)
        c.meters.put(uuid(in), new Meter(large(in), in.readLong(), in.readLong()));
      var bi = StateParts.read(parts, "book", 0, in);
      c.book = Book.read(bi);
      StateParts.consumed(parts, bi);
      for (int i = 0; i < 3; i++) c.rings[i] = Wave.read(in, parts, i);
      if (in.available() != 0) throw new IOException("Trailing core data");
      return c;
    }
  }

  static void uuid(DataOutput o, UUID id) throws IOException {
    o.writeLong(id.getMostSignificantBits());
    o.writeLong(id.getLeastSignificantBits());
  }

  static UUID uuid(DataInput in) throws IOException {
    return new UUID(in.readLong(), in.readLong());
  }
}
