package com.conval.converttable.biosphere.altar;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** Three independent, softly turning *actual* offerings, using the surrounding light. */
public final class AltarRenderer implements BlockEntityRenderer<AltarEntity, AltarRenderer.State> {
    private final ItemModelResolver resolver;

    AltarRenderer(BlockEntityRendererProvider.Context c) {
        resolver = c.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState[] slots = {
            new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState()
        };
        double time;
    }

    public State createRenderState() {
        return new State();
    }

    public void extractRenderState(
            AltarEntity a,
            State s,
            float partial,
            Vec3 cam,
            ModelFeatureRenderer.CrumblingOverlay crumble) {
        BlockEntityRenderer.super.extractRenderState(a, s, partial, cam, crumble);
        s.time = Math.floorMod(a.getLevel().getGameTime(), 3600L) + partial;
        for (int i = 0; i < 3; i++) {
            s.slots[i] = new ItemStackRenderState();
            resolver.updateForTopItem(
                    s.slots[i],
                    a.getItem(i),
                    ItemDisplayContext.FIXED,
                    a.getLevel(),
                    null,
                    (int) a.getBlockPos().asLong() + i);
        }
    }

    public void submit(
            State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState cam) {
        for (int i = 0; i < 3; i++)
            if (!s.slots[i].isEmpty()) {
                pose.pushPose();
                pose.translate(
                        .23 + .27 * i,
                        (i == 1 ? 1.04 : .94) + .023 * Math.sin(s.time * Math.PI / 60 + i * 1.9),
                        .5);
                pose.rotateDegrees(Axis.YP, (float) (s.time * .4 + i * 70));
                pose.rotateDegrees(Axis.XP, i == 1 ? 24 : 62);
                pose.scale(.35F, .35F, .35F);
                s.slots[i].submit(pose, collector, s.lightCoords, OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
            }
    }
}
