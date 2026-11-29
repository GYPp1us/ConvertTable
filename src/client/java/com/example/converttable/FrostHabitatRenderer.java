package com.example.converttable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Root lights follow the soil stage. Each orbiting seed is one harvest already stored on the server. */
public final class FrostHabitatRenderer implements BlockEntityRenderer<FrostHabitatBlockEntity,FrostHabitatRenderer.State> {
    private final ItemModelResolver resolver;
    FrostHabitatRenderer(BlockEntityRendererProvider.Context context) { resolver=context.itemModelResolver(); }
    static final class State extends BlockEntityRenderState {
        int stage, stock;
        double time;
        boolean near, wet, warm;
        CanopyAurora canopy;
        ItemStackRenderState seed;
    }
    public State createRenderState() { return new State(); }
    public void extractRenderState(FrostHabitatBlockEntity h,State s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(h,s,partial,camera,overlay);
        s.stage=h.stage(); s.stock=h.condensates(); s.wet=h.wet(); s.warm=h.warm();
        s.time=h.getLevel().getGameTime()+partial+Math.floorMod(h.getBlockPos().asLong(),193);
        s.near=camera.distanceToSqr(Vec3.atCenterOf(h.getBlockPos()))<576 && Minecraft.getInstance().options.particles().get().ordinal()<2;
        s.canopy = s.near && s.stage == 4 && h.wildlife() && h.bushPosition() != null && h.treePosition() != null
            ? new CanopyAurora(Vec3.atBottomCenterOf(h.bushPosition().subtract(h.getBlockPos())),
                Vec3.atBottomCenterOf(h.treePosition().subtract(h.getBlockPos())), h.getLevel().getSkyDarken()) : null;
        if(s.stock>0) {
            s.seed=new ItemStackRenderState();
            resolver.updateForTopItem(s.seed,new ItemStack(SnowEcology.TERROIR_CRYSTAL),ItemDisplayContext.FIXED,h.getLevel(),null,0);
        }
    }
    public void submit(State s,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) {
        for(int i=0;i<s.stock;i++) {
            double a=s.time*.023+i*AuroraLines.TAU/Math.max(3,s.stock);
            pose.pushPose(); pose.translate(.5+.32*Math.cos(a),1.39+.052*Math.sin(a*2),.5+.32*Math.sin(a));
            pose.rotateDegrees(Axis.YP,(float)(a*57)); pose.scale(.39F,.39F,.39F);
            s.seed.submit(pose,collector,0xf000f0,OverlayTexture.NO_OVERLAY,0); pose.popPose();
        }
        final int stage=s.stage;
        final double t=s.time;
        final boolean wet=s.wet, warm=s.warm, detailed=s.near;
        final CanopyAurora canopy = s.canopy;
        collector.submitCustomGeometry(pose,RenderTypes.lightning(),(matrix,buffer)->{
            var pen=new AuroraLines(matrix,buffer);
            if (canopy != null) canopy.draw(t, pen, matrix, buffer);
            if(wet) pen.ring(new Vec3(.34,1.012,.66), .065+(t%45)/240, .5,4.7,18,.005,0x595ec7d7);
            if(warm) {
                double y=(t%40)/140;
                pen.crystal(new Vec3(.72,1.06+y,.33),.018,.04,AuroraLines.color(0xfbc587,(int)(100-y*240)));
            }
            if(stage==0) return;
            final boolean scar=stage==5;
            int rootColor=scar?0xb4d77983:0x8aa7e2cb;
            for(int i=0;i<5;i++) {
                double a=i*AuroraLines.TAU/5+.4;
                var start=new Vec3(.5,1.012,.5);
                Vec3 fork=start.add(.21*Math.cos(a),.012,.21*Math.sin(a));
                Vec3 end=start.add(.43*Math.cos(a+.21),.006,.43*Math.sin(a+.21));
                pen.edge(start,fork,.006,rootColor);pen.edge(fork,end,.005,rootColor);
                if(!scar && stage>=2) {
                    double h=.08+.018*(i%3);
                    Vec3 bud=fork.add(.035*Math.cos(a),h,.035*Math.sin(a));
                    pen.edge(fork,bud,.008,0x9488b4a1);
                    pen.crystal(bud,.022,.033,i%2==0?0xc3e4cebf:0xb3c7a6c0);
                }
            }
            if(!detailed || scar || stage<3) return;
            int bands=stage==4?3:1;
            for(int k=0;k<bands;k++) {
                for(int j=0;j<18;j++) {
                    Vec3 from=curtain(j,k,t), to=curtain(j+1,k,t);
                    int alpha=(int)(28+48*Math.pow(Math.sin(Math.PI*j/18),2));
                    int color=k==1?0xb3a2ff:k==2?0xa7edff:0x86dcb1;
                    pen.edge(from,to,.008,AuroraLines.color(color,alpha));
                    if(j%2==0) pen.edge(from,from.add(0,.045+.025*Math.sin(t*.045+j),0),.008,AuroraLines.color(color,alpha/2));
                }
            }
        });
    }
    private static Vec3 curtain(int j,int band,double time) {
        double u=j/18.0, angle=-1.7+u*3.7+time*.006+band*.19;
        double r=.48+.065*Math.sin(u*6+time*.035);
        return new Vec3(.5+Math.cos(angle)*r,1.46+.17*Math.sin(u*6-time*.038)+band*.068,.5+Math.sin(angle)*r);
    }
}
