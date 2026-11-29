package com.example.converttable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Shared boundaries are merged once on receipt. Coordinates remain relative to the anchor. */
final class SurveyTrace {
    record Segment(Vec3 from, Vec3 to) {}
    final List<BlockPos> nodes;
    private final float[] ribbons;
    private static final int[] WINDING={0,1,2,3,3,2,1,0};
    private final BlockPos origin;
    private final ClientLevel world;
    private final int tint;
    private final long until;

    SurveyTrace(ClientLevel level, WorldTuning.Trace packet) {
        world=level; origin=packet.pos(); nodes=List.copyOf(packet.nodes());
        until=level.getGameTime()+200;
        boolean sculk=level.getBlockEntity(origin) instanceof ConversionTableBlockEntity;
        tint=sculk?0x63e2d5:0xc9aaff;
        var positions=Set.copyOf(nodes);
        var lines=new ArrayList<Segment>();
        for (BlockPos pos:positions) {
            Vec3 base=Vec3.atLowerCornerOf(pos.subtract(origin));
            for (Direction direction:Direction.Plane.HORIZONTAL) {
                if(positions.contains(pos.relative(direction))) continue;
                Vec3 normal=new Vec3(direction.getStepX(),0,direction.getStepZ());
                Vec3 tangent=new Vec3(normal.z,0,-normal.x);
                Vec3 mid=base.add(.5,1.008,.5).add(normal.scale(.502));
                lines.add(new Segment(mid.add(tangent.scale(.501)),mid.subtract(tangent.scale(.501))));
                lines.add(new Segment(mid.add(tangent.scale(.50)),mid.add(tangent.scale(.50)).add(0,-(sculk?.16:1),0)));
                if(!sculk) lines.add(new Segment(mid.add(tangent.scale(.50)).add(0,-1.012,0),mid.subtract(tangent.scale(.50)).add(0,-1.012,0)));
            }
        }
        // Directions and corner offsets never change while this survey is visible.
        // Bake once instead of creating many thousands of short-lived vectors every frame.
        ribbons=new float[lines.size()*24];
        int offset=0;
        for(var line:lines) {
            Vec3 delta=line.to.subtract(line.from);
            Vec3 side=delta.y==0?new Vec3(-delta.z,0,delta.x).normalize().scale(.009):new Vec3(.009,0,0);
            offset=bake(line,side,offset);
            offset=bake(line,delta.cross(side).normalize().scale(.009),offset);
        }
    }
    private int bake(Segment line,Vec3 side,int offset) {
        for(Vec3 point:List.of(line.from.add(side),line.from.subtract(side),line.to.subtract(side),line.to.add(side))) {
            ribbons[offset++]=(float)point.x;
            ribbons[offset++]=(float)point.y;
            ribbons[offset++]=(float)point.z;
        }
        return offset;
    }
    boolean valid(Minecraft mc) { return world==mc.level && world.getGameTime()<until; }
    void submit(LevelRenderContext ctx) {
        if (!valid(Minecraft.getInstance())) return;
        var camera=ctx.levelState().cameraRenderState.pos;
        var pose=ctx.poseStack(); pose.pushPose();
        pose.translate(origin.getX()-camera.x,origin.getY()-camera.y,origin.getZ()-camera.z);
        int alpha=(int)Math.min(135,(until-world.getGameTime())*5);
        ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.lightning(),(matrix,buffer)->{
            int color=AuroraLines.color(tint,alpha);
            for(int start=0;start<ribbons.length;start+=12) {
                for(int index:WINDING) {
                    int i=start+index*3;
                    buffer.addVertex(matrix,ribbons[i],ribbons[i+1],ribbons[i+2]).setColor(color);
                }
            }
        });
        pose.popPose();
    }
}
