package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.engine.BiosphereApi.Stone;
import com.conval.converttable.biosphere.registry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

public class StoneEntity extends BlockEntity {
  private UUID installer, binding, operation;
  private String ownerName = "";
  private long revision = -1;
  private Stone requested;
  private boolean frozen;
  protected UUID machine = UUID.randomUUID();
  protected BlockPos home;
  private ArrayState.Status status = ArrayState.Status.UNBOUND;
  private String visual = "off";
  private int ticks;
  private java.lang.ref.WeakReference<ServerPlayer> placing =
      new java.lang.ref.WeakReference<>(null);

  public StoneEntity(BlockPos p, BlockState s) {
    this(ArrayModule.STONE_ENTITY, p, s);
  }

  protected StoneEntity(BlockEntityType<?> type, BlockPos p, BlockState s) {
    super(type, p, s);
    if (s.hasProperty(FrostBlock.HARVEST)) visual = "idle";
  }

  public UUID installer() {
    return installer;
  }

  public UUID binding() {
    return binding;
  }

  public ArrayState.Status status() {
    return status;
  }

  public String visual() {
    return visual;
  }

  public BlockPos home() {
    return home;
  }

  public void placed(ServerPlayer p) {
    // Vanilla setPlacedBy occurs after item NBT is applied. A new server-accepted physical
    // placement receives a fresh identity; copied block tags cannot transport old authority.
    UUID previous = installer;
    installer = null;
    if (!ArrayModule.access(p, this)) {
      installer = previous;
      return;
    }
    installer = p.getUUID();
    ownerName = p.nameAndId().name();
    machine = UUID.randomUUID();
    binding = null;
    home = null;
    operation = null;
    revision = -1;
    requested = null;
    frozen = false;
    placing = new java.lang.ref.WeakReference<>(p);
    BiosphereApi.registerArray(this, p, null, -1, false);
    setChanged();
    service(p.level());
  }

  public UUID placementInstance() {
    return machine;
  }

  public String placementOwnerName() {
    return ownerName;
  }

  @Override
  public void preRemoveSideEffects(BlockPos pos, BlockState previous) {
    if (level instanceof ServerLevel) BiosphereApi.registerArray(this, null, null, -1, true);
    super.preRemoveSideEffects(pos, previous);
  }

  public Stone placementIntent() {
    var s = getBlockState();
    if (s.is(FrostRegistry.HASTE)) return Stone.LUX;
    if (s.is(FrostRegistry.WARD)) return Stone.WARD;
    if (s.is(FrostRegistry.BRAKE)) return frozen ? Stone.FROZEN : Stone.SLOW;
    return Stone.HARVESTER;
  }

  void toggle(ServerPlayer p) {
    if (!getBlockState().is(FrostRegistry.BRAKE) || !ArrayModule.access(p, this)) return;
    frozen = !frozen;
    operation = null;
    setChanged();
    service(p.level());
    p.sendOverlayMessage(status.label());
  }

  void tick(ServerLevel l) {
    onLoadedTick(l);
    int phase = (int) Math.floorMod(worldPosition.asLong() ^ (worldPosition.asLong() >>> 23), 20);
    if ((++ticks % 20) == phase) service(l);
  }

  protected void onLoadedTick(ServerLevel l) {}

  protected void linked(ServerLevel l, ArrayReadView.Claim claim, BiosphereApi.Snapshot snap) {
    var mode = placementIntent();
    if (!ArrayReadView.effective(l, claim, worldPosition, mode))
      state(ArrayState.Status.REDUNDANT, "off");
    else if (mode == Stone.SLOW) state(ArrayState.Status.SLOW, "slow");
    else if (mode == Stone.FROZEN) state(ArrayState.Status.FROZEN, "frozen");
    else state(ArrayState.Status.ACTIVE, "on");
    if (ticks % 80 < 20
        && (mode == Stone.LUX && status == ArrayState.Status.ACTIVE
            || mode == Stone.SLOW
            || mode == Stone.FROZEN)) {
      String id = mode == Stone.LUX ? "golden_ascent" : "indigo_still";
      l.sendParticles(
          FrostRegistry.PARTICLES.get(id),
          worldPosition.getX() + .5,
          worldPosition.getY() + .2,
          worldPosition.getZ() + .5,
          1,
          .11,
          .025,
          .11,
          .003);
    }
  }

  protected void suspended() {}

  protected void changeOfHome() {}

  private void waiting(ArrayState.Status s) {
    suspended();
    state(s, getBlockState().is(FrostRegistry.HARVESTER) ? "idle" : "off");
  }

  void service(ServerLevel l) {
    if (installer == null) {
      waiting(ArrayState.Status.UNBOUND);
      return;
    }
    var claim = ArrayReadView.claim(l, ArrayModule.roots(l), worldPosition);
    if (claim == null || !installer.equals(claim.owner())) {
      if (claim == null && binding != null) {
        var old = BiosphereApi.inspect(l, binding).orElse(null);
        if (old != null
            && !old.phase().equals("RETIRED")
            && old.appliedStones().containsKey(worldPosition)) {
          if (old.appliedStones().get(worldPosition) == Stone.FROZEN) {
            if (!frozen && reconcile(l, old).equals("OK")) {
              suspended();
              state(ArrayState.Status.SLOW, "slow");
              return;
            }
            suspended();
            state(frozen ? ArrayState.Status.FROZEN : ArrayState.Status.THAW_PENDING, "frozen");
          } else waiting(ArrayState.Status.JOINING);
          return;
        }
      }
      if (binding != null) {
        changeOfHome();
        binding = null;
        home = null;
        operation = null;
        setChanged();
      }
      waiting(ArrayState.Status.UNBOUND);
      return;
    }
    if (!claim.id().equals(binding)) {
      changeOfHome();
      binding = claim.id();
      home = claim.root();
      operation = null;
      setChanged();
    }
    var snap = BiosphereApi.inspect(l, binding).orElse(null);
    if (snap == null) {
      waiting(ArrayState.Status.UNBOUND);
      return;
    }
    var mode = placementIntent();
    if (snap.appliedStones().get(worldPosition) != mode) {
      String result = reconcile(l, snap);
      if (!result.equals("OK")) {
        if (!result.equals(BiosphereApi.WAITING)) {
          operation = null;
          setChanged();
        }
        waiting(
            result.equals("CORRUPT") || result.equals("CONFLICT")
                ? ArrayState.Status.RECONCILE
                : result.equals("NO_PLACEMENT") || result.equals("DENIED")
                    ? ArrayState.Status.OWNER_AWAY
                    : ArrayState.Status.JOINING);
        return;
      }
      snap = BiosphereApi.inspect(l, binding).orElseThrow();
    }
    if (operation != null) {
      operation = null;
      setChanged();
    }
    linked(l, claim, snap);
  }

  private String reconcile(ServerLevel l, BiosphereApi.Snapshot snap) {
    var mode = placementIntent();
    if (operation == null || requested != mode || revision != snap.revision()) {
      operation = UUID.randomUUID();
      requested = mode;
      revision = snap.revision();
      setChanged();
    }
    String result = BiosphereApi.registerArray(this, null, operation, revision, false);
    // Legacy files lack a witnessed placement. An actual in-range owner may establish one;
    // no distance or protection is waived on this migration path.
    if (result.equals("NO_PLACEMENT")) {
      var owner = l.getServer().getPlayerList().getPlayer(installer);
      if (owner == null) owner = placing.get();
      if (owner != null && ArrayModule.access(owner, this)) {
        ownerName = owner.nameAndId().name();
        result = BiosphereApi.registerArray(this, owner, null, -1, false);
        setChanged();
      }
    }
    return result;
  }

  protected void state(ArrayState.Status next, String appearance) {
    if (status == next && visual.equals(appearance)) return;
    boolean redraw = !visual.equals(appearance);
    status = next;
    visual = appearance;
    setChanged();
    if (redraw) notifyTrackers();
  }

  protected final void notifyTrackers() {
    if (level instanceof ServerLevel l)
      l.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
  }

  static UUID uuid(ValueInput in, String k) {
    return in.getString(k).map(UUID::fromString).orElse(null);
  }

  @Override
  protected void saveAdditional(ValueOutput out) {
    super.saveAdditional(out);
    out.putString("Machine", machine.toString());
    if (installer != null) {
      out.putString("Installer", installer.toString());
      out.putString("InstallerName", ownerName);
    }
    if (binding != null) out.putString("Binding", binding.toString());
    if (home != null) out.putLong("Root", home.asLong());
    if (operation != null) {
      out.putString("BindingOperation", operation.toString());
      out.putString("Desired", requested.name());
      out.putLong("Revision", revision);
    }
    out.putBoolean("Frozen", frozen);
    out.putString("Appearance", visual);
    out.putString("Status", status.name());
  }

  @Override
  protected void loadAdditional(ValueInput in) {
    super.loadAdditional(in);
    visual =
        in.getStringOr("Appearance", getBlockState().is(FrostRegistry.HARVESTER) ? "idle" : "off");
    status = ArrayState.Status.valueOf(in.getStringOr("Status", "UNBOUND"));
    if (in.getBooleanOr("ViewOnly", false)) return;
    UUID id = uuid(in, "Machine");
    if (id != null) machine = id;
    installer = uuid(in, "Installer");
    ownerName = in.getStringOr("InstallerName", "");
    binding = uuid(in, "Binding");
    home = in.getLong("Root").map(BlockPos::of).orElse(null);
    operation = uuid(in, "BindingOperation");
    requested = in.getString("Desired").map(Stone::valueOf).orElse(null);
    revision = in.getLongOr("Revision", -1);
    frozen = in.getBooleanOr("Frozen", false);
  }

  protected void display(CompoundTag tag, HolderGetter.Provider reg) {}

  @Override
  public CompoundTag getUpdateTag(HolderGetter.Provider reg) {
    var tag = new CompoundTag();
    tag.putBoolean("ViewOnly", true);
    tag.putString("Appearance", visual);
    display(tag, reg);
    return tag;
  }

  @Override
  public Packet<ClientGamePacketListener> getUpdatePacket() {
    return ClientboundBlockEntityDataPacket.create(this);
  }
}
