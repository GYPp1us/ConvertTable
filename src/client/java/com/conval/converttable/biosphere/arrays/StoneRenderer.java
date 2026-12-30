package com.conval.converttable.biosphere.arrays;

import com.conval.converttable.biosphere.registry.FrostBlock;
import com.example.converttable.ConvertTable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.*;
import net.fabricmc.fabric.api.client.model.loading.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.*;
import net.minecraft.client.renderer.block.dispatch.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/**
 * The client projects the accepted variants without ever changing a neighboring ecological bed. The
 * actual display stack is separate and relights with its surroundings.
 */
public final class StoneRenderer<T extends StoneEntity>
    implements BlockEntityRenderer<T, StoneRenderer.State> {
  private static final Map<String, ExtraModelKey<BlockStateModel>> KEYS = new HashMap<>();

  static void load() {
    Map.of(
            "lux_liosa",
            List.of("off", "on"),
            "recessus_flota",
            List.of("off", "slow", "frozen"),
            "vallum_herma",
            List.of("inactive", "active"),
            "venatus_vidima",
            List.of("idle", "working", "paused"))
        .forEach(
            (kind, variants) ->
                variants.forEach(
                    v -> {
                      String path = kind + "/" + v;
                      KEYS.put(path, ExtraModelKey.create(() -> path));
                    }));
    ModelLoadingPlugin.register(
        ctx ->
            KEYS.forEach(
                (path, key) ->
                    ctx.addModel(
                        key,
                        SimpleUnbakedExtraModel.blockStateModel(
                            ConvertTable.id("block/frost/" + path)))));
  }

  record Baked(BlockStateModel model, List<BlockStateModelPart> parts) {}

  private final Map<String, Baked> cache = new HashMap<>();
  private final ItemModelResolver resolver;

  StoneRenderer(BlockEntityRendererProvider.Context c) {
    resolver = c.itemModelResolver();
  }

  public static final class State extends BlockEntityRenderState {
    List<BlockStateModelPart> parts = List.of();
    ItemStackRenderState sample = new ItemStackRenderState();
    int yaw;
  }

  public State createRenderState() {
    return new State();
  }

  public void extractRenderState(
      T a, State s, float partial, Vec3 cam, ModelFeatureRenderer.CrumblingOverlay breaking) {
    BlockEntityRenderer.super.extractRenderState(a, s, partial, cam, breaking);
    var state = a.getBlockState();
    String kind = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(),
        path =
            kind
                + "/"
                + (kind.equals("vallum_herma")
                    ? a.visual().equals("on") ? "active" : "inactive"
                    : a.visual());
    var key = KEYS.get(path);
    if (key == null) key = KEYS.get(kind + (a instanceof HarvestEntity ? "/idle" : "/off"));
    s.parts = List.of();
    if (key != null) {
      var model =
          ((FabricModelManager) (Object) Minecraft.getInstance().getModelManager()).getModel(key);
      var baked = cache.get(path);
      if (baked == null || baked.model() != model) {
        var parts = new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(0), parts);
        baked = new Baked(model, List.copyOf(parts));
        cache.put(path, baked);
      }
      s.parts = baked.parts();
    }
    var facing =
        state.hasProperty(FrostBlock.FACING) ? state.getValue(FrostBlock.FACING) : Direction.NORTH;
    s.yaw =
        switch (facing) {
          case EAST -> -90;
          case SOUTH -> 180;
          case WEST -> 90;
          default -> 0;
        };
    s.sample = new ItemStackRenderState();
    if (a instanceof HarvestEntity h && !h.getItem(0).isEmpty())
      resolver.updateForTopItem(
          s.sample,
          h.getItem(0),
          ItemDisplayContext.FIXED,
          a.getLevel(),
          null,
          (int) a.getBlockPos().asLong());
  }

  public void submit(State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
    p.pushPose();
    p.translate(.5, 0, .5);
    p.rotateDegrees(Axis.YP, s.yaw);
    p.translate(-.5, 0, -.5);
    out.submitBlockModel(
        p,
        Sheets.cutoutBlockItemSheet(),
        s.parts,
        BlockModelRenderState.EMPTY_TINTS,
        s.lightCoords,
        OverlayTexture.NO_OVERLAY,
        0);
    if (!s.sample.isEmpty()) {
      p.translate(.5, .55, .37);
      p.rotateDegrees(Axis.YP, 180);
      p.scale(.28f, .28f, .28f);
      s.sample.submit(p, out, s.lightCoords, OverlayTexture.NO_OVERLAY, 0);
    }
    p.popPose();
  }
}
