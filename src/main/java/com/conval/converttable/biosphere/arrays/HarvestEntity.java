package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

/**
 * The sample is an actual custody slot, not a recipe consumed once per tick. Only real paid engine
 * loot can enter production storage. Exporting that same storage is a separate operation.
 */
public final class HarvestEntity extends StoneEntity implements WorldlyContainer, MenuProvider {
  private static final int[] OUTPUTS = {1, 2, 3, 4, 5, 6, 7, 8, 9};
  private NonNullList<ItemStack> items = NonNullList.withSize(10, ItemStack.EMPTY);
  private final ContainerLinks links = new ContainerLinks();
  private long cursor, ticketCounter;
  private final LoadedAllowance allowance = new LoadedAllowance();
  private int price, exportTicks;
  private long lastProduction;
  private BlockPos source;
  private UUID ticket;
  private ItemStack staged = ItemStack.EMPTY;
  private ItemStack trackedSample = ItemStack.EMPTY;
  private String stagedReceipt = "", lastPaid = "";
  private boolean reconciler, accruing;

  public HarvestEntity(BlockPos p, BlockState s) {
    super(ArrayModule.HARVEST_ENTITY, p, s);
  }

  public ContainerLinks outputLinks() {
    return links;
  }

  public int price() {
    return price;
  }

  public boolean sampleWritable() {
    return staged.isEmpty() && !reconciler;
  }

  public Component getDisplayName() {
    return KeyCatalog.VENATUS_VIDIMA.title();
  }

  public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
    return new HarvestMenu(id, inv, this);
  }

  public int getContainerSize() {
    return items.size();
  }

  public boolean isEmpty() {
    return items.stream().allMatch(ItemStack::isEmpty);
  }

  public ItemStack getItem(int i) {
    return items.get(i);
  }

  // A new core must never replay an irreversible harvest authorized by an old one.
  @Override
  protected void suspended() {
    accruing = false;
  }

  @Override
  protected void changeOfHome() {
    accruing = false;
    allowance.reset();
    cursor = 0;
    if (!staged.isEmpty()) {
      quarantine();
      return;
    }
    ticket = null;
    source = null;
    price = 0;
    setChanged();
  }

  private void changedSample() {
    trackedSample = getItem(0).copy();
    allowance.reset();
    price = 0;
    source = null;
    ticket = null;
    accruing = false;
    notifyTrackers();
    setChanged();
  }

  public ItemStack removeItem(int i, int n) {
    var s = ContainerHelper.removeItem(items, i, n);
    if (!s.isEmpty()) {
      if (i == 0) changedSample();
      setChanged();
    }
    return s;
  }

  public ItemStack removeItemNoUpdate(int i) {
    var s = ContainerHelper.takeItem(items, i);
    if (!s.isEmpty()) {
      if (i == 0) changedSample();
      setChanged();
    }
    return s;
  }

  public void setItem(int i, ItemStack s) {
    // Vanilla uses this setter for hopper rollback too; sided admission is separate.
    var old = items.get(i);
    var next = i == 0 && !s.isEmpty() ? s.copyWithCount(1) : s;
    items.set(i, next);
    if (i == 0 && !ItemStack.matches(old, next)) changedSample();
    setChanged();
  }

  public boolean stillValid(Player p) {
    return Container.stillValidBlockEntity(this, p);
  }

  public boolean canPlaceItem(int i, ItemStack s) {
    return false;
  }

  public boolean canTakeItem(Container sink, int i, ItemStack s) {
    return i > 0 && i <= 9;
  }

  public int[] getSlotsForFace(Direction side) {
    return side == Direction.UP ? new int[0] : OUTPUTS.clone();
  }

  public boolean canTakeItemThroughFace(int i, ItemStack s, Direction side) {
    return i > 0 && i <= 9 && side != Direction.UP;
  }

  public boolean canPlaceItemThroughFace(int i, ItemStack s, Direction side) {
    return false;
  }

  public void clearContent() {
    items.clear();
    changedSample();
    setChanged();
  }

  @Override
  protected void onLoadedTick(ServerLevel l) {
    // Quick-move may empty a Slot stack by mutating it before vanilla invokes its setter.
    if (!ItemStack.matches(trackedSample, getItem(0))) changedSample();
    if (reconciler) return;
    if (accruing && !getItem(0).isEmpty()) {
      long old = allowance.read();
      allowance.tick(price);
      if (old != allowance.read() && allowance.read() % 80 == 0) setChanged();
    }
    if (++exportTicks >= 20) {
      exportTicks = 0;
      export(l);
    }
  }

  private void export(ServerLevel l) {
    if (installer() == null || !ArrayModule.allowed(l, installer(), worldPosition)) return;
    // Resolve again at the point of application: handles replaced, locked or unloaded chests
    // and sided inventories. No plan survives this server-thread call.
    for (int i = 1; i <= 9; i++) {
      var s = getItem(i);
      if (s.isEmpty()) continue;
      var targets =
          links.resolve(l, worldPosition, false).stream()
              .filter(
                  e ->
                      ArrayModule.endpointAllowed(
                              l,
                              installer(),
                              e.key(),
                              l.getServer().getPlayerList().getPlayer(installer()))
                          && !(e.container() instanceof StoneEntity))
              .toList();
      int n = Math.min(s.getCount(), ContainerLinks.room(targets, s));
      if (n == 0) continue;
      var exact = s.copyWithCount(n);
      var plan = ContainerLinks.plan(targets, exact);
      if (plan == null) continue;
      if (getItem(i) != s || s.getCount() < n) continue;
      plan.commit();
      setItem(i, s.copyWithCount(s.getCount() - n));
      // One source stack/second per device; no unbounded resend burst on chunk load.
      return;
    }
  }

  private int room(ItemStack exact) {
    int total = 0;
    for (int i = 1; i < 10; i++) {
      var s = items.get(i);
      if (s.isEmpty() || ItemStack.isSameItemSameComponents(s, exact))
        total +=
            Math.max(0, Math.min(getMaxStackSize(exact), exact.getMaxStackSize()) - s.getCount());
    }
    return total;
  }

  private boolean stage(ItemStack exact, String receipt) {
    if (receipt.equals(lastPaid)) return true;
    if (!staged.isEmpty()) return receipt.equals(stagedReceipt) && ItemStack.matches(staged, exact);
    if (!receipt.equals(machine + "/" + ticket)
        || exact.isEmpty()
        || !ItemStack.isSameItemSameComponents(exact, getItem(0))
        || room(exact) < exact.getCount()) return false;
    staged = exact.copy();
    stagedReceipt = receipt;
    setChanged();
    return true;
  }

  private boolean settle(String receipt) {
    if (receipt.equals(lastPaid)) return true;
    if (!receipt.equals(stagedReceipt) || staged.isEmpty() || room(staged) < staged.getCount())
      return false;
    int rem = staged.getCount();
    for (int pass = 0; pass < 2 && rem > 0; pass++)
      for (int i = 1; i < 10 && rem > 0; i++) {
        var s = items.get(i);
        if ((pass == 0) == s.isEmpty()
            || !s.isEmpty() && !ItemStack.isSameItemSameComponents(s, staged)) continue;
        int moved =
            Math.min(
                rem, Math.min(getMaxStackSize(staged), staged.getMaxStackSize()) - s.getCount());
        if (moved > 0) {
          items.set(i, staged.copyWithCount(s.getCount() + moved));
          rem -= moved;
        }
      }
    if (rem != 0)
      throw new IllegalStateException("Production capacity changed inside one server tick");
    lastPaid = stagedReceipt;
    staged = ItemStack.EMPTY;
    stagedReceipt = "";
    setChanged();
    return true;
  }

  @Override
  protected void linked(ServerLevel l, ArrayReadView.Claim claim, BiosphereApi.Snapshot snap) {
    // Continue an interrupted receipt before opening a different transaction.
    if (reconciler) {
      state(ArrayState.Status.RECONCILE, "paused");
      return;
    }
    var sample = getItem(0);
    if (!staged.isEmpty() && (ticket == null || source == null)) {
      quarantine();
      return;
    }
    if (sample.isEmpty()) {
      accruing = false;
      state(ArrayState.Status.NO_SAMPLE, "idle");
      return;
    }
    if (!snap.seal().equals("CLOSED")) {
      accruing = false;
      state(ArrayState.Status.UNSEALED, "paused");
      return;
    }
    if (!snap.phase().equals("HEALTHY")) {
      accruing = false;
      state(
          switch (snap.phase()) {
            case "SPROUTING" -> ArrayState.Status.SPROUTING;
            case "STRAINED" -> ArrayState.Status.STRAINED;
            default -> ArrayState.Status.RESTING;
          },
          "paused");
      return;
    }
    if (room(sample) == 0 && staged.isEmpty()) {
      accruing = false;
      state(ArrayState.Status.FULL, "paused");
      return;
    }
    accruing = true;
    if (source == null) {
      var hit = ArrayReadView.next(l, claim.id(), sample, cursor);
      cursor = hit.cursor();
      source = hit.source();
      price = hit.price();
      if (source == null) {
        state(ArrayState.Status.SEARCHING, "idle");
        return;
      }
      ticket =
          UUID.nameUUIDFromBytes(
              (machine + "/" + (++ticketCounter)).getBytes(StandardCharsets.UTF_8));
      setChanged();
    }
    String r;
    try {
      r =
          BiosphereApi.harvest(
              l,
              machine,
              ticket,
              claim.id(),
              source,
              worldPosition,
              sample,
              (exact, receipt) -> allowance.affords(price) && stage(exact, receipt));
    } catch (RuntimeException e) {
      if (!staged.isEmpty()) quarantine();
      ConvertTable.LOGGER.error(
          "Ecology harvester at {} paused during receipt {}: {}",
          worldPosition,
          ticket,
          e.toString(),
          e);
      quarantine();
      return;
    }
    switch (r) {
      case "OK" -> {
        String receipt = machine + "/" + ticket;
        boolean replay = receipt.equals(lastPaid);
        if (!replay && !allowance.affords(price) || !settle(receipt)) {
          quarantine();
          return;
        }
        if (!replay) allowance.debit(price);
        ticket = null;
        source = null;
        lastProduction = l.getGameTime();
        l.sendParticles(
            FrostRegistry.PARTICLES.get("harvest_glint"),
            worldPosition.getX() + .5,
            worldPosition.getY() + 1.05,
            worldPosition.getZ() + .5,
            2,
            .13,
            .025,
            .13,
            .005);
        state(ArrayState.Status.PRODUCING, "working");
        setChanged();
      }
      case "WAITING_IO", "OVER_CAP" -> state(ArrayState.Status.CHARGING, "working");
      case "OUTPUT_FULL" -> {
        boolean ready = allowance.affords(price);
        if (ready) accruing = false;
        state(
            ready ? ArrayState.Status.FULL : ArrayState.Status.CHARGING,
            ready ? "paused" : "working");
      }
      case "UNLOADED", "UNSEALED" -> {
        accruing = false;
        state(ArrayState.Status.UNSEALED, "paused");
      }
      case "CORRUPT", "CONFLICT" -> quarantine();
      default -> {
        if (!staged.isEmpty()) {
          quarantine();
          return;
        }
        ticket = null;
        source = null;
        price = 0;
        state(ArrayState.Status.SEARCHING, "idle");
        setChanged();
      }
    }
  }

  private void quarantine() {
    reconciler = true;
    accruing = false;
    state(ArrayState.Status.RECONCILE, "paused");
    setChanged();
  }

  @Override
  protected void saveAdditional(ValueOutput out) {
    super.saveAdditional(out);
    ContainerHelper.saveAllItems(out, items);
    links.save(out);
    out.putLong("BedCursor", cursor);
    out.putLong("IntentCount", ticketCounter);
    out.putLong("LoadedUnits", allowance.read());
    out.putInt("Price", price);
    out.putLong("LastProduction", lastProduction);
    if (source != null) out.putLong("Source", source.asLong());
    if (ticket != null) out.putString("Ticket", ticket.toString());
    if (!staged.isEmpty()) out.store("Escrow", ItemStack.CODEC, staged);
    out.putString("EscrowReceipt", stagedReceipt);
    out.putString("LastPaid", lastPaid);
    out.putBoolean("Reconcile", reconciler);
  }

  @Override
  protected void loadAdditional(ValueInput in) {
    super.loadAdditional(in);
    if (in.getBooleanOr("ViewOnly", false)) {
      items.set(0, in.read("SampleView", ItemStack.CODEC).orElse(ItemStack.EMPTY));
      return;
    }
    items = NonNullList.withSize(10, ItemStack.EMPTY);
    ContainerHelper.loadAllItems(in, items);
    trackedSample = items.get(0).copy();
    links.load(in);
    links.clear(true);
    cursor = in.getLongOr("BedCursor", 0);
    ticketCounter = in.getLongOr("IntentCount", 0);
    price = in.getIntOr("Price", 0);
    allowance.restore(in.getLongOr("LoadedUnits", 0), price);
    lastProduction = in.getLongOr("LastProduction", 0);
    source = in.getLong("Source").map(BlockPos::of).orElse(null);
    ticket = uuid(in, "Ticket");
    staged = in.read("Escrow", ItemStack.CODEC).orElse(ItemStack.EMPTY);
    stagedReceipt = in.getStringOr("EscrowReceipt", "");
    lastPaid = in.getStringOr("LastPaid", "");
    reconciler = in.getBooleanOr("Reconcile", false);
  }

  @Override
  protected void display(CompoundTag tag, HolderGetter.Provider reg) {
    if (!getItem(0).isEmpty())
      try (var report = new ProblemReporter.ScopedCollector(problemPath(), ConvertTable.LOGGER)) {
        var out = TagValueOutput.createWithContext(report, reg);
        out.store("SampleView", ItemStack.CODEC, getItem(0));
        tag.merge(out.buildResult());
      }
  }
}
