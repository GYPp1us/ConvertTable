package com.conval.converttable.biosphere.core;

import com.conval.converttable.biosphere.engine.CoreEntity;
import com.example.converttable.ConvertTable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.*;
import net.fabricmc.fabric.api.client.model.loading.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.*;
import net.minecraft.client.renderer.block.dispatch.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * The stone chassis is chunk-baked. Each moving surface is the accepted Blockbench geometry, lit
 * from its actual position; no mesh cuboid, duplicate static ring, bounds overlay or beam.
 */
public final class ArmillaryRenderer
    implements BlockEntityRenderer<CoreEntity, ArmillaryRenderer.State> {
  private static final Map<String, ExtraModelKey<BlockStateModel>> MODELS = new HashMap<>();
  private static final String[] PARTS = {"outer_ring", "meridian", "crystal", "crown"};

  public static void loadModels() {
    for (String variant :
        List.of(
            "idle",
            "expanding_cold",
            "expanding_temperate",
            "expanding_hot",
            "stable",
            "withering")) {
      for (var part : PARTS) {
        if (part.equals("crown") && !(variant.equals("stable") || variant.equals("withering")))
          continue;
        String name = variant + "/" + part;
        MODELS.put(name, ExtraModelKey.create(() -> name));
      }
    }
    ModelLoadingPlugin.register(
        ctx ->
            MODELS.forEach(
                (name, key) ->
                    ctx.addModel(
                        key,
                        SimpleUnbakedExtraModel.blockStateModel(
                            ConvertTable.id("block/frost/parts/origo_bjorda/" + name)))));
  }

  public static final class State extends BlockEntityRenderState {
    final List<List<BlockStateModelPart>> geometry = new ArrayList<>();
    double yaw, bob;
  }

  private record Cached(BlockStateModel model, List<BlockStateModelPart> parts) {}

  private final Map<ExtraModelKey<BlockStateModel>, Cached> baked = new IdentityHashMap<>();

  public ArmillaryRenderer(BlockEntityRendererProvider.Context ctx) {}

  public State createRenderState() {
    return new State();
  }

  public void extractRenderState(
      CoreEntity block,
      State s,
      float partial,
      Vec3 camera,
      ModelFeatureRenderer.CrumblingOverlay crumble) {
    BlockEntityRenderer.super.extractRenderState(block, s, partial, camera, crumble);
    var l = (ClientLevel) block.getLevel();
    var sample = ArmillaryClient.sample(l, block.getBlockPos());
    var style =
        sample == null
            ? new ArmillaryState.Appearance(ArmillaryState.Pose.IDLE, ArmillaryState.Hue.TEMPERATE)
            : sample.style();
    var mc = Minecraft.getInstance();
    var manager = (FabricModelManager) (Object) mc.getModelManager();
    double now = l.getGameTime() + partial;
    boolean motion = mc.options.screenEffectScale().get() > 0;
    s.yaw = sample == null || !motion ? 0 : sample.motion().angleAt(now) % 360;
    s.bob =
        motion && style.pose() == ArmillaryState.Pose.STABLE
            ? .014 * Math.sin((now % 160) * Math.PI / 80)
            : 0;
    s.geometry.clear();
    for (var part : PARTS) {
      var key = MODELS.get(style.resource() + "/" + part);
      if (key == null) {
        s.geometry.add(List.of());
        continue;
      }
      var model = manager.getModel(key);
      if (model == null) throw new IllegalStateException("Unbaked armillary " + key);
      var partCache = baked.get(key);
      if (partCache == null || partCache.model() != model) {
        var slices = new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(0), slices);
        partCache = new Cached(model, List.copyOf(slices));
        baked.put(key, partCache);
      }
      s.geometry.add(partCache.parts());
    }
  }

  public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
    for (int i = 0; i < s.geometry.size(); i++) {
      var parts = s.geometry.get(i);
      if (parts.isEmpty()) continue;
      pose.pushPose();
      if (i < 2) {
        pose.translate(.5, .5, .5);
        pose.rotateDegrees(Axis.YP, (float) (s.yaw * (i == 0 ? 1 : -.64)));
        pose.translate(-.5, -.5, -.5);
      }
      if (i == 3) pose.translate(0, s.bob, 0);
      out.submitBlockModel(
          pose,
          Sheets.cutoutBlockItemSheet(),
          parts,
          BlockModelRenderState.EMPTY_TINTS,
          s.lightCoords,
          OverlayTexture.NO_OVERLAY,
          0);
      pose.popPose();
    }
  }
}
