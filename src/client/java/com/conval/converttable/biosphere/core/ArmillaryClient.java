package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.CoreEntity;
import com.conval.converttable.biosphere.registry.FrostRegistry;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ArmillaryClient implements ClientModInitializer {
  private static ClientLevel world;
  private static final Map<Long, ArmillaryState.Signal> poses = new HashMap<>();

  static ArmillaryState.Signal sample(ClientLevel l, BlockPos pos) {
    return l == world ? poses.get(pos.asLong()) : null;
  }

  private static void world(ClientLevel l) {
    if (world != l) {
      world = l;
      poses.clear();
    }
  }

  public void onInitializeClient() {
    ArmillaryRenderer.loadModels();
    var type =
        (BlockEntityType<CoreEntity>)
            BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(
                com.example.converttable.ConvertTable.id("origo_bjorda"));
    if (type == null) throw new IllegalStateException("Missing ecology block entity");
    BlockEntityRenderers.register(
        (WritableRegistry<BlockEntityRendererProvider<?, ?>>)
            BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
        type,
        ArmillaryRenderer::new);
    MenuScreens.register(
        (WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN,
        ClimateDesk.MENU,
        ClimateScreen::new);
    ClientPlayNetworking.registerGlobalReceiver(
        ClimateWire.Update.TYPE,
        (u, ctx) -> {
          if (ctx.player().containerMenu instanceof ClimateMenu m) m.receive(u);
        });
    ClientPlayNetworking.registerGlobalReceiver(
        ArmillaryState.Signal.TYPE,
        (s, ctx) -> {
          var l = ctx.client().level;
          if (l == null || !s.dimension().equals(l.dimension().identifier().toString())) return;
          world(l);
          long key = s.pos().asLong();
          var old = poses.get(key);
          if (old == null || s.sampleTick() >= old.sampleTick()) poses.put(key, s);
        });
    ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register(
        (be, l) -> {
          if (l == world && be instanceof CoreEntity) poses.remove(be.getBlockPos().asLong());
        });
    ClientChunkEvents.CHUNK_UNLOAD.register(
        (l, c) -> {
          if (l == world)
            poses
                .keySet()
                .removeIf(
                    k ->
                        (BlockPos.getX(k) >> 4) == c.getPos().x()
                            && (BlockPos.getZ(k) >> 4) == c.getPos().z());
        });
    ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> world(null));
    ClientTickEvents.END_LEVEL_TICK.register(
        l -> {
          world(l);
          var mc = Minecraft.getInstance();
          if (mc.player == null
              || mc.options.particles().get() == ParticleStatus.MINIMAL
              || mc.options.screenEffectScale().get() == 0) return;
          long now = l.getGameTime();
          for (var s : poses.values()) {
            var p = s.pos();
            var pose = s.style().pose();
            if (pose != ArmillaryState.Pose.EXPANDING && pose != ArmillaryState.Pose.WITHERING)
              continue;
            int period = pose == ArmillaryState.Pose.WITHERING ? 49 : 37;
            if (Math.floorMod(now + p.asLong(), period) != 0
                || mc.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p)) > 24 * 24
                || !l.hasChunkAt(p)
                || !(l.getBlockEntity(p) instanceof CoreEntity)) continue;
            boolean ash = pose == ArmillaryState.Pose.WITHERING;
            var typeId = ash ? "cinder_drift" : "frost_shard";
            l.addParticle(
                FrostRegistry.PARTICLES.get(typeId),
                p.getX() + .5 + (l.getRandom().nextDouble() - .5) * .28,
                p.getY() + .72,
                p.getZ() + .5 + (l.getRandom().nextDouble() - .5) * .28,
                0,
                ash ? .013 : .019,
                0);
          }
        });
  }
}
