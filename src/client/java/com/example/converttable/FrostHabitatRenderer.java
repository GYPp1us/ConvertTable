package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** The three physical seed clusters count the harvest. A successful rite briefly raises a snow crystal above its roots. */
public final class FrostHabitatRenderer implements BlockEntityRenderer<FrostHabitatBlockEntity,FrostHabitatRenderer.State> {
    private static final Identifier GRAIN = ConvertTable.id("textures/entity/frost_lattice.png");

    FrostHabitatRenderer(BlockEntityRendererProvider.Context context) {}
    static final class State extends BlockEntityRenderState {
        int stage, stock;
        double time, riteAge;
        float riteYaw;
        boolean near, wet, warm;
        CanopyAurora canopy;
    }
    public State createRenderState() { return new State(); }
    public void extractRenderState(FrostHabitatBlockEntity habitat,State s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(habitat,s,partial,camera,overlay);
        s.stage=habitat.stage();
        s.stock=habitat.condensates();
        s.wet=habitat.wet();
        s.warm=habitat.warm();
        long tick=habitat.getLevel().getGameTime();
        s.time=tick+partial+Math.floorMod(habitat.getBlockPos().asLong(),193);
        s.riteAge=habitat.riteStartedAt()<0 ? -1 : tick+partial-habitat.riteStartedAt();
        s.riteYaw=habitat.riteYaw();
        s.near=camera.distanceToSqr(Vec3.atCenterOf(habitat.getBlockPos()))<576 && Minecraft.getInstance().options.particles().get().ordinal()<2;
        s.canopy = s.near && s.stage==4 && habitat.wildlife() && habitat.bushPosition()!=null && habitat.treePosition()!=null
            ? new CanopyAurora(Vec3.atBottomCenterOf(habitat.bushPosition().subtract(habitat.getBlockPos())),
                Vec3.atBottomCenterOf(habitat.treePosition().subtract(habitat.getBlockPos())), habitat.getLevel().getSkyDarken()) : null;
    }

    public void submit(State s,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) {
        final int stage=s.stage, stock=s.stock;
        final double time=s.time, rite=s.riteAge;
        final boolean detailed=s.near, warm=s.warm, wet=s.wet;
        final CanopyAurora canopy=s.canopy;
        final int light=(s.lightCoords & 0x00ff0000) | Math.max(s.lightCoords & 0xff, 12<<4);
        // This is regular alpha compositing with a hand-shaded material, not the additive lightning pass.
        // Entity cutout alone also applies directional lighting, turning blue facets to near-black at dusk.
        var material=RenderTypes.entityTranslucentEmissive(GRAIN);
        collector.submitCustomGeometry(pose,material,(matrix,buffer)->{
            var ice=new FrostVoxels(matrix,buffer,light);
            if (canopy!=null) canopy.draw(time,ice);
            if (wet) {
                int step=(int)(time/6)%5;
                ice.box(2+step,16.19,11-step,2,.41,1,0x61adbc);
            }
            if (warm && detailed) ice.box(12,17+(int)(time/8)%4,4,1,1,1,0xc39962);
            if (stage==5 && detailed) {
                for (int i=0;i<3;i++) {
                    int lift=(int)(time/7+i*2)%7;
                    ice.box(3+i*4,17+lift,4+i*3,.85,1.1,.85,lift<3?0xab665e:0x593e54);
                }
            }
            for (int i=0; i<stock; i++) {
                double a=time*.022+i*(Math.PI*2/3);
                double x=8+5*Math.cos(a), y=19.6+.66*Math.sin(a*2), z=8+5*Math.sin(a);
                seed(ice,x,y,z);
            }
            if (rite>=0 && rite<45) {
                int spread=3+Math.min(9,(int)(rite*.7));
                for (int i=0;i<8;i++) {
                    double a=i*Math.PI/4;
                    ice.box(7+Math.round(spread*Math.cos(a)),16.5,7+Math.round(spread*Math.sin(a)),2,1,2,
                        i%2==0?0x85bfbf:0x9589ad);
                    if (rite<21) ice.box(7+Math.round(spread*.57*Math.cos(a)),17+rite*.34,7+Math.round(spread*.57*Math.sin(a)),1,2,1,0x549ca2);
                }
            }
        });
        if (rite<0 || rite>=45) return;
        pose.pushPose();
        pose.translate(.5,1.38+Math.min(1,rite/16)*.84,.5);
        pose.rotateDegrees(Axis.YP,s.riteYaw+(float)(Math.sin(rite*.11)*7));
        float scale=(float)(.58+.42*Math.min(1,rite/7));
        pose.scale(scale,scale,scale);
        collector.submitCustomGeometry(pose,material,(matrix,buffer)->RiteDendrite.heart(new FrostVoxels(matrix,buffer,0xf000f0)));
        final double reach=Math.min(13.3,Math.min(2+rite*1.7,(45-rite)*1.08));
        for(int arm=0;arm<6;arm++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.ZP,arm*60);
            boolean lightSide=arm%2==0;
            collector.submitCustomGeometry(pose,material,(matrix,buffer)->
                RiteDendrite.arm(new FrostVoxels(matrix,buffer,0xf000f0),reach,lightSide));
            pose.popPose();
        }
        pose.popPose();
    }

    private static void seed(FrostVoxels ice,double x,double y,double z) {
        ice.box(x-1.7,y,z-1.15,3.4,1.85,2.3,0x406878);
        ice.box(x-1.15,y+1.75,z-1,2.3,2.25,2,0x69a9ad);
        ice.box(x-.7,y+4,z-.6,1.4,1.15,1.2,0xbddacb);
        ice.box(x-2.15,y+.85,z-.6,1,1.65,1.25,0x79b79d);
        ice.box(x+1.25,y+1.5,z-.5,1.15,1.7,1.2,0x957ca6);
        ice.box(x-.55,y+1.76,z+1.03,1.1,1.4,.42,0xd4a259);
    }
}
