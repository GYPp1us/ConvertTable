package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/**
 * Observer-scoped wireframe, never a map of the entire world. Data is pulled on the server thread
 * and can ride the caller's existing, session-gated observation packet. Sends no packets itself.
 */
public final class SurveyContours {
  public static final int SIDE = 16, PER_RING = 192, MAX_SEGMENTS = 3 * PER_RING;
  // Version, state, UUID, tick/revision/commits, block position, five masks, unsigned short count.
  public static final int WIRE_HEADER = 57, MAX_BYTES = WIRE_HEADER + 3 * MAX_SEGMENTS;
  public static final int MIN_POLL_TICKS = 8, REFRESH_TICKS = 28;
  static final int MAX_JOBS = 12, MAX_READERS = 64, WATCH_TICKS = 48, MAX_AGE = 140;
  static final int ROWS_PER_TICK = 160, QUANTUM = 8;
  static final long NANOS_PER_TICK = 650_000L;

  private SurveyContours() {}

  public enum State {
    PENDING,
    NO_DATA,
    BUSY,
    READY
  }

  public record Segment(int ring, BlockPos start, BlockPos end) {
    public Segment {
      if (ring < 0 || ring > 2) throw new IllegalArgumentException("Invalid ring");
      start = start.immutable();
      end = end.immutable();
    }
  }

  public record Frame(
      State state,
      UUID core,
      long sampledTick,
      long sealRevision,
      long frontierCommits,
      BlockPos origin,
      int noDataMask,
      int unloadedMask,
      int coldMask,
      int clippedMask,
      int windowMask,
      int unobservedMask,
      List<Segment> segments) {
    public Frame(
        State state,
        UUID core,
        long sampledTick,
        long sealRevision,
        long frontierCommits,
        BlockPos origin,
        int noData,
        int unloaded,
        int cold,
        int clipped,
        int window,
        List<Segment> segments) {
      this(
          state,
          core,
          sampledTick,
          sealRevision,
          frontierCommits,
          origin,
          noData,
          unloaded,
          cold,
          clipped,
          window,
          0,
          segments);
    }

    public Frame {
      Objects.requireNonNull(core);
      Objects.requireNonNull(state);
      origin = origin.immutable();
      segments = List.copyOf(segments);
      if (((noDataMask | unloadedMask | coldMask | clippedMask | windowMask | unobservedMask) & ~7)
              != 0
          || segments.size() > MAX_SEGMENTS
          || state != State.READY && !segments.isEmpty())
        throw new IllegalArgumentException("Invalid contour header");
    }

    public int byteSize() {
      return WIRE_HEADER + 3 * segments.size();
    }
  }

  public static final StreamCodec<FriendlyByteBuf, Frame> CODEC =
      new StreamCodec<>() {
        @Override
        public void encode(FriendlyByteBuf b, Frame f) {
          b.writeByte(1);
          b.writeByte(f.state.ordinal());
          b.writeUUID(f.core);
          b.writeLong(f.sampledTick);
          b.writeLong(f.sealRevision);
          b.writeLong(f.frontierCommits);
          b.writeBlockPos(f.origin);
          b.writeByte(f.noDataMask);
          b.writeByte(f.unloadedMask);
          b.writeByte(f.coldMask | f.unobservedMask << 3);
          b.writeByte(f.clippedMask);
          b.writeByte(f.windowMask);
          b.writeShort(f.segments.size());
          for (var segment : f.segments) b.writeMedium(pack(f.origin, segment));
        }

        @Override
        public Frame decode(FriendlyByteBuf b) {
          if (b.readUnsignedByte() != 1)
            throw new IllegalArgumentException("Unknown contour encoding");
          int state = b.readUnsignedByte();
          if (state >= State.values().length)
            throw new IllegalArgumentException("Invalid contour state");
          var id = b.readUUID();
          long tick = b.readLong(), gen = b.readLong(), commits = b.readLong();
          var from = b.readBlockPos();
          int absent = b.readUnsignedByte(),
              unloaded = b.readUnsignedByte(),
              cold = b.readUnsignedByte(),
              clipped = b.readUnsignedByte(),
              window = b.readUnsignedByte(),
              n = b.readUnsignedShort();
          if (n > MAX_SEGMENTS
              || state != State.READY.ordinal() && n != 0
              || b.readableBytes() < n * 3)
            throw new IllegalArgumentException("Invalid contour count");
          var list = new ArrayList<Segment>(n);
          for (int i = 0; i < n; i++) list.add(unpack(from, b.readUnsignedMedium()));
          return new Frame(
              State.values()[state],
              id,
              tick,
              gen,
              commits,
              from,
              absent,
              unloaded,
              cold & 7,
              clipped,
              window,
              cold >>> 3,
              list);
        }
      };

  private static int pack(BlockPos o, Segment s) {
    int x = s.start.getX() - o.getX(), y = s.start.getY() - o.getY(), z = s.start.getZ() - o.getZ();
    int dx = s.end.getX() - s.start.getX(),
        dy = s.end.getY() - s.start.getY(),
        dz = s.end.getZ() - s.start.getZ();
    if (dx < 0
        || dy < 0
        || dz < 0
        || (dx > 0 ? 1 : 0) + (dy > 0 ? 1 : 0) + (dz > 0 ? 1 : 0) != 1
        || x < 0
        || y < 0
        || z < 0
        || x > SIDE
        || y > SIDE
        || z > SIDE
        || dx > SIDE - x
        || dy > SIDE - y
        || dz > SIDE - z) throw new IllegalArgumentException("Contour segment outside the sample");
    int axis = dx != 0 ? 0 : dy != 0 ? 1 : 2, length = dx + dy + dz;
    return compact(s.ring, x, y, z, axis, length);
  }

  static int compact(int ring, int x, int y, int z, int axis, int length) {
    return x | (y << 5) | (z << 10) | (axis << 15) | ((length - 1) << 17) | (ring << 21);
  }

  static Segment unpack(BlockPos o, int raw) {
    int x = raw & 31,
        y = raw >> 5 & 31,
        z = raw >> 10 & 31,
        axis = raw >> 15 & 3,
        len = 1 + (raw >> 17 & 15),
        ring = raw >>> 21;
    int dx = axis == 0 ? len : 0, dy = axis == 1 ? len : 0, dz = axis == 2 ? len : 0;
    if (ring > 2 || axis == 3 || x + dx > SIDE || y + dy > SIDE || z + dz > SIDE)
      throw new IllegalArgumentException("Invalid compact contour segment");
    var a = o.offset(x, y, z);
    return new Segment(ring, a, a.offset(dx, dy, dz));
  }

  private record Key(ServerLevel level, UUID core, BlockPos origin) {}

  private record Watch(ServerPlayer reader, Key key, long at) {}

  private static final class Job {
    final Key key;
    long generation, completed = Long.MIN_VALUE;
    int loaded;
    long lastGuardTick = Long.MIN_VALUE;
    boolean wanted, queued;
    Frame result;
    ContourSlice work;

    Job(Key key) {
      this.key = key;
    }
  }

  static final class Desk {
    final Map<Key, Job> jobs = new LinkedHashMap<>();
    final ArrayDeque<Job> queue = new ArrayDeque<>();
    final Map<UUID, Watch> watchers = new HashMap<>();
    long samples, rows, tickCost;

    void enqueue(Job job) {
      if (!job.queued) {
        queue.addLast(job);
        job.queued = true;
      }
    }

    void forget(Job job) {
      jobs.remove(job.key);
      if (job.queued) queue.remove(job);
    }
  }

  private static final Map<MinecraftServer, Desk> desks = new IdentityHashMap<>();

  static void register() {
    ServerTickEvents.END_SERVER_TICK.register(SurveyContours::tick);
    ServerLifecycleEvents.SERVER_STOPPED.register(desks::remove);
  }

  static BlockPos aperture(BlockPos p) {
    return new BlockPos((p.getX() & ~3) - 6, (p.getY() & ~3) - 6, (p.getZ() & ~3) - 6);
  }

  private static boolean held(ServerPlayer p) {
    return p != null
        && !p.isRemoved()
        && p.isAlive()
        && (p.getMainHandItem().is(FrostRegistry.SURVEY)
            || p.getOffhandItem().is(FrostRegistry.SURVEY));
  }

  private static boolean near(ServerPlayer p, CoreState c) {
    return p.distanceToSqr(Vec3.atCenterOf(BlockPos.of(c.root))) <= 96 * 96;
  }

  private static Frame status(
      State state, Key k, long now, long gen, long commits, int absent, int unloaded) {
    return new Frame(
        state, k.core, now, gen, commits, k.origin, absent, unloaded, 0, 0, 0, List.of());
  }

  /**
   * Empty: not entitled to a sample. Nonempty NO_DATA: an authorized observation has no usable
   * sample. PENDING/BUSY: poll later. READY includes sampling tick, independent ring masks and
   * half-open 16-block aperture. Validate lens/session/serial on render and receipt as for all HUD
   * data.
   */
  public static Optional<Frame> query(ServerPlayer holder, UUID selectedCore) {
    if (!held(holder) || selectedCore == null) return Optional.empty();
    var level = holder.level();
    var engine = EngineModule.observed(level);
    long now = level.getGameTime();
    var key = new Key(level, selectedCore, aperture(holder.blockPosition()));
    var core = engine == null ? null : engine.stored(selectedCore);
    if (core == null || core.retired || !near(holder, core)) return Optional.empty();
    if (!engine.observationReady())
      return Optional.of(status(State.NO_DATA, key, now, core.sealRev, core.frontierCommits, 7, 0));
    var root = BlockPos.of(core.root);
    var rootChunk = level.getChunkSource().getChunkNow(root.getX() >> 4, root.getZ() >> 4);
    if (rootChunk == null)
      return Optional.of(status(State.NO_DATA, key, now, core.sealRev, core.frontierCommits, 7, 7));
    if (!rootChunk.getBlockState(root).is(FrostRegistry.CORE))
      return Optional.of(status(State.NO_DATA, key, now, core.sealRev, core.frontierCommits, 7, 0));
    var desk = desks.computeIfAbsent(level.getServer(), s -> new Desk());
    var old = desk.watchers.get(holder.getUUID());
    if ((old == null && desk.watchers.size() >= MAX_READERS)
        || (old != null && now >= old.at && now - old.at < MIN_POLL_TICKS))
      return Optional.of(status(State.BUSY, key, now, core.sealRev, core.frontierCommits, 0, 0));
    desk.watchers.put(holder.getUUID(), new Watch(holder, key, now));
    var job = desk.jobs.get(key);
    if (job == null) {
      if (desk.jobs.size() >= MAX_JOBS)
        return Optional.of(status(State.BUSY, key, now, core.sealRev, core.frontierCommits, 0, 0));
      job = new Job(key);
      desk.jobs.put(key, job);
    }
    int loaded = loadedColumns(key);
    if (job.generation != core.sealRev || job.loaded != loaded) {
      job.result = null;
      job.work = null;
      job.generation = core.sealRev;
      job.loaded = loaded;
    }
    if (job.result == null || now - job.completed >= REFRESH_TICKS) desk.enqueue(job);
    if (job.result != null && now - job.result.sampledTick <= MAX_AGE)
      return Optional.of(job.result);
    return Optional.of(status(State.PENDING, key, now, core.sealRev, core.frontierCommits, 0, 0));
  }

  /**
   * getChunkNow never creates a ticket; do not use getChunk, block entity queries or existing pager
   * helpers here.
   */
  private static int loadedColumns(Key k) {
    int x1 = (k.origin.getX() - 1) >> 4, z1 = (k.origin.getZ() - 1) >> 4;
    int x2 = (k.origin.getX() + SIDE) >> 4, z2 = (k.origin.getZ() + SIDE) >> 4, mask = 0, i = 0;
    for (int z = z1; z <= z2; z++)
      for (int x = x1; x <= x2; x++, i++)
        if (k.level.getChunkSource().getChunkNow(x, z) != null) mask |= 1 << i;
    return mask;
  }

  record WorkMeter(long samples, long rows, long tickNanos, int readers, int jobs) {}

  static WorkMeter workMeter(MinecraftServer s) {
    var d = desks.get(s);
    return d == null
        ? new WorkMeter(0, 0, 0, 0, 0)
        : new WorkMeter(d.samples, d.rows, d.tickCost, d.watchers.size(), d.jobs.size());
  }

  private static void tick(MinecraftServer server) {
    var desk = desks.get(server);
    if (desk == null) return;
    long started = System.nanoTime();
    try {
      advance(server, desk, started + NANOS_PER_TICK);
    } finally {
      desk.tickCost = System.nanoTime() - started;
    }
  }

  private static void advance(MinecraftServer server, Desk desk, long deadline) {
    for (var job : desk.jobs.values()) job.wanted = false;
    for (var it = desk.watchers.values().iterator(); it.hasNext(); ) {
      var w = it.next();
      if (w.reader.level() != w.key.level
          || !held(w.reader)
          || !aperture(w.reader.blockPosition()).equals(w.key.origin)
          || w.key.level.getGameTime() - w.at > WATCH_TICKS) {
        it.remove();
        continue;
      }
      var job = desk.jobs.get(w.key);
      if (job != null) {
        var e = EngineModule.observed(w.key.level);
        var c = e == null ? null : e.stored(w.key.core);
        if (c != null && !c.retired && near(w.reader, c)) job.wanted = true;
      }
    }
    for (var it = desk.jobs.values().iterator(); it.hasNext(); ) {
      var job = it.next();
      if (!job.wanted) {
        if (job.queued) desk.queue.remove(job);
        it.remove();
      }
    }
    if (desk.jobs.isEmpty() && desk.watchers.isEmpty()) {
      desks.remove(server);
      return;
    }
    int rows = 0, captures = 0;
    while (!desk.queue.isEmpty() && rows < ROWS_PER_TICK && System.nanoTime() < deadline) {
      var job = desk.queue.removeFirst();
      job.queued = false;
      var k = job.key;
      var e = EngineModule.observed(k.level);
      var c = e == null ? null : e.stored(k.core);
      if (c == null || c.retired || !e.observationReady()) {
        desk.forget(job);
        continue;
      }
      long now = k.level.getGameTime();
      if (job.lastGuardTick != now) {
        if (job.generation != c.sealRev || job.loaded != loadedColumns(k)) {
          desk.forget(job);
          continue;
        }
        job.lastGuardTick = now;
      }
      if (job.work == null) {
        if (captures++ > 0) {
          desk.enqueue(job);
          break;
        }
        int absent = 0;
        for (int i = 0; i < 3; i++) if (c.rings[i].settled == 0) absent |= 1 << i;
        var sample =
            new ContourSlice.Photo(
                k.origin,
                k.level.getGameTime(),
                c.sealRev,
                c.frontierCommits,
                absent,
                job.loaded,
                k.level.getMinY(),
                k.level.getMaxY(),
                (r, s) -> c.rings[r].observationPage(s));
        job.work = new ContourSlice(sample);
        desk.samples++;
        if (absent == 7) {
          job.result =
              status(State.NO_DATA, k, k.level.getGameTime(), c.sealRev, c.frontierCommits, 7, 0);
          job.completed = k.level.getGameTime();
          job.work = null;
          continue;
        }
      }
      int before = job.work.cursor;
      job.work.step(QUANTUM);
      rows += job.work.cursor - before;
      desk.rows += job.work.cursor - before;
      if (job.work.done()) {
        job.result = job.work.finish(k.core);
        job.work = null;
        job.completed = k.level.getGameTime();
      } else desk.enqueue(job);
    }
  }
}
