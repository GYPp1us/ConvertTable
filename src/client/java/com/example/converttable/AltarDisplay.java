package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Immutable frame snapshot. Each visible stack sits above its actual interaction zone. */
record AltarDisplay(int kind, int rgb, double floor, double clock, WorldView view,
                    List<Offering> offerings, boolean inspecting, boolean detailed, int reserve) {
    private static final int[] COLORS = {0xffb956, 0xc39aff, 0x55e3de, 0xa993ff, 0xc4ebe2};
    private static final double[][] ZONES = {{.235,.235},{.765,.235},{.235,.765},{.765,.765},{.5,.5}};
    record Offering(int zone, ItemStackRenderState model) {}

    static AltarDisplay capture(BlockEntity entity, ItemModelResolver resolver, float partial, Vec3 camera) {
        WorldView view = ((WorldView.Source) entity).worldView();
        var mc = Minecraft.getInstance();
        int kind = entity instanceof ConversionTableBlockEntity t ? t.variantIndex()
            : entity instanceof CrystalTableBlockEntity ? 3 : 4;
        boolean near = camera.distanceToSqr(Vec3.atCenterOf(entity.getBlockPos())) < 24 * 24;
        boolean inspect = mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(entity.getBlockPos());
        List<Offering> models = new ArrayList<>();
        int reserve = 0;
        if (entity instanceof ConversionTableBlockEntity t) {
            item(models, 0, t.getItem(0), entity, resolver);
            item(models, 1, t.getItem(kind == 2 ? 3 : 1), entity, resolver);
            item(models, 2, t.getItem(2), entity, resolver);
            item(models, 3, t.getItem(4), entity, resolver);
            reserve = switch (kind) { case 0 -> t.getItem(1).getCount(); case 1 -> view.phase(); default -> view.souls(); };
        } else if (entity instanceof CatalystPedestalBlockEntity p) {
            item(models, 0, p.getItem(0), entity, resolver);
            item(models, 1, p.getItem(10), entity, resolver);
            for (int i = 1; i <= 9; i++) if (!p.getItem(i).isEmpty()) {
                item(models, 2, p.getItem(i), entity, resolver);
                break;
            }
        }
        if (view.target() != null) item(models, 4,
            new ItemStack(BuiltInRegistries.ITEM.getValue(view.target())), entity, resolver);
        return new AltarDisplay(kind, COLORS[kind], kind == 4 ? .53 : 1.035,
            entity.getLevel().getGameTime() + partial, view, List.copyOf(models), inspect,
            near && mc.options.particles().get().ordinal() < 2, reserve);
    }

    private static void item(List<Offering> list, int zone, ItemStack stack, BlockEntity entity, ItemModelResolver resolver) {
        if (stack.isEmpty()) return;
        var model = new ItemStackRenderState();
        resolver.updateForTopItem(model, stack, ItemDisplayContext.FIXED, entity.getLevel(), null, zone);
        list.add(new Offering(zone, model));
    }

    void submit(BlockEntityRenderState state, PoseStack pose, SubmitNodeCollector collector) {
        for (Offering offering : offerings) {
            boolean target = offering.zone == 4;
            double[] at = ZONES[offering.zone];
            pose.pushPose();
            pose.translate(at[0], floor + (target ? .55 : .16) + Math.sin(clock * .065 + offering.zone) * .016, at[1]);
            pose.rotateDegrees(Axis.YP, (float)(clock * (target ? .8 : .28) + 18 * offering.zone));
            pose.rotateDegrees(Axis.ZP, target ? 12F : 6F);
            float size = target ? .52F : .43F;
            pose.scale(size, size, size);
            offering.model.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (inspecting || view.processing() || view.running() || reserve > 0 || view.status() == 6) {
            collector.submitCustomGeometry(pose, RenderTypes.lightning(), (matrix, vertices) ->
                draw(new AuroraLines(matrix, vertices)));
        }
    }

    private void draw(AuroraLines pen) {
        Vec3 c = new Vec3(.5, floor, .5);
        double time = clock * .047;
        if (inspecting && kind != 3) {
            for (int i = 0; i < (kind == 2 ? 4 : 3); i++) {
                double[] p = ZONES[i];
                pen.ring(new Vec3(p[0], floor + .014, p[1]), .119, Math.PI / 4, AuroraLines.TAU,
                    4, .006, AuroraLines.color(new int[]{0x8ad6c1,0xe8c48b,0x98c9ed,0xdbafd7}[i],112));
            }
        }
        if (kind < 3 && reserve > 0) {
            int notches = Math.min(8, 1 + (int)(Math.log1p(reserve) / Math.log(kind == 2 ? 2.8 : 1.8)));
            for (int i = 0; i < notches; i++) {
                double a = -2.9 + i * .15;
                Vec3 dot = c.add(.47 * Math.cos(a), .025, .47 * Math.sin(a));
                pen.edge(dot, dot.add(0, .045, 0), .008, AuroraLines.color(rgb, 150));
            }
        }
        double fraction = view.maximum() > 0 ? Math.clamp((double)view.progress()/view.maximum(),0,1) : 0;
        boolean blocked = kind == 4 ? view.status() == 5 : kind < 3 && view.status() == 6;
        if (blocked) {
            for (int i=0;i<4;i++) pen.ring(c.add(0,.045,0), .44, i*Math.PI/2+.15, .85, 16, .014, 0xb8ff995c);
        }
        if (view.running()) {
            for (int i=0;i<3;i++) pen.ring(c, .45, i*AuroraLines.TAU/3 + time*.24, .33, 24, .009, AuroraLines.color(rgb, 100));
        }
        if (!view.processing()) return;
        pen.ring(c.add(0,.065,0), .405, -Math.PI/2, AuroraLines.TAU, 32, .005, AuroraLines.color(rgb, 48));
        pen.ring(c.add(0,.069,0), .405, -Math.PI/2, AuroraLines.TAU*fraction, 32, .012, AuroraLines.color(rgb, 184));
        if (!detailed) return;
        int rays = kind == 0 ? 4 : kind == 2 ? 3 : 6;
        for (int i=0; i<rays; i++) {
            double a = i*AuroraLines.TAU/rays;
            double pulse = (clock/32 + (double)i/rays) % 1;
            switch (kind) {
                case 0 -> {
                    Vec3 coal = c.add(Math.cos(a+.785)*.335, .025, Math.sin(a+.785)*.335);
                    pen.edge(coal.add(0,pulse*.20,0),coal.add(.016,.09+pulse*.22,0), .012*(1-pulse), AuroraLines.color(rgb, 160));
                }
                case 1, 2 -> {
                    double direction = kind == 1 ? 1 : -1;
                    for (int j=0;j<4;j++) {
                        double u=(j+pulse)/5, v=(j+1+pulse)/5;
                        Vec3 from=swirl(c,a + direction*time,u,kind);
                        Vec3 to=swirl(c,a + direction*time,v,kind);
                        pen.edge(from,to,.006,AuroraLines.color(rgb, 45+j*22));
                    }
                }
                default -> {
                    double r = (1-pulse)*.38;
                    Vec3 flake = c.add(r*Math.cos(a+time*.18),.045+.29*pulse,r*Math.sin(a+time*.18));
                    pen.crystal(flake,.018,.06,AuroraLines.color(rgb, 102));
                }
            }
        }
    }
    private static Vec3 swirl(Vec3 c, double a, double u, int kind) {
        double angle = a + u*(kind == 1 ? 1.65 : -1.35);
        double radius = (kind == 1 ? .35 : .27)*(1-.6*u);
        return c.add(Math.cos(angle)*radius, .07 + u*(kind==1?.37:.54), Math.sin(angle)*radius);
    }
}
