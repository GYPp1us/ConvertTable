package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.registry.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

public final class ClimateFrontDoorTest {
  static void check(boolean ok, String why) {
    if (!ok) throw new AssertionError(why);
  }

  @GameTest(maxTicks = 800)
  public void guardRealSlotsAndTransfers(GameTestHelper h) {
    var l = h.getLevel();
    var root = h.absolutePos(new BlockPos(0, 12, 0));
    var p = h.makeMockServerPlayerInLevel();
    p.setNoGravity(true);
    p.setPos(root.getX() + .5, root.getY(), root.getZ() + 2);
    p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FrostRegistry.WAND));
    var op = UUID.randomUUID();
    var escort = UUID.randomUUID();
    var run =
        new Object() {
          int stage;
          ClimateMenu menu;
          UUID id;
          ItemStack donated;
          long rev;
        };
    h.onEachTick(
        () -> {
          if (run.stage == 0) {
            String r = BiosphereApi.seed(p, op, escort, root);
            if (r.equals("WAITING_IO")) return;
            check(r.equals("OK"), "seed " + r);
            var box = (CoreEntity) l.getBlockEntity(root);
            run.id = box.coreId();
            var opening =
                new ClimateWire.Opening(
                    UUID.randomUUID(),
                    run.id,
                    root,
                    ClimateWire.Catalog.from(BiosphereApi.catalog(l)),
                    ClimateDesk.view(p, box, ""));
            run.menu = new ClimateMenu(41, p.getInventory(), opening, box);
            var m = run.menu;
            check(m.slots.size() == 38, "38 real slots");
            check(m.stillValid(p), "owner valid");
            var member = opening.book().pool(opening.view().pool()).members().getFirst();
            var v =
                net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(net.minecraft.resources.Identifier.parse(member.item()))
                    .orElseThrow()
                    .value();
            run.donated = new ItemStack(v, 4);
            run.donated.set(DataComponents.CUSTOM_NAME, Component.literal("Seed pouch"));
            p.getInventory().setItem(9, run.donated.copy());
            m.clicked(2, 0, ContainerInput.QUICK_MOVE, p);
            check(
                box.getItem(0).getCount() == 1 && p.getInventory().getItem(9).getCount() == 3,
                "split 1 from 4");
            check(
                ItemStack.isSameItemSameComponents(box.getItem(0), run.donated),
                "retain key components");
            // These are inventory fixtures, not claims of economic production.
            box.setItem(1, KeyCatalog.BOUGHBOUND_REVERIE.displayStack().copyWithCount(2));
            var cobble = new ItemStack(Items.COBBLESTONE, 3);
            m.setCarried(cobble.copy());
            m.clicked(1, 0, ContainerInput.PICKUP, p);
            check(
                box.getItem(1).getCount() == 2 && m.getCarried().getCount() == 3,
                "no direct input");
            p.getInventory().setItem(2, cobble.copy());
            m.clicked(1, 2, ContainerInput.SWAP, p);
            check(
                box.getItem(1).getCount() == 2 && p.getInventory().getItem(2).getCount() == 3,
                "no swap input");
            check(!m.canDragTo(m.getSlot(1)) && !m.getSlot(1).mayPlace(cobble), "no drag input");
            var other = h.makeMockServerPlayerInLevel();
            other.setNoGravity(true);
            other.setPos(p.position());
            check(!ClimateDesk.mayEdit(other, box), "independent visitor has no editing right");
            m.setCarried(ItemStack.EMPTY);
            run.rev = opening.view().revision();
            run.stage = 1;
            return;
          }
          var box = (CoreEntity) l.getBlockEntity(root);
          var s = BiosphereApi.inspect(l, run.id).orElseThrow();
          if (run.stage == 1) {
            if (s.key().isEmpty()) return;
            check(s.revision() > run.rev, "engine noticed real key");
            run.menu.clicked(0, 0, ContainerInput.PICKUP, p);
            check(
                box.getItem(0).isEmpty()
                    && ItemStack.isSameItemSameComponents(run.menu.getCarried(), run.donated),
                "retrieve exact key");
            l.setBlockAndUpdate(root.below(), Blocks.HOPPER.defaultBlockState());
            run.stage = 2;
            return;
          }
          var hopper = (HopperBlockEntity) l.getBlockEntity(root.below());
          if (!box.getItem(1).isEmpty()) return;
          check(hopper.getItem(0).getCount() == 2, "real hopper extracted both slates");
          check(s.key().isEmpty(), "unlock without consumption");
          System.out.println(
              "CLIMATE_GUARDS_PASS 38 slots; 4 named keys -> 3 + 1 -> exact return; wrong direct,"
                  + " swap, drag rejected; hopper=2");
          h.succeed();
        });
  }
}
