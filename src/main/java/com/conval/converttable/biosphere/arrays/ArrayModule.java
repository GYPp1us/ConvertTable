package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.core.mixin.EngineGuards;
import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.registry.*;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ArrayModule implements ModInitializer {
  public static final BlockEntityType<StoneEntity> STONE_ENTITY =
      Registry.register(
          BuiltInRegistries.BLOCK_ENTITY_TYPE,
          ConvertTable.id("ecology_stone"),
          new BlockEntityType<>(
              StoneEntity::new,
              Set.of(FrostRegistry.HASTE, FrostRegistry.WARD, FrostRegistry.BRAKE)));
  public static final BlockEntityType<HarvestEntity> HARVEST_ENTITY =
      Registry.register(
          BuiltInRegistries.BLOCK_ENTITY_TYPE,
          ConvertTable.id("venatus_vidima"),
          new BlockEntityType<>(HarvestEntity::new, Set.of(FrostRegistry.HARVESTER)));
  public static final MenuType<HarvestMenu> MENU =
      Registry.register(
          BuiltInRegistries.MENU,
          ConvertTable.id("venatus_vidima"),
          new MenuType<>(HarvestMenu::new, FeatureFlags.DEFAULT_FLAGS));
  private static final Map<ServerLevel, Map<BlockPos, CoreEntity>> ROOTS = new IdentityHashMap<>();

  static Collection<CoreEntity> roots(ServerLevel l) {
    return ROOTS.getOrDefault(l, Map.of()).values();
  }

  public void onInitialize() {
    ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(
        (be, l) -> {
          if (be instanceof CoreEntity c)
            ROOTS.computeIfAbsent(l, k -> new HashMap<>()).put(c.getBlockPos(), c);
        });
    ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register(
        (be, l) -> {
          if (be instanceof CoreEntity c) {
            var map = ROOTS.get(l);
            if (map != null) map.remove(c.getBlockPos(), c);
          }
        });
    ServerLifecycleEvents.SERVER_STOPPED.register(
        s -> ROOTS.keySet().removeIf(l -> l.getServer() == s));
  }

  static boolean allowed(ServerLevel l, UUID owner, BlockPos p) {
    return owner != null
        && l.getWorldBorder().isWithinBounds(p)
        && EngineGuards.all().stream().allMatch(g -> g.allows(l, owner, p));
  }

  // Storage links are capabilities for exactly the faces and container initially selected.
  // The live partner of a joined chest can change without the rod being used again.
  public static boolean endpointAllowed(
      ServerLevel level, UUID owner, BlockPos pos, ServerPlayer player) {
    if (!level.hasChunkAt(pos)
        || !allowed(level, owner, pos)
        || player != null && !player.mayInteract(level, pos)) return false;
    var state = level.getBlockState(pos);
    if (!(state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock)
        || state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE)
            == net.minecraft.world.level.block.state.properties.ChestType.SINGLE) return true;
    var other = net.minecraft.world.level.block.ChestBlock.getConnectedBlockPos(pos, state);
    return level.hasChunkAt(other)
        && allowed(level, owner, other)
        && (player == null || player.mayInteract(level, other));
  }

  public static boolean mayLink(
      ServerPlayer sp, HarvestEntity machine, BlockPos clicked, BlockPos first) {
    var l = sp.level();
    var origin = machine.getBlockPos();
    return sp.mayBuild()
        && !sp.isSpectator()
        && sp.isWithinBlockInteractionRange(clicked, 0)
        && endpointAllowed(l, sp.getUUID(), origin, sp)
        && endpointAllowed(l, sp.getUUID(), clicked, sp)
        && (first == null || endpointAllowed(l, sp.getUUID(), first, sp));
  }

  static boolean access(ServerPlayer s, StoneEntity a) {
    var l = s.level();
    var p = a.getBlockPos();
    return s.isAlive()
        && !s.isSpectator()
        && s.mayBuild()
        && a.getLevel() == l
        && l.hasChunkAt(p)
        && l.getBlockEntity(p) == a
        && s.isWithinBlockInteractionRange(p, 0)
        && s.mayInteract(l, p)
        && (a.installer() == null || s.getUUID().equals(a.installer()))
        && allowed(l, s.getUUID(), p);
  }

  static InteractionResult use(Level l, BlockPos pos, Player p, boolean toggle) {
    if (l.isClientSide()) return InteractionResult.SUCCESS;
    if (!(p instanceof ServerPlayer sp) || !(l.getBlockEntity(pos) instanceof StoneEntity a))
      return InteractionResult.FAIL;
    if (!access(sp, a)) {
      sp.sendOverlayMessage(
          net.minecraft.network.chat.Component.translatable("arrays.convert_table.denied"));
      return InteractionResult.FAIL;
    }
    if (a.installer() == null) a.placed(sp);
    if (toggle) a.toggle(sp);
    else if (a instanceof HarvestEntity h) sp.openMenu(h);
    else sp.sendOverlayMessage(a.status().label());
    return InteractionResult.SUCCESS_SERVER;
  }
}
