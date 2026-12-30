package com.conval.converttable.biosphere.engine;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;

/**
 * Single common-side entry for maintenance, GUIs, rituals and observations. All calls use the
 * server thread. Actor, inventory, permission, position and capacity are derived from server
 * objects, never a client-supplied balance.
 */
public final class BiosphereApi {
  public static final String WAITING = "WAITING_IO";

  /**
   * Live, read-only work reasons: ordinary pending distance, genuinely contested cells and missing
   * chunk sections for each ring.
   */
  public record FrontierQueues(
      List<Integer> ordinaryHeads,
      List<Integer> heldCells,
      List<Integer> missingSections,
      long effectiveEpoch) {}

  public static Optional<FrontierQueues> frontierQueues(ServerLevel level, UUID core) {
    var e = EngineModule.level(level);
    if (!e.ready()) return Optional.empty();
    var c = e.stored(core);
    if (c == null || c.retired) return Optional.empty();
    var a = new java.util.ArrayList<Integer>();
    var b = new java.util.ArrayList<Integer>();
    var d = new java.util.ArrayList<Integer>();
    for (var ring : c.rings) {
      a.add(ring.ordinaryHead() == Integer.MAX_VALUE ? -1 : ring.ordinaryHead());
      b.add(ring.deferredCount());
      d.add(ring.parkedSections());
    }
    return Optional.of(
        new FrontierQueues(List.copyOf(a), List.copyOf(b), List.copyOf(d), c.effectiveEpoch));
  }

  public record Snapshot(
      UUID world,
      String dimension,
      UUID core,
      long revision,
      long climateRevision,
      long sealRevision,
      long sequence,
      long loadedTicks,
      String phase,
      String seal,
      List<Integer> distances,
      int area,
      String balance,
      String stock,
      String pool,
      String key,
      String target,
      String reason,
      long frontierCommits,
      long lastSampleAge,
      java.util.Map<BlockPos, Stone> appliedStones,
      Slot keySlot,
      Slot outputSlot,
      String landform) {}

  /**
   * Registry-aware ItemStack JSON contains every component; consumers cannot mutate physical
   * custody.
   */
  public record Slot(String item, int count, String stackJson) {
    static Slot empty() {
      return new Slot("", 0, "{}");
    }
  }

  public record Survey(Snapshot core, Map<BlockPos, Integer> suspectedHoles, int parkedSections) {}

  public enum Stone {
    LUX,
    SLOW,
    FROZEN,
    WARD,
    HARVESTER,
    OFF
  }

  public enum Role {
    SURFACE,
    SUBSOIL,
    HOST,
    DEEP_HOST,
    CLEARANCE,
    WATER_BED
  }

  public record Consent(BlockPos pos, Role role) {
    public Consent {
      pos = pos.immutable();
      Objects.requireNonNull(role);
    }
  }

  @FunctionalInterface
  public interface Permission {
    boolean allows(ServerLevel level, UUID actor, BlockPos pos);
  }

  @FunctionalInterface
  public interface HarvestSink {
    /**
     * Downstream performs atomic inventory CAS in this call; returns false without changes when
     * full.
     */
    boolean accept(ItemStack exactStack, String operation);
  }

  /**
   * Monotonic work counters for read-only profilers and the observation HUD; never grant an edit.
   */
  public record Telemetry(
      long changedBiomes,
      long packets,
      long encodedBytes,
      long hotBytes,
      long queuedBytes,
      int parkedSections,
      boolean waitingOnIo,
      long oldestPendingTicks) {}

  public static Telemetry telemetry(ServerLevel level, UUID id) {
    return EngineModule.level(level).telemetry(id);
  }

  public record ArchivedColumn(
      UUID owner, int bedY, long accountingPeriod, String habitat, long sealRevision) {}

  /**
   * Last verified saved census only: never opens a chunk, touches a block, or grants new
   * production.
   */
  public static java.util.concurrent.CompletableFuture<Optional<ArchivedColumn>> archivedColumn(
      ServerLevel level, int x, int z) {
    return EngineModule.level(level)
        .journal
        .column(net.minecraft.world.level.ChunkPos.pack(x, z))
        .thenApply(
            row ->
                row.map(
                    a ->
                        new ArchivedColumn(
                            a.owner(), (int) a.bedY(), a.period(), a.habitat(), a.revision())));
  }

  public static long commits(ServerLevel level, UUID id) {
    var c = EngineModule.level(level).stored(id);
    return c == null ? 0 : c.frontierCommits;
  }

  /** Storage readiness is visible even when a damaged world cannot safely return a core sample. */
  public static String health(ServerLevel level) {
    var e = EngineModule.level(level);
    return e.ready() ? "OK" : e.waitReason();
  }

  public record TickTimes(
      long hooks, long prelude, long network, long section, long habitat, long traversal) {}

  public static TickTimes tickTimes() {
    return EngineModule.detail;
  }

  public static long lastTickNanos() {
    return EngineModule.lastCost;
  }

  private BiosphereApi() {}

  public static String seed(ServerPlayer actor, UUID operation, UUID escort, BlockPos pos) {
    return EngineModule.level(actor.level()).seed(actor, operation, escort, pos);
  }

  public static String dismantle(ServerPlayer actor, UUID operation, BlockPos pos) {
    return EngineModule.level(actor.level()).dismantle(actor, operation, pos);
  }

  public record SealWork(String state, int dequeued, int scheduled, int awaitingChunks) {}

  public static Optional<SealWork> sealWork(ServerLevel level, UUID core) {
    var c = EngineModule.level(level).stored(core);
    if (c == null || c.retired) return Optional.empty();
    var q = c.closure;
    return Optional.of(new SealWork(q.state().name(), q.popped(), q.queued(), q.missingColumns()));
  }

  public static Optional<Snapshot> inspect(ServerLevel level, UUID core) {
    return EngineModule.level(level).inspect(core);
  }

  public static Optional<Survey> survey(ServerLevel level, UUID core) {
    return EngineModule.level(level).survey(core);
  }

  public static ClimateCatalog catalog(ServerLevel level) {
    return EngineModule.level(level).catalog;
  }

  public static String configure(
      ServerPlayer actor, UUID op, UUID core, long revision, String terrain, String pool) {
    return EngineModule.level(actor.level()).configure(actor, op, core, revision, terrain, pool);
  }

  public static String enroll(
      ServerPlayer actor, UUID operation, UUID core, long revision, List<Consent> cells) {
    return EngineModule.level(actor.level()).enroll(actor, operation, core, revision, cells);
  }

  public static String placeStone(
      ServerPlayer actor, UUID op, UUID core, long rev, BlockPos stone, Stone mode) {
    return EngineModule.level(actor.level()).stone(actor, op, core, rev, stone, mode);
  }

  /**
   * One native array registration entrance. The device supplies its actual world and position. A
   * present player can witness placement; later reconciliation uses that saved placement only.
   */
  public static String registerArray(
      com.conval.converttable.biosphere.arrays.StoneEntity device,
      ServerPlayer witness,
      UUID operation,
      long revision,
      boolean removed) {
    if (device == null || !(device.getLevel() instanceof ServerLevel level)) return "DENIED";
    return EngineModule.level(level).registerArray(device, witness, operation, revision, removed);
  }

  public static String proposePatch(ServerLevel level, UUID core, BlockPos site, long revision) {
    var e = EngineModule.level(level);
    String r = e.eligibility(core, site, revision);
    if (r.equals("OK")) e.habitat.touch(e.stored(core), site.asLong());
    return r;
  }

  public static Optional<Survey> survey(ServerPlayer p, UUID core) {
    var e = EngineModule.level(p.level());
    var c = e.stored(core);
    if (c == null
        || !p.getMainHandItem().is(com.conval.converttable.biosphere.registry.FrostRegistry.SURVEY)
            && !p.getOffhandItem()
                .is(com.conval.converttable.biosphere.registry.FrostRegistry.SURVEY)
        || p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(BlockPos.of(c.root))) > 96 * 96)
      return Optional.empty();
    return e.survey(core);
  }

  public static String eligibility(ServerLevel level, UUID core, BlockPos pos, long revision) {
    return EngineModule.level(level).eligibility(core, pos, revision);
  }

  public static String harvest(
      ServerLevel level,
      UUID machine,
      UUID op,
      UUID core,
      BlockPos source,
      BlockPos machinePos,
      ItemStack sample,
      HarvestSink sink) {
    return EngineModule.level(level).harvest(machine, op, core, source, machinePos, sample, sink);
  }

  public static void registerPermission(Permission guard) {
    EngineModule.GUARDS.add(Objects.requireNonNull(guard));
  }
}
