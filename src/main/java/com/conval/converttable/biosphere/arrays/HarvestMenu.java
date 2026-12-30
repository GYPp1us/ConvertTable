package com.conval.converttable.biosphere.arrays;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

public final class HarvestMenu extends AbstractContainerMenu {
  private final HarvestEntity device;
  private final Player player;
  private final ContainerData data = new SimpleContainerData(10);

  public HarvestMenu(int id, Inventory inv) {
    this(id, inv, new SimpleContainer(10), null);
  }

  public HarvestMenu(int id, Inventory inv, HarvestEntity device) {
    this(id, inv, device, device);
  }

  private HarvestMenu(int id, Inventory inv, Container store, HarvestEntity device) {
    super(ArrayModule.MENU, id);
    this.device = device;
    player = inv.player;
    addSlot(
        new Slot(store, 0, 14, 25, Slot.Section.INPUT) {
          public int getMaxStackSize() {
            return 1;
          }

          public int getMaxStackSize(ItemStack s) {
            return 1;
          }

          public boolean mayPlace(ItemStack s) {
            return writable()
                && !s.isEmpty()
                && getItem().isEmpty()
                && (device == null || device.sampleWritable());
          }

          public boolean mayPickup(Player p) {
            return writable() && (device == null || device.sampleWritable());
          }
        });
    for (int i = 0; i < 9; i++)
      addSlot(
          new Slot(store, 1 + i, 113 + (i % 3) * 18, 12 + (i / 3) * 18, Slot.Section.RESULT) {
            public boolean mayPlace(ItemStack s) {
              return false;
            }

            public boolean mayPickup(Player p) {
              return writable();
            }
          });
    for (int row = 0; row < 3; row++)
      for (int col = 0; col < 9; col++)
        addSlot(
            new Slot(inv, 9 + row * 9 + col, 8 + col * 18, 76 + row * 18, Slot.Section.INVENTORY));
    for (int col = 0; col < 9; col++)
      addSlot(new Slot(inv, col, 8 + col * 18, 136, Slot.Section.HOTBAR));
    addDataSlots(data);
    sync();
  }

  private boolean writable() {
    return device == null
        ? data.get(9) != 0
        : player instanceof ServerPlayer sp && ArrayModule.access(sp, device);
  }

  @Override
  public boolean stillValid(Player p) {
    return device == null || p instanceof ServerPlayer sp && ArrayModule.access(sp, device);
  }

  private void sync() {
    if (device == null) return;
    data.set(0, device.status().ordinal());
    data.set(1, device.price());
    data.set(2, device.home() != null ? 1 : 0);
    data.set(9, writable() ? 1 : 0);
    var r = device.home();
    if (r == null) return;
    int[] xyz = {r.getX(), r.getY(), r.getZ()};
    for (int i = 0; i < 3; i++) {
      data.set(3 + 2 * i, xyz[i] & 65535);
      data.set(4 + 2 * i, xyz[i] >>> 16);
    }
  }

  @Override
  public void broadcastChanges() {
    sync();
    super.broadcastChanges();
  }

  public ArrayState.Status status() {
    return ArrayState.Status.values()[
        Math.clamp(data.get(0), 0, ArrayState.Status.values().length - 1)];
  }

  private int coord(int slot) {
    return (data.get(slot) & 65535) | (data.get(slot + 1) << 16);
  }

  public BlockPos home() {
    return data.get(2) != 0 ? new BlockPos(coord(3), coord(5), coord(7)) : null;
  }

  public int price() {
    return data.get(1);
  }

  @Override
  public ItemStack quickMoveStack(Player p, int index) {
    if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
    var slot = getSlot(index);
    var s = slot.getItem();
    if (s.isEmpty() || !slot.mayPickup(p)) return ItemStack.EMPTY;
    var result = s.copy();
    boolean once = false, moved;
    if (index < 10) moved = moveItemStackTo(s, 10, 46, true);
    else if (getSlot(0).mayPlace(s)) {
      moved = moveItemStackTo(s, 0, 1, false);
      once = moved && !s.isEmpty();
    } else if (index < 37) moved = moveItemStackTo(s, 37, 46, false);
    else moved = moveItemStackTo(s, 10, 37, false);
    if (!moved) return ItemStack.EMPTY;
    if (s.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
    else slot.setChanged();
    slot.onTake(p, s);
    return once ? ItemStack.EMPTY : result;
  }
}
