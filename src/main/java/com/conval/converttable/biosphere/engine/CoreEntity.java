package com.conval.converttable.biosphere.engine;

import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

/**
 * Physical escrow. A hopper may take output from the sides/bottom; an input, even from above, is
 * never accepted.
 */
public final class CoreEntity extends BlockEntity implements WorldlyContainer {
  private NonNullList<ItemStack> slots = NonNullList.withSize(2, ItemStack.EMPTY);
  private UUID core, owner;
  private String seedReceipt = "", outputReceipt = "";
  // Family-local monotonically issued slate ordinals live with the physical hopper-facing escrow.
  // Restoring an older WAL cannot mint an earlier ticket even after several later families paid.
  private final long[] nextSlate = new long[4];

  private record SlateOrdinal(int family, long sequence) {}

  private SlateOrdinal ordinal(String op) {
    if (core == null || !op.startsWith("slate/")) return null;
    String[] fields = op.split("/", -1);
    if (fields.length != 4 || !fields[1].equals(core.toString()))
      throw new IllegalArgumentException("wrong slate owner");
    int f = Integer.parseInt(fields[2]);
    long n = Long.parseLong(fields[3]);
    if (f < 0 || f >= nextSlate.length || n < 0 || n == Long.MAX_VALUE)
      throw new IllegalArgumentException("invalid slate ordinal");
    return new SlateOrdinal(f, n);
  }

  CoreEntity(BlockPos p, BlockState s) {
    super(EngineModule.CORE_TYPE, p, s);
  }

  void bind(UUID id, UUID owner, String operation) {
    this.core = id;
    this.owner = owner;
    seedReceipt = operation;
    setChanged();
  }

  public UUID coreId() {
    return core;
  }

  public UUID owner() {
    return owner;
  }

  public String seedReceipt() {
    return seedReceipt;
  }

  String outputReceipt() {
    return outputReceipt;
  }

  boolean issue(ItemStack stack, String operation) {
    SlateOrdinal t = ordinal(operation);
    if (t != null) {
      if (t.sequence < nextSlate[t.family]) return true;
      // Missing ordinal is not an invitation to mint an unproven transfer.
      if (t.sequence != nextSlate[t.family]) return false;
    }
    if (outputReceipt.equals(operation)) return true;
    var old = slots.get(1);
    if (!old.isEmpty()
        && (!ItemStack.isSameItemSameComponents(old, stack)
            || old.getCount() + stack.getCount() > old.getMaxStackSize())) return false;
    if (old.isEmpty()) slots.set(1, stack.copy());
    else old.grow(stack.getCount());
    outputReceipt = operation;
    if (t != null) nextSlate[t.family] = t.sequence + 1;
    setChanged();
    return true;
  }

  @Override
  public int getContainerSize() {
    return 2;
  }

  @Override
  public boolean isEmpty() {
    return slots.stream().allMatch(ItemStack::isEmpty);
  }

  @Override
  public ItemStack getItem(int i) {
    return slots.get(i);
  }

  @Override
  public ItemStack removeItem(int i, int n) {
    var s = ContainerHelper.removeItem(slots, i, n);
    if (!s.isEmpty()) setChanged();
    return s;
  }

  @Override
  public ItemStack removeItemNoUpdate(int i) {
    var s = ContainerHelper.takeItem(slots, i);
    if (!s.isEmpty()) setChanged();
    return s;
  }

  @Override
  public void setItem(
      int i,
      ItemStack
          item) { // Container#setItem is also the vanilla rollback primitive of a failed transfer.
    // Automation admission belongs in canPlaceItem / sided slots, not in this setter.
    slots.set(i, i == 0 ? item.copyWithCount(Math.min(1, item.getCount())) : item);
    setChanged();
  }

  @Override
  public void clearContent() {
    slots.clear();
    setChanged();
  }

  @Override
  public boolean stillValid(Player p) {
    return Container.stillValidBlockEntity(this, p);
  }

  @Override
  public boolean canPlaceItem(int i, ItemStack s) {
    return i == 0 && getItem(0).isEmpty();
  }

  @Override
  public int[] getSlotsForFace(Direction d) {
    return d == Direction.UP ? new int[0] : new int[] {1};
  }

  @Override
  public boolean canTakeItemThroughFace(int i, ItemStack s, Direction d) {
    return i == 1 && d != Direction.UP;
  }

  @Override
  public boolean canPlaceItemThroughFace(int i, ItemStack s, Direction d) {
    return false;
  }

  @Override
  protected void saveAdditional(ValueOutput out) {
    super.saveAdditional(out);
    ContainerHelper.saveAllItems(out, slots);
    if (core != null) {
      out.putString("Core", core.toString());
      out.putString("Owner", owner.toString());
    }
    out.putString("SeedReceipt", seedReceipt);
    out.putString("OutputReceipt", outputReceipt);
    for (int i = 0; i < nextSlate.length; i++) out.putLong("NextSlate" + i, nextSlate[i]);
  }

  @Override
  protected void loadAdditional(ValueInput in) {
    super.loadAdditional(in);
    slots = NonNullList.withSize(2, ItemStack.EMPTY);
    ContainerHelper.loadAllItems(in, slots);
    core = in.getString("Core").map(UUID::fromString).orElse(null);
    owner = in.getString("Owner").map(UUID::fromString).orElse(null);
    seedReceipt = in.getStringOr("SeedReceipt", "");
    outputReceipt = in.getStringOr("OutputReceipt", "");
    for (int i = 0; i < nextSlate.length; i++)
      nextSlate[i] = Math.max(0, in.getLongOr("NextSlate" + i, 0L));
    if (outputReceipt.startsWith("slate/")) {
      var t = ordinal(outputReceipt);
      if (t != null) nextSlate[t.family] = Math.max(nextSlate[t.family], t.sequence + 1);
    }
  }
}
