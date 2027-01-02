package com.conval.converttable.biosphere.survey;

import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.conval.converttable.biosphere.engine.SurveyContours;
import com.example.converttable.ConvertTable;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Short-lived, explicitly requested observation. No global scene entity or block ever gets spawned. */
public final class LensOverlay {
    private LensOverlay(){}
    private static ClientLevel scene;
    private static boolean equipped;
    private static long token=0,serial=0,received=-1;
    private static int clock=0,expiry=0,next=0;
    private static SurveyPacket.Field marks;
    private static List<Rim> rims=List.of();
    private static SurveyContours.Frame lastSource;
    // Read-only diagnostics used to distinguish an actual late network reply from a packet that never arrived.
    static SurveyPacket.Frame lastReply;
    static long lateWhileStowed, lateFromSession;
    private static Component t(String key,Object...a){return Component.translatable("lens.convert_table."+key,a);}
    private static final int[] COLORS={0xff8bd3db,0xffedbc70,0xffc39bd9};
    static void clear(){scene=null;equipped=false;marks=null;rims=List.of();lastSource=null;lastReply=null;token++;serial=0;received=-1;clock=0;expiry=0;next=0;}
    private static boolean hand(Minecraft mc){return mc.player!=null&&mc.level!=null&&mc.player.isAlive()&&Observation.holding(mc.player);}
    public static boolean active(){var mc=Minecraft.getInstance();return hand(mc)&&equipped&&scene==mc.level;}
    public static Optional<SurveyPacket.Field> visible(){return active()&&clock<=expiry?Optional.ofNullable(marks):Optional.empty();}
    public static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->clear());
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if(!hand(mc)){if(scene!=null||equipped)clear();return;}
            if(mc.level!=scene||!equipped){clear();scene=mc.level;equipped=true;}
            clock++;
            if(clock>expiry){marks=null;rims=List.of();lastSource=null;lastReply=null;}
            if(clock>=next&&ClientPlayNetworking.canSend(SurveyPacket.Look.TYPE)){
                ClientPlayNetworking.send(new SurveyPacket.Look(token,++serial));next=clock+14;
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(SurveyPacket.Frame.TYPE,(f,ctx)->{
            var mc=ctx.client();
            if(!active()){lateWhileStowed++;return;}
            if(f.session()!=token||!f.dimension().equals(mc.level.dimension().identifier().toString())){lateFromSession++;return;}
            if(f.serial()<=received||f.serial()>serial)return;
            lastReply=f;
            received=f.serial();marks=f.field().orElse(null);expiry=clock+37;
            var source=marks==null?null:marks.contours().filter(v->v.state()==SurveyContours.State.READY).orElse(null);
            if(!Objects.equals(source,lastSource)){rims=source==null?List.of():lines(source);lastSource=source;}
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var mc=Minecraft.getInstance();var field=visible();
            if(field.isEmpty()||mc.gui.hud.isHidden()||mc.gui.screen()!=null)return;
            var f=field.get();var cam=ctx.levelState().cameraRenderState.pos;
            double beat=mc.options.screenEffectScale().get()<=.001?1:.75+.25*Math.cos((clock%48)*Math.PI/24);
            int red=((int)(beat*240)<<24)|0x00f86d62;
            var snapshot=rims;
            ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(),RenderTypes.linesDepthBias(),(pose,out)->{
                var pen=new Pen(pose,out,cam);var eye=Vec3.atCenterOf(f.root());
                // Only actual edges from the source, never a circle around the scalar path cost.
                for(var edge:snapshot)pen.line(edge.start,edge.end,edge.color,1.25f);
                for(var h:f.holes())corners(pen,h.pos(),red);
                for(var stone:f.stones()){
                    var to=Vec3.atCenterOf(stone.pos()).add(0,.34,0);
                    int col=stone.kind()==BiosphereApi.Stone.WARD&&f.wards()>1?0xc7f0bc78:0x9cb0d7ce;
                    dash(pen,eye,to,col);tick(pen,to,col);
                }
            });
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,ConvertTable.id("oguna_hud"),LensOverlay::hud);
    }
    private record Edge(BlockPos start,int axis){}
    private record Rim(Vec3 start,Vec3 end,int color){}
    /** Resolve exact coincidences without offsets or false parallel surfaces. A shared edge is striped along its real extent. */
    static List<Rim> lines(SurveyContours.Frame frame){
        Map<Edge,Integer> masks=new LinkedHashMap<>();
        for(var e:frame.segments()){
            var a=e.start();var b=e.end();int sx=Math.abs(a.getX()-b.getX()),sy=Math.abs(a.getY()-b.getY()),sz=Math.abs(a.getZ()-b.getZ());
            int length=sx+sy+sz;if(length<=0||length>SurveyContours.SIDE||((sx>0?1:0)+(sy>0?1:0)+(sz>0?1:0)!=1))continue;
            int axis=sx>0?0:sy>0?1:2;int dx=axis==0?1:0,dy=axis==1?1:0,dz=axis==2?1:0;
            var low=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
            for(int i=0;i<length;i++)masks.merge(new Edge(low.offset(i*dx,i*dy,i*dz),axis),1<<e.ring(),(x,y)->x|y);
        }
        var result=new ArrayList<Rim>();
        masks.forEach((edge,bits)->{
            var a=Vec3.atLowerCornerOf(edge.start());var b=a.add(edge.axis()==0?1:0,edge.axis()==1?1:0,edge.axis()==2?1:0);
            int count=Integer.bitCount(bits),index=0;
            for(int ring=0;ring<3;ring++)if((bits&(1<<ring))!=0){
                double start=(double)(index++)/count,end=(double)index/count;
                if(count>1)end-=.035;else if(ring==1)end=.80;else if(ring==2){start=.22;end=.71;}
                result.add(new Rim(a.lerp(b,start),a.lerp(b,end),COLORS[ring]));
            }
        });return List.copyOf(result);
    }
    private static Component contourLabel(SurveyPacket.Field f){
        if(f.contours().isEmpty())return t("waiting_edges");
        var v=f.contours().get();return switch(v.state().name()){
            case "READY" -> t((v.unloadedMask()|v.coldMask()|v.noDataMask())!=0?"unknown_edges":v.unobservedMask()!=0?"unseen_edges":v.clippedMask()!=0?"partial_edges":v.windowMask()!=0?"window_edges":"seen_edges");
            case "PENDING","BUSY" -> t("waiting_edges");default -> t("no_edges");
        };
    }
    private record Pen(PoseStack.Pose pose,VertexConsumer out,Vec3 eye) {
        void line(Vec3 a,Vec3 b,int color,float weight){
            Vec3 d=b.subtract(a);if(d.lengthSqr()<1e-9)return;d=d.normalize();
            vertex(a,d,color,weight);vertex(b,d,color,weight);
        }
        void vertex(Vec3 v,Vec3 n,int c,float weight){
            out.addVertex(pose,(float)(v.x-eye.x),(float)(v.y-eye.y),(float)(v.z-eye.z)).setColor(c)
                .setNormal(pose,(float)n.x,(float)n.y,(float)n.z).setLineWidth(weight);
        }
    }
    private static void corners(Pen p,BlockPos b,int color){
        for(int x=0;x<=1;x++)for(int y=0;y<=1;y++)for(int z=0;z<=1;z++){
            var a=new Vec3(b.getX()+x*1.02-.01,b.getY()+y*1.02-.01,b.getZ()+z*1.02-.01);
            p.line(a,a.add((x==0?.23:-.23),0,0),color,1.7f);
            p.line(a,a.add(0,(y==0?.23:-.23),0),color,1.7f);
            p.line(a,a.add(0,0,(z==0?.23:-.23)),color,1.7f);
        }
    }
    private static void tick(Pen p,Vec3 a,int color){
        p.line(a.add(-.14,0,0),a.add(.14,0,0),color,1.4f);p.line(a.add(0,0,-.14),a.add(0,0,.14),color,1.4f);
    }
    private static void dash(Pen p,Vec3 a,Vec3 b,int col){
        int n=Math.clamp((int)Math.ceil(a.distanceTo(b)/.85),1,112);
        for(int i=0;i<n;i++)p.line(a.lerp(b,(double)i/n),a.lerp(b,Math.min(1,(i+.45)/n)),col,1.0f);
    }
    private static final Identifier VISOR=ConvertTable.id("textures/gui/frost/intuitus_oguna_hud.png");
    /** Use the approved engraved lens strip with unstretched corners across languages and HUD scales. */
    private static void surround(GuiGraphicsExtractor g,int x,int y,int w,int h){
        int[][] ix={{0,3,0,3},{3,w-6,3,110},{w-3,3,113,3}}, iy={{0,3,0,3},{3,h-6,3,14},{h-3,3,17,3}};
        for(var u:ix)for(var v:iy)g.blit(GuiPipeline.TEXTURED,VISOR,x+u[0],y+v[0],u[2],v[2],u[1],v[1],u[3],v[3],116,20);
    }
    private static String steps(int cost){
        int n=Math.max(0,cost);return n%10==0?Integer.toString(n/10):(n/10)+"."+(n%10);
    }
    private static void hud(GuiGraphicsExtractor g){
        var mc=Minecraft.getInstance();if(!active()||mc.gui.hud.isHidden()||mc.gui.screen()!=null)return;
        var sample=visible();int x=7,y=8;var font=mc.font;
        if(sample.isEmpty()){
            var label=t(received<0?"seeking":"away");
            surround(g,x,y,font.width(label)+13,16);g.text(font,label,x+5,y+4,0xffeadfc6,false);return;
        }
        var f=sample.get();var first=Component.translatableWithFallback("climate.convert_table.seal."+f.seal().toLowerCase(Locale.ROOT),f.seal());
        var range=t("reach",steps(f.reaches().get(0)),steps(f.reaches().get(1)),steps(f.reaches().get(2)));
        var third=t("marks",f.holeCount(),f.stoneCount());var warning=t("redundant",f.wards()-1);
        int w=Math.max(font.width(first),Math.max(font.width(range),font.width(third)));
        var bounds=contourLabel(f);w=Math.max(w,font.width(bounds));if(f.wards()>1)w=Math.max(w,font.width(warning));w+=15;
        surround(g,x,y,w+2,f.wards()>1?61:50);g.fill(x,y,x+2,y+12,COLORS[0]);
        g.fill(x,y+12,x+2,y+23,COLORS[1]);g.fill(x,y+23,x+2,y+34,COLORS[2]);
        g.text(font,first,x+7,y+3,0xffe6efd9,false);g.text(font,range,x+7,y+14,0xffe8ddc3,false);
        g.text(font,third,x+7,y+25,0xffd1dcd7,false);
        g.text(font,bounds,x+7,y+36,0xffd1dcd7,false);if(f.wards()>1)g.text(font,warning,x+7,y+47,0xffffc591,false);
    }
}
