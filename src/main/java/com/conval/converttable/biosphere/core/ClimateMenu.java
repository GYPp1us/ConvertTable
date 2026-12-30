package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.*;
import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

public final class ClimateMenu extends AbstractContainerMenu {
  public final ClimateWire.Opening opening;
  private ClimateWire.View view;
  private final CoreEntity core;
  private final Player player;
  private final Container store;
  private long serial;
  private int counter, lastCounter;
  private ClimateWire.Request pending;
  private String feedback = "";
  private long pendingSince, lastRefresh = Long.MIN_VALUE;

  public ClimateMenu(int id, Inventory inv, ClimateWire.Opening opening) {
    this(id, inv, opening, null);
  }

  ClimateMenu(int id, Inventory inv, ClimateWire.Opening opening, CoreEntity core) {
    super(ClimateDesk.MENU, id);
    this.opening = opening;
    this.view = opening.view();
    this.core = core;
    this.player = inv.player;
    store = core == null ? new SimpleContainer(2) : core;
    addSlot(
        new Slot(store, 0, 102, 35, Slot.Section.INPUT) {
          @Override
          public int getMaxStackSize() {
            return 1;
          }

          @Override
          public int getMaxStackSize(ItemStack stack) {
            return 1;
          }

          @Override
          public boolean mayPlace(ItemStack stack) {
            if (!editable() || stack.isEmpty() || pending != null) return false;
            var pool = opening.book().pool(currentPool());
            return pool != null
                && pool.accepts(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
          }

          @Override
          public boolean mayPickup(Player p) {
            return editable() && pending == null;
          }
        });
    addSlot(
        new Slot(store, 1, 170, 55, Slot.Section.RESULT) {
          @Override
          public boolean mayPlace(ItemStack stack) {
            return false;
          }

          @Override
          public boolean mayPickup(Player p) {
            return editable();
          }
        });
    for (int row = 0; row < 3; row++)
      for (int col = 0; col < 9; col++)
        addSlot(
            new Slot(
                inv, 9 + row * 9 + col, 18 + col * 18, 110 + row * 18, Slot.Section.INVENTORY));
    for (int col = 0; col < 9; col++)
      addSlot(new Slot(inv, col, 18 + col * 18, 168, Slot.Section.HOTBAR));
  }

  private String currentPool() {
    if (core == null) return view.pool();
    return BiosphereApi.inspect(((ServerPlayer) player).level(), opening.core())
        .map(BiosphereApi.Snapshot::pool)
        .orElse("");
  }

  private boolean editable() {
    return core == null
        ? view.writable()
        : player instanceof ServerPlayer p
            && opening.core().equals(core.coreId())
            && ClimateDesk.mayEdit(p, core)
            && "OK".equals(BiosphereApi.health(p.level()));
  }

  @Override
  public boolean stillValid(Player p) {
    return core == null
        || (opening.core().equals(core.coreId())
            && p instanceof ServerPlayer sp
            && ClimateDesk.inReach(sp, core));
  }

  public ClimateWire.View view() {
    return view;
  }

  public void receive(ClimateWire.Update update) {
    if (core != null
        || update.window() != containerId
        || !opening.nonce().equals(update.nonce())
        || update.serial() <= serial) return;
    serial = update.serial();
    view = update.view();
  }

  public ClimateWire.Request request(ClimateWire.Action action, String value, BlockPos bed) {
    return new ClimateWire.Request(
        containerId, opening.nonce(), ++counter, view.revision(), action, value, bed);
  }

  public void act(ServerPlayer p, ClimateWire.Request req) {
    if (core == null
        || p != player
        || p.containerMenu != this
        || req.window() != containerId
        || !req.nonce().equals(opening.nonce())
        || !stillValid(p)) return;
    if (req.counter() <= lastCounter)
      return; // An exact retry is already scheduled, earlier actions are terminal.
    lastCounter = req.counter();
    if (pending != null) {
      feedback = "BUSY";
      return;
    }
    if (!editable()) {
      feedback = "DENIED";
      return;
    }
    if (req.action() == ClimateWire.Action.SET_POOL) {
      var pool = opening.book().pool(req.option());
      if (pool == null) {
        feedback = "BAD_INPUT";
        return;
      }
      var k = store.getItem(0);
      if (!k.isEmpty() && !pool.accepts(BuiltInRegistries.ITEM.getKey(k.getItem()).toString())) {
        feedback = "KEY_MISMATCH";
        return;
      }
    } else {
      // Display and authorize exactly the single cell the player previewed, not a computed area.
      if (!validBed(opening.pos(), req.bed()) || role(req.option()) == null) {
        feedback = "BAD_INPUT";
        return;
      }
    }
    pending = req;
    pendingSince = p.level().getGameTime();
    attempt(p);
  }

  public static boolean validBed(BlockPos root, BlockPos bed) {
    long dx = (long) bed.getX() - root.getX(),
        dz = (long) bed.getZ() - root.getZ(),
        dy = (long) bed.getY() - root.getY();
    return Math.abs(dx) <= 4
        && Math.abs(dz) <= 4
        && Math.abs(dy) <= 3
        && (dx != 0 || dy != 0 || dz != 0);
  }

  private static BiosphereApi.Role role(String s) {
    for (var r : BiosphereApi.Role.values()) if (r.name().equals(s)) return r;
    return null;
  }

  private void attempt(ServerPlayer p) {
    var a = pending;
    if (a == null) return;
    if (!stillValid(p) || !editable()) {
      pending = null;
      feedback = "DENIED";
      return;
    }
    UUID op =
        new UUID(
            a.nonce().getMostSignificantBits(),
            a.nonce().getLeastSignificantBits() ^ Integer.toUnsignedLong(a.counter()));
    String reply;
    if (a.action() == ClimateWire.Action.SET_POOL) {
      var pool = opening.book().pool(a.option());
      reply =
          BiosphereApi.configure(p, op, opening.core(), a.revision(), pool.terrain(), pool.id());
    } else {
      reply =
          BiosphereApi.enroll(
              p,
              op,
              opening.core(),
              a.revision(),
              List.of(new BiosphereApi.Consent(a.bed(), Objects.requireNonNull(role(a.option())))));
    }
    if (BiosphereApi.WAITING.equals(reply) && p.level().getGameTime() - pendingSince < 200) {
      feedback = "WAITING_IO";
      return;
    }
    pending = null;
    feedback =
        reply.equals(BiosphereApi.WAITING)
            ? "RESYNC"
            : reply.equals("OK")
                ? (a.action() == ClimateWire.Action.ENROLL ? "BED_OK" : "CLIMATE_OK")
                : reply;
  }

  @Override
  public void broadcastChanges() {
    if (core != null
        && player instanceof ServerPlayer p
        && p.containerMenu == this
        && stillValid(p)) {
      long tick = p.level().getGameTime();
      if (pending != null && tick != lastRefresh) attempt(p);
      if (lastRefresh != tick && (tick % 3 == 0 || !feedback.equals(view.feedback()))) {
        var next = ClimateDesk.view(p, core, feedback);
        if (!next.equals(view)) {
          view = next;
          ServerPlayNetworking.send(
              p, new ClimateWire.Update(containerId, opening.nonce(), ++serial, view));
        }
        lastRefresh = tick;
      }
    }
    super.broadcastChanges();
  }

  @Override
  public boolean canDragTo(Slot slot) {
    return slot != getSlot(1) && super.canDragTo(slot);
  }

  @Override
  public ItemStack quickMoveStack(Player p, int index) {
    if (index < 0 || index >= slots.size() || !stillValid(p)) return ItemStack.EMPTY;
    Slot source = getSlot(index);
    ItemStack stack = source.getItem();
    if (stack.isEmpty() || !source.mayPickup(p)) return ItemStack.EMPTY;
    ItemStack original = stack.copy();
    boolean moved;
    boolean insertedSingle = false;
    if (index < 2) moved = moveItemStackTo(stack, 2, 38, true);
    else if (getSlot(0).getItem().isEmpty() && getSlot(0).mayPlace(stack)) {
      moved = moveItemStackTo(stack, 0, 1, false);
      insertedSingle = moved && !stack.isEmpty();
    } else if (index < 29) moved = moveItemStackTo(stack, 29, 38, false);
    else moved = moveItemStackTo(stack, 2, 29, false);
    if (!moved) return ItemStack.EMPTY;
    if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
    else source.setChanged();
    source.onTake(p, stack);
    // Vanilla repeats QUICK_MOVE while the original item remains. This action consumes
    // one key only; leave the remainder in its original slot rather than moving it to the hotbar.
    return insertedSingle ? ItemStack.EMPTY : original;
  }
}
