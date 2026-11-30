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

/** Spaced mineral insets follow every exposed boundary of the surveyed component. */
final class SurveyTrace {
    private record Boundary(int x, int y, int z, boolean alongX, boolean clasp) {}
    final List<BlockPos> nodes;
    private final List<Boundary> edges;
    private final BlockPos origin;
    private final ClientLevel world;
    private final boolean sculk;
    private final long until;

    SurveyTrace(ClientLevel level, WorldTuning.Trace packet) {
        world=level; origin=packet.pos(); nodes=List.copyOf(packet.nodes());
        until=level.getGameTime()+200;
        sculk=level.getBlockEntity(origin) instanceof ConversionTableBlockEntity;
        var positions=Set.copyOf(nodes);
        var exposed=new ArrayList<Boundary>();
        for (BlockPos pos : positions) {
            BlockPos relative = pos.subtract(origin);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (positions.contains(pos.relative(direction))) continue;
                int x=relative.getX()*16+8+direction.getStepX()*8;
                int z=relative.getZ()*16+8+direction.getStepZ()*8;
                boolean clasp=positions.size()<128 && ((x/8+z/8+relative.getY())&1)==0;
                exposed.add(new Boundary(x,relative.getY()*16+16,z,direction.getStepZ()!=0,clasp));
            }
        }
        edges=List.copyOf(exposed);
    }

    boolean valid(Minecraft mc) { return world==mc.level && world.getGameTime()<until; }

    void submit(LevelRenderContext ctx) {
        if (!valid(Minecraft.getInstance())) return;
        var camera=ctx.levelState().cameraRenderState.pos;
        var pose=ctx.poseStack();
        pose.pushPose();
        pose.translate(origin.getX()-camera.x,origin.getY()-camera.y,origin.getZ()-camera.z);
        pose.scale(1/16F,1/16F,1/16F);
        var sprite=InlayMesh.sprite();
        long age=200-(until-world.getGameTime());
        int tint=sculk?0x66c9bd:0xbe9add;
        ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.cutoutMovingBlock(),(matrix,buffer)->{
            var m=new InlayMesh(matrix,buffer,sprite,0xf000f0);
            for (Boundary b:edges) {
                boolean pulse=Math.floorMod(age/3-b.x/8-b.z/8,8)<2;
                double length=age>190 ? 12*(200-age)/10D : 12;
                if(length<=0) continue;
                m.box(b.x,b.y+.12,b.z,b.alongX?length:.65,.42,b.alongX?.65:length,
                    pulse?(sculk?0xacedd0:0xebd9fd):tint,InlayMesh.FACET,pulse?14:9);
                if (b.clasp) {
                    double x=b.x+(b.alongX?6.5:0), z=b.z+(b.alongX?0:6.5);
                    m.box(x,b.y-(sculk?1:3.3),z,1.05,sculk?1.7:4,1.05,sculk?0x477a78:0x78618d,InlayMesh.CAST,7);
                }
            }
        });
        pose.popPose();
    }
}
