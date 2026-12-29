package com.conval.converttable.biosphere.altar;

import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

/** Device indices stay 0 left, 1 offering, 2 right. Preview icon has no inventory slot. */
public final class AltarMenu extends AbstractContainerMenu {
    private final Container storage;
    private final AltarEntity altar;
    private final ContainerData status = new SimpleContainerData(4);

    public AltarMenu(int id, Inventory inv) {
        this(id, inv, new SimpleContainer(3), null);
    }

    public AltarMenu(int id, Inventory inv, AltarEntity a) {
        this(id, inv, a, a);
    }

    private AltarMenu(int id, Inventory inv, Container s, AltarEntity a) {
        super(AltarBindings.MENU, id);
        storage = s;
        altar = a;
        int[] x = {25, 80, 131}, y = {29, 25, 29};
        for (int i = 0; i < 3; i++) {
            final int ix = i;
            addSlot(
                    new Slot(
                            s,
                            i,
                            x[i],
                            y[i],
                            i == 1 ? Slot.Section.SECOND_INPUT : Slot.Section.INPUT) {
                        @Override
                        public boolean mayPlace(ItemStack stack) {
                            if (ix != 1) return AltarEntity.slate(stack) >= 0;
                            var name = AltarEntity.center(stack);
                            for (var r : Rite.values())
                                if (!r.material.isEmpty() && r.material.equals(name)) return true;
                            return false;
                        }
                    });
        }
        addStandardInventorySlots(inv, 8, 85);
        addDataSlots(status);
        if (altar != null && altar.getLevel() instanceof net.minecraft.server.level.ServerLevel l)
            altar.refresh(l);
        update();
    }

    private void update() {
        if (altar != null) {
            var v = altar.environment();
            var r = altar.preview();
            status.set(0, v.state().ordinal());
            status.set(1, v.detail());
            status.set(2, r == null ? 0 : r.ordinal() + 1);
            status.set(3, altar.spent() ? 1 : 0);
        }
    }

    @Override
    public void broadcastChanges() {
        update();
        super.broadcastChanges();
    }

    public Summit.View environment() {
        return new Summit.View(Summit.State.values()[status.get(0)], status.get(1));
    }

    public Rite preview() {
        int i = status.get(2);
        return i == 0 ? null : Rite.values()[i - 1];
    }

    public boolean canRearm() {
        return status.get(3) != 0 && preview() != null;
    }

    @Override
    public boolean clickMenuButton(Player p, int id) {
        if (id != 0
                || altar == null
                || !canRearm()
                || !stillValid(p)
                || !(p instanceof net.minecraft.server.level.ServerPlayer sp)
                || !AltarAccess.mayAct(sp, sp.level(), altar.getBlockPos())) return false;
        altar.rearm();
        broadcastChanges();
        return true;
    }

    @Override
    public boolean stillValid(Player p) {
        return storage.stillValid(p)
                && (altar == null
                        || p instanceof net.minecraft.server.level.ServerPlayer sp
                                && AltarAccess.mayAct(sp, sp.level(), altar.getBlockPos()));
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var source = getSlot(index);
        var stack = source.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        var original = stack.copy();
        if (index < 3) {
            if (!moveItemStackTo(stack, 3, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            int i =
                    AltarEntity.slate(stack) >= 0
                            ? (storage.getItem(0).isEmpty()
                                    ? 0
                                    : storage.getItem(2).isEmpty() ? 2 : 0)
                            : 1;
            if (!getSlot(i).mayPlace(stack) || !moveItemStackTo(stack, i, i + 1, false))
                return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
        else source.setChanged();
        source.onTake(p, stack);
        return original;
    }
}
