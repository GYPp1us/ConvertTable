package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.core.mixin.EngineGuards;
import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.menu.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;

public final class ClimateDesk implements ModInitializer {
  public static final ExtendedMenuType<ClimateMenu, ClimateWire.Opening> MENU =
      Registry.register(
          BuiltInRegistries.MENU,
          ConvertTable.id("origo_bjorda"),
          new ExtendedMenuType<>(ClimateMenu::new, ClimateWire.Opening.CODEC));

  public static MutableComponent text(String key, Object... args) {
    return Component.translatable("climate.convert_table." + key, args);
  }

  static boolean inReach(ServerPlayer p, CoreEntity core) {
    var l = p.level();
    var pos = core.getBlockPos();
    return core.getLevel() == l
        && !core.isRemoved()
        && p.isAlive()
        && l.hasChunkAt(pos)
        && l.getBlockEntity(pos) == core
        && l.getWorldBorder().isWithinBounds(pos)
        && p.isWithinBlockInteractionRange(pos, 0)
        && p.mayInteract(l, pos);
  }

  static boolean mayEdit(ServerPlayer p, CoreEntity core) {
    return inReach(p, core)
        && !p.isSpectator()
        && p.mayBuild()
        && p.getUUID().equals(core.owner())
        && EngineGuards.all().stream()
            .allMatch(g -> g.allows(p.level(), p.getUUID(), core.getBlockPos()));
  }

  static ClimateWire.View view(ServerPlayer p, CoreEntity core, String feedback) {
    var l = p.level();
    return BiosphereApi.inspect(l, core.coreId())
        .map(s -> ClimateWire.View.from(s, mayEdit(p, core), feedback))
        .orElseGet(() -> ClimateWire.View.unavailable(BiosphereApi.health(l)));
  }

  @Override
  public void onInitialize() {
    PayloadTypeRegistry.serverboundPlay()
        .register(ClimateWire.Request.TYPE, ClimateWire.Request.CODEC);
    PayloadTypeRegistry.clientboundPlay()
        .register(ClimateWire.Update.TYPE, ClimateWire.Update.CODEC);
    PayloadTypeRegistry.clientboundPlay()
        .register(ArmillaryState.Signal.TYPE, ArmillaryState.Signal.CODEC);
    ServerPlayNetworking.registerGlobalReceiver(
        ClimateWire.Request.TYPE,
        (msg, ctx) -> {
          if (ctx.player().containerMenu instanceof ClimateMenu m) m.act(ctx.player(), msg);
        });
    ArmillaryState.register();
    UseBlockCallback.EVENT.register(
        (p, l, hand, hit) -> {
          var at = hit.getBlockPos();
          if (!l.getBlockState(at).is(FrostRegistry.CORE) || hand != InteractionHand.MAIN_HAND)
            return InteractionResult.PASS;
          // Sneak + wand is the separately owned retirement flow. Let vanilla finish item use.
          if (p.isShiftKeyDown()
              && (p.getMainHandItem().is(FrostRegistry.WAND)
                  || p.getOffhandItem().is(FrostRegistry.WAND))) return InteractionResult.PASS;
          if (l.isClientSide()) return InteractionResult.SUCCESS;
          if (!(p instanceof ServerPlayer sp)
              || !(l.getBlockEntity(at) instanceof CoreEntity core)
              || !inReach(sp, core)) return InteractionResult.FAIL;
          if (core.coreId() == null || BiosphereApi.inspect(sp.level(), core.coreId()).isEmpty()) {
            sp.sendOverlayMessage(text("unready"));
            return InteractionResult.SUCCESS;
          }
          open(sp, core);
          return InteractionResult.SUCCESS;
        });
  }

  static void open(ServerPlayer sp, CoreEntity core) {
    var info =
        new ClimateWire.Opening(
            UUID.randomUUID(),
            core.coreId(),
            core.getBlockPos(),
            ClimateWire.Catalog.from(BiosphereApi.catalog(sp.level())),
            view(sp, core, ""));
    sp.openMenu(
        new ExtendedMenuProvider<ClimateWire.Opening>() {
          public ClimateWire.Opening getScreenOpeningData(ServerPlayer player) {
            return info;
          }

          public Component getDisplayName() {
            return KeyCatalog.ORIGO_BJORDA.title();
          }

          public ClimateMenu createMenu(int id, Inventory inv, Player p) {
            return new ClimateMenu(id, inv, info, core);
          }
        });
  }
}
