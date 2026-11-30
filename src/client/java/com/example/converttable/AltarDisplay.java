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
                    List<Offering> offerings, boolean showReference, boolean inspecting, boolean near, boolean detailed, int reserve) {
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
        boolean showReference = view.target() != null && !TuningOrbit.activeAt(entity.getBlockPos());
        if (showReference) item(models, 4,
            new ItemStack(BuiltInRegistries.ITEM.getValue(view.target())), entity, resolver);
        return new AltarDisplay(kind, COLORS[kind], kind == 4 ? .53 : 1.035,
            entity.getLevel().getGameTime() + partial, view, List.copyOf(models), showReference, inspect, near,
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
            double height = target ? .66 : .16 + Math.sin(clock * .065 + offering.zone) * .016;
            pose.translate(at[0], floor + height, at[1]);
            pose.rotateDegrees(Axis.YP, target ? 28F : (float)(clock * .28 + 18 * offering.zone));
            pose.rotateDegrees(Axis.ZP, target ? 0F : 6F);
            float size = target ? .32F : .43F;
            pose.scale(size, size, size);
            offering.model.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (!near && !inspecting && !view.processing() && !blocked()) return;
        var sprite = InlayMesh.sprite();
        pose.pushPose();
        pose.translate(0, floor, 0);
        pose.scale(1/16F, 1/16F, 1/16F);
        collector.submitCustomGeometry(pose, RenderTypes.cutoutMovingBlock(), (matrix, vertices) ->
            draw(new InlayMesh(matrix, vertices, sprite, state.lightCoords)));
        pose.popPose();
    }

    private static final int[] CASINGS = {0x73503d,0x795e90,0x325763,0x665b82,0x557368};
    private static final int[] TRIM = {0xf4bd61,0xd4b1ff,0x95e1cb,0xc6a5f1,0xb8e0b8};
    private static final int[] SOCKET_COLORS = {0x81c7ad,0xefba72,0x90c7eb,0xe1a2b1};
    // Walk the gauge clockwise around all four sides, in integer model pixels.
    private static final int[][] GAUGE = {{2,1},{5,1},{8,1},{11,1},{14,1},{15,4},{15,7},{15,10},
        {15,13},{14,15},{11,15},{8,15},{5,15},{2,15},{1,12},{1,9},{1,6},{1,3}};

    private boolean blocked() { return kind == 4 ? view.status() == 5 : kind < 3 && view.status() == 6; }

    private void draw(InlayMesh m) {
        int metal = CASINGS[kind], gleam = TRIM[kind];
        if (near || inspecting) {
            hardware(m,metal,gleam);
            if (kind != 3) {
                productTrack(m);
                if (showReference) sampleHolder(m);
            }
        }
        if (inspecting && kind != 3) {
            for (int i=0; i<(kind == 2 ? 4 : 3); i++) {
                double x=16*ZONES[i][0], z=16*ZONES[i][1];
                m.box(x-1.5,.34,z+1.5,1.1,.48,1.1,SOCKET_COLORS[i],InlayMesh.ENAMEL,9);
                m.box(x+1.5,.34,z-1.5,1.1,.48,1.1,SOCKET_COLORS[i],InlayMesh.ENAMEL,9);
            }
        }
        double progress = view.maximum()>0 ? Math.clamp((double)view.progress()/view.maximum(),0,1) : 0;
        if (view.processing() || blocked() || view.running()) {
            int completed = (int)Math.floor(progress * GAUGE.length);
            int limit = detailed || inspecting ? GAUGE.length : 8;
            for (int i=0; i<limit; i++) {
                int j=i*GAUGE.length/limit, x=GAUGE[j][0], z=GAUGE[j][1];
                boolean lit = j < completed;
                double scale=kind==4?.77:1;
                m.box(8+(x-8)*scale,.13,8+(z-8)*scale,(x==1||x==15)?.72:1.3,.43,(z==1||z==15)?.72:1.3,
                    lit ? blocked()?0xfec16d:gleam : metal, lit?InlayMesh.FACET:InlayMesh.SHALE,lit?13:5);
            }
        }
        if (blocked()) {
            outletGate(m);
            return;
        }
        if (view.processing() && detailed) work(m,gleam);
    }

    private void outletGate(InlayMesh m) {
        double front = kind == 4 ? 14 : 16;
        double left = kind == 4 ? 2 : 0;
        double center = left + 3.8;
        int rust = 0xb64d31, iron = 0x41404a, dark = 0x342b33, amber = 0xffb63d;

        // A folded shoe grips the southwest corner. The short pin descends along the left return,
        // leaving the station's central front ornament and the occupied item socket exposed.
        m.box(left+.55,-1.50,front-.55,1.42,2.14,2.76,iron,InlayMesh.CAST,6);
        m.box(left-.05,-3.25,front-1.20,.72,3.10,1.55,rust,InlayMesh.CAST,8);
        m.box(left-.34,-2.82,front-1.18,.40,.91,.90,0xf2c497,InlayMesh.CAST,8);
        m.box(left+6.87,-1.39,front-.39,1.33,1.98,2.26,iron,InlayMesh.CAST,7);
        m.box(center,.14,front-.42,7.28,.76,1.48,rust,InlayMesh.CAST,8);

        // This low horizontal blade sits on the front apron, with an amber warning face and
        // broad stepped black teeth wrapping onto its top so the lowered gate reads from either height.
        m.box(center,-1.76,front+.27,7.60,2.79,.85,dark,InlayMesh.SHALE,5);
        m.box(center,-1.48,front+.71,7.15,2.24,.54,amber,InlayMesh.ENAMEL,13);
        m.box(center,.76,front+.34,7.15,.28,1.28,0xffcf65,InlayMesh.ENAMEL,12);
        for (int i=0; i<3; i++) {
            double x=left+.91+i*2.18;
            for (int row=0; row<3; row++) {
                m.box(x+.33*row,-1.48+.745*row,front+1.00,1.08,.745,.16,dark,InlayMesh.SHALE,5);
            }
            m.box(x+.82,1.04,front+.30,1.09,.13,1.25,dark,InlayMesh.SHALE,5);
        }
    }

    private void sampleHolder(InlayMesh m) {
        // Two nickel-silver retaining corners sit just outside the smaller reference, above its dark foot.
        m.box(8,7.37,8,3.55,.53,2.54,0x52545a,InlayMesh.SHALE,5);
        for (int side=-1; side<=1; side+=2) {
            double x=8+side*1.94, z=8-side*1.38;
            m.box(x-side*.38,7.79,z,1.39,.49,.64,0xa59b88,InlayMesh.CAST,7);
            m.box(x,7.79,z+side*.72,.64,.49,.80,0xa59b88,InlayMesh.CAST,7);
            m.box(x,8.28,z,.62,.74,.62,0xe2dabd,InlayMesh.ENAMEL,10);
        }
    }

    private void productTrack(InlayMesh m) {
        // The recessed bed runs from the centre wheel to the southwest outlet, including on the low cradle.
        for (int i=0; i<5; i++) {
            double x=8.1-i*.89, z=8.25+i*.86;
            m.box(x,.20,z,1.65,.36,.86,0x514b53,InlayMesh.SHALE,5);
            m.box(x+.72,.33,z+.72,.65,.40,.65,i==0?0xead9a9:0x8d9c9a,InlayMesh.CAST,7);
        }
        for (int sign=-1; sign<=1; sign+=2) {
            m.box(3.87+sign*1.43,.25,12.21+sign*1.43,1.18,.61,1.18,0xacb5a2,InlayMesh.CAST,8);
        }
    }

    private void hardware(InlayMesh m,int metal,int gleam) {
        if (kind==0) { // Dovetailed brass shoes and a firebrick vent with broad black apertures.
            for (int x : new int[]{1,15}) for (int z : new int[]{1,15}) {
                m.box(x,-1,z,2.35,1.4,2.35,metal,InlayMesh.CAST,6);
                m.box(x,.4,z,1.25,.62,1.25,gleam,InlayMesh.CAST,9);
            }
            for (int side=-1;side<=1;side+=2) {
                double z=8+8.02*side;
                m.box(8,-4.75,z,7.6,2.65,.48,0xb48453,InlayMesh.CAST,8);
                for (int x=6;x<=10;x+=2) m.box(x,-4.30,z+.28*side,.86,1.55,.22,0x472e2e,InlayMesh.SHALE,4);
            }
        } else if (kind==1) { // Segmented pale ceramic shoulders with a deep aubergine lip.
            for (int z : new int[]{1,15}) {
                m.box(8,-1.35,z,6.6,1.15,1.5,metal,InlayMesh.SHALE,6);
                m.box(6.15,-.2,z,2.4,.60,1.35,0xead6d0,InlayMesh.ENAMEL,8);
                m.box(9.85,-.2,z,2.4,.60,1.35,0xc99cd5,InlayMesh.ENAMEL,8);
            }
            for (int side=-1;side<=1;side+=2) {
                double z=8+8.05*side;
                m.box(8,-5.35,z,5.85,3.55,.55,0x7c6688,InlayMesh.SHALE,6);
                m.box(7.1,-4.98,z+.23*side,2.85,2.46,.4,0xd8c4c3,InlayMesh.ENAMEL,8);
                m.box(9.65,-4.71,z+.24*side,1.55,2.13,.43,0xae8fc4,InlayMesh.ENAMEL,8);
                m.box(8.82,-4.49,z+.3*side,.62,1.31,.38,0xa66dcc,InlayMesh.FACET,11);
            }
        } else if (kind==2) { // Sculk pores are split by polished bone teeth.
            for (int x : new int[]{1,15}) {
                m.box(x,-1.8,8,1.5,1.8,6.6,0x264b52,InlayMesh.SHALE,7);
                for (int z : new int[]{6,10}) m.box(x,-.12,z,1.4,.76,1.25,0xc8c6a2,InlayMesh.FACET,7);
                m.box(x,-.08,8,.86,.52,1.45,0x57c7be,InlayMesh.ENAMEL,12);
            }
            for(int z : new int[]{0,16}) for(int x : new int[]{5,11}) {
                m.box(x,-4.7,z,1.65,2.85,.63,0xb0b995,InlayMesh.FACET,7);
                m.box(x,-5.65,z,.86,1.12,.60,0x668e85,InlayMesh.SHALE,8);
            }
        } else if (kind==3) { // Basalt with cut amethyst windows on two exposed sides.
            for (int z : new int[]{0,16}) {
                m.box(8,-4,z,6.9,2.65,.52,0x54455f,InlayMesh.SHALE,5);
                m.box(8,-3.72,z,4.8,1.92,.62,0x9d83c3,InlayMesh.FACET,8);
                m.box(7.6,-3.47,z,2.45,.83,.7,gleam,InlayMesh.FACET,11);
            }
        } else { // A low cradle with raised quartz stops; the two real offerings remain above their sockets.
            for (double x : new double[]{2.5,13.5}) {
                m.box(x,-.95,8,1.75,1.03,7.6,metal,InlayMesh.CAST,6);
                for (int z : new int[]{5,11}) m.box(x,.08,z,1.25,.63,1.5,gleam,InlayMesh.FACET,9);
            }
        }
        if (reserve > 0 && kind < 3) {
            int count=Math.min(5,1+(int)(Math.log1p(reserve)/Math.log(kind==2?3.3:2)));
            for (int n=0;n<count;n++) m.box(2.1+2.2*n,-2.05,-.13,.95,.8,.42,gleam,InlayMesh.ENAMEL,11);
        }
    }

    private void work(InlayMesh m,int gleam) {
        int step=(int)Math.floor(clock/3);
        for (int i=0; i<4; i++) {
            int age=Math.floorMod(step+i*2,8);
            int signX=(i&1)==0 ? -1 : 1, signZ=i<2 ? -1 : 1;
            if (kind==0) {
                double x=8+signX*(4-age/4), z=8+signZ*4;
                m.box(x,1+age*.78,z,.72+(.18*(age%2)),1.3,.72,age<4?0xff9b4b:0xffda85,InlayMesh.FACET,15);
            } else if (kind==1) {
                int[] steps={0,1,2,2,3,3,4,4};
                double x=8+signX*(5-steps[age]),z=8+signZ*(1+steps[(age+2)%8]);
                m.box(x,.75+age*.76,z,1.2,.84,1.2,age<5?0xa878d5:0xeac8ff,InlayMesh.FACET,14);
            } else if (kind==2) {
                double k=5-age*.53, y=.45+age*.61;
                m.box(8+signX*k,y,8+signZ*k,.85,1.85,.85,age<4?0x3ea2a7:0x99ebc7,InlayMesh.FACET,14);
                if(age==3 || age==6) m.box(8+signX*(k+.54),y+1.2,8+signZ*k,.75,.66,.7,0xa2e8c6,InlayMesh.ENAMEL,13);
            } else {
                double x=8+signX*(5-age*.45), z=8+signZ*(5-age*.45), h=.7+age*.44;
                m.box(x,h,z,1.12,1.7,1.12,gleam,InlayMesh.FACET,12);
                m.box(x,h+1.7,z,.68,.62,.68,kind==3?0xe3cefc:0xe3f7cf,InlayMesh.FACET,14);
            }
        }
    }
}
