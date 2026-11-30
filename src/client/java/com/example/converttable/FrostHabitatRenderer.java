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
        // The opaque beacon material writes depth and takes its colour from our individual carved faces.
        var material=RenderTypes.beaconBeam(GRAIN,false);
        collector.submitCustomGeometry(pose,material,(matrix,buffer)->{
            var ice=new FrostVoxels(matrix,buffer);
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
                seed(ice,x,y,z,i);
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
        collector.submitCustomGeometry(pose,material,(matrix,buffer)->RiteDendrite.heart(new FrostVoxels(matrix,buffer),rite));
        for(int arm=0;arm<6;arm++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.ZP,arm*60);
            final int branch=arm;
            double reach=Math.max(0,Math.min(13.3,Math.min(2+rite*1.7,(45-rite-(arm%3)*2.0)*1.14)));
            collector.submitCustomGeometry(pose,material,(matrix,buffer)->
                RiteDendrite.arm(new FrostVoxels(matrix,buffer),reach,rite,branch));
            pose.popPose();
        }
        pose.popPose();
    }

    private static void seed(FrostVoxels ice,double x,double y,double z,int index) {
        if(index==0) {
            // A flat, unfurled rosette with one low pearl nestled inside.
            ice.box(x-1.75,y,z-1.35,3.5,.85,2.7,0x497d76);
            ice.box(x-2.45,y+.6,z-.72,1.56,1.06,1.4,0x84c5a9);
            ice.box(x+.58,y+.63,z+.06,1.73,1.14,1.22,0xa1c7b2);
            ice.box(x-.62,y+.72,z-.77,1.28,1.32,1.41,0xc3d7b8);
        } else if(index==1) {
            // An open seam divides these unequal lavender and glacial-blue points.
            ice.box(x-1.71,y,z-.96,3.47,1.22,1.95,0x536a84);
            ice.box(x-1.8,y+1.08,z-.74,1.25,2.27,1.43,0x958ab5);
            ice.box(x-1.91,y+3.25,z-.55,.75,.86,.99,0xbcabcb);
            ice.box(x+.52,y+1.1,z-.83,1.48,3.03,1.51,0x68a7bd);
            ice.box(x+1.12,y+4.03,z-.54,.78,.86,.96,0xacd4d3);
        } else {
            ice.box(x-1.41,y,z-1.03,2.82,1.5,2.15,0x466d80);
            ice.box(x-1.15,y+1.41,z-.9,2.3,2.92,1.85,0x76b9c0);
            ice.box(x-.55,y+4.18,z-.71,1.65,.98,1.44,0x93c8c4);
            ice.box(x-.13,y+5.11,z-.54,1.23,.62,1.11,0xa3d3c9);
            ice.box(x+.38,y+5.67,z-.37,.73,.48,.73,0xb3dcd0);
            ice.box(x+.78,y+6.1,z-.21,.36,.32,.36,0xa3cfcb);
            ice.box(x-1.25,y+2.27,z+.1,.16,1.4,.52,0xc5eaf1);
            ice.box(x-.74,y+1.75,z+.96,.57,.82,.21,0xcda169);
        }
    }
}
