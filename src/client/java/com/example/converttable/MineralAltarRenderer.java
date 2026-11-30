package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

final class MineralAltarRenderer<T extends BlockEntity> implements BlockEntityRenderer<T, MineralAltarRenderer.State> {
    private final ItemModelResolver resolver;
    MineralAltarRenderer(BlockEntityRendererProvider.Context context) { resolver = context.itemModelResolver(); }
    static final class State extends BlockEntityRenderState { AltarDisplay display; }
    public State createRenderState() { return new State(); }
    public void extractRenderState(T entity, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity,state,partial,camera,overlay);
        state.display = AltarDisplay.capture(entity,resolver,partial,camera);
    }
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        state.display.submit(state,pose,collector);
    }
}
