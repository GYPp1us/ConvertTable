package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

/** The low cradle displays catalyst, reusable original and product above their physical sockets. */
public final class CatalystPedestalRenderer implements BlockEntityRenderer<CatalystPedestalBlockEntity, CatalystPedestalRenderer.State> {
    private final ItemModelResolver resolver;
    public CatalystPedestalRenderer(BlockEntityRendererProvider.Context context) { resolver = context.itemModelResolver(); }
    public static final class State extends BlockEntityRenderState { private AltarDisplay display; }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(CatalystPedestalBlockEntity entity, State state, float partialTick,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderer.super.extractRenderState(entity,state,partialTick,camera,crumbling);
        state.display = AltarDisplay.capture(entity,resolver,partialTick,camera);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        state.display.submit(state,pose,collector);
    }
    @Override public boolean shouldRenderOffScreen() { return true; }
}
