package com.example.converttable;

import com.mojang.math.Axis;
import java.text.Collator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A fixed world-space astrolabe. Nested alphabetical sectors keep every choice a few gestures away. */
public final class TuningOrbit {
    public record Node(Vec3 position, List<Identifier> targets, Component label, ItemStackRenderState icon) {}
    private static final int SECTORS = 8;
    private static final ArrayDeque<List<Identifier>> parents = new ArrayDeque<>();
    private static final Map<Identifier, String> names = new HashMap<>();
    private static List<Node> nodes = List.of();
    private static List<Identifier> current = List.of();
    private static BlockPos station;
    private static ClientLevel world;
    private static Vec3 right, forward, center;
    private static long expires;
    private static int lastUseTick = Integer.MIN_VALUE;
    private static boolean waitForRelease;
    private static SurveyTrace trace;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(WorldTuning.Open.TYPE,(packet,ctx)->
            ctx.client().execute(()->open(packet)));
        ClientPlayNetworking.registerGlobalReceiver(WorldTuning.Trace.TYPE,(packet,ctx)->ctx.client().execute(()->{
            var level=ctx.client().level;
            if (level != null) trace = new SurveyTrace(level,packet);
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{close(); trace=null;});
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            if (!mc.options.keyUse.isDown()) waitForRelease=false;
            if (station != null && (mc.level != world || mc.player == null || world.getGameTime() >= expires ||
                mc.player.distanceToSqr(Vec3.atCenterOf(station)) > 49 || !holdingStaff(mc) ||
                !(world.getBlockEntity(station) instanceof WorldView.Source))) close();
            if (trace != null && !trace.valid(mc)) trace = null;
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(TuningOrbit::submit);
    }
    public static boolean active() { return station != null; }
    public static List<Node> nodes() { return nodes; }
    public static List<BlockPos> traceNodes() { return trace == null ? List.of() : trace.nodes; }
    static boolean holdingStaff(Minecraft mc) {
        return mc.player != null && (WorldInteraction.isStaff(mc.player.getMainHandItem()) || WorldInteraction.isStaff(mc.player.getOffhandItem()));
    }
    private static void open(WorldTuning.Open packet) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || packet.targets().isEmpty()) return;
        close();
        world = mc.level; station = packet.pos();
        expires = world.getGameTime() + 20*90;
        center = Vec3.atBottomCenterOf(station).add(0, 1.94, 0);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 normal = new Vec3(eye.x-center.x,0,eye.z-center.z);
        if (normal.lengthSqr() < .001) normal = new Vec3(0,0,1);
        forward = normal.normalize();
        right = new Vec3(forward.z,0,-forward.x);
        Locale locale = Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_','-'));
        var collator = Collator.getInstance(locale);
        List<Identifier> ordered = new ArrayList<>(packet.targets());
        ordered.sort(Comparator.comparing(TuningOrbit::name, collator).thenComparing(Identifier::toString));
        layout(ordered);
        lastUseTick = mc.player.tickCount;
        waitForRelease = mc.options.keyUse.isDown();
        mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.65F,1.15F);
    }
    private static String name(Identifier id) {
        return names.computeIfAbsent(id, key -> new ItemStack(BuiltInRegistries.ITEM.getValue(key)).getHoverName().getString());
    }
    private static void layout(List<Identifier> set) {
        current = set;
        var mc = Minecraft.getInstance();
        List<Node> next = new ArrayList<>();
        int count = Math.min(SECTORS, set.size());
        for (int i=0; i<count; i++) {
            int start = i * set.size()/count, end=(i+1)*set.size()/count;
            List<Identifier> items = set.subList(start,end);
            Identifier first=items.getFirst();
            Component label=items.size()==1 ? Component.literal(name(first)) :
                Component.translatable("world.convert_table.sector",name(first),name(items.getLast()),items.size());
            double angle = -Math.PI/2 + i*AuroraLines.TAU/count;
            Vec3 p=center.add(right.scale(1.04*Math.cos(angle))).add(forward.scale(.39*Math.sin(angle))).add(0,.57*Math.sin(angle),0);
            var icon = new ItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(icon, new ItemStack(BuiltInRegistries.ITEM.getValue(first)),
                ItemDisplayContext.FIXED, world,null,i);
            next.add(new Node(p,items,label,icon));
        }
        nodes=List.copyOf(next);
    }
    public static Node focused() {
        var mc = Minecraft.getInstance();
        if (!active() || mc.player == null) return null;
        Vec3 eye=mc.player.getEyePosition(), aim=mc.player.getLookAngle();
        Node best=null;
        double error=.23*.23;
        for (var node:nodes) {
            Vec3 ray=node.position.subtract(eye);
            double along=ray.dot(aim);
            if (along<=0 || along>7.5) continue;
            double offset=ray.subtract(aim.scale(along)).lengthSqr();
            if (offset<error) {error=offset; best=node;}
        }
        return best;
    }
    public static boolean use() {
        if (waitForRelease && Minecraft.getInstance().options.keyUse.isDown()) return true;
        if (!active()) return false;
        var mc=Minecraft.getInstance();
        if (!holdingStaff(mc) || mc.level!=world) {close();return false;}
        if (mc.player.tickCount-lastUseTick<4) return true;
        lastUseTick=mc.player.tickCount;
        waitForRelease=mc.options.keyUse.isDown();
        if (mc.player.isShiftKeyDown()) {
            if (parents.isEmpty()) close(); else layout(parents.pop());
            return true;
        }
        Node node=focused();
        if (node==null) { close(); return true; }
        if (node.targets.size()==1) {
            ClientPlayNetworking.send(new WorldTuning.Select(station,node.targets.getFirst()));
            close();
        } else {
            parents.push(current);
            layout(node.targets);
        }
        mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.4F,1.35F);
        return true;
    }
    private static void close() {
        station=null; world=null; parents.clear(); nodes=List.of(); current=List.of(); names.clear();
    }
    private static void submit(LevelRenderContext ctx) {
        if (trace!=null) trace.submit(ctx);
        if (!active() || Minecraft.getInstance().level!=world) return;
        var pose=ctx.poseStack(); var collector=ctx.submitNodeCollector();
        var camera=ctx.levelState().cameraRenderState;
        double clock=ctx.levelState().gameTime+ctx.levelState().worldPartialTicks;
        var focus=focused();
        List<Node> frame=nodes;
        Vec3 origin=center;
        pose.pushPose();
        pose.translate(origin.x-camera.pos.x,origin.y-camera.pos.y,origin.z-camera.pos.z);
        collector.submitCustomGeometry(pose,RenderTypes.lightning(),(matrix,buffer)->{
            var pen=new AuroraLines(matrix,buffer);
            for (int i=0;i<frame.size();i++) {
                Node n=frame.get(i);
                Vec3 p=n.position.subtract(origin), q=frame.get((i+1)%frame.size()).position.subtract(origin);
                if(frame.size()>1) pen.edge(p.lerp(q,.20),p.lerp(q,.80),.006,0x688dc5b8);
                pen.ring(p.add(0,-.14,0), n==focus?.19:.14, clock*.02, AuroraLines.TAU, 12,.006,n==focus?0xcdf3cf85:0x854eafa7);
                if(n.targets.size()>1) pen.crystal(p.add(0,.19,0),.028,.048,0xcae9cc93);
            }
        });
        for (var node:frame) {
            pose.pushPose();
            Vec3 p=node.position.subtract(origin);
            pose.translate(p.x,p.y+.012*Math.sin(clock*.08),p.z);
            pose.rotate(camera.orientation);
            pose.rotateDegrees(Axis.YP,180F);
            float size=node==focus?.63F:.46F;
            pose.scale(size,size,size);
            node.icon.submit(pose,collector,0xf000f0,OverlayTexture.NO_OVERLAY,0);
            pose.popPose();
            if (node.targets.size() > 1) {
                var font = Minecraft.getInstance().font;
                String range = shortName(name(node.targets.getFirst())) + "–" + shortName(name(node.targets.getLast()));
                pose.pushPose();
                pose.translate(p.x,p.y-.245,p.z);
                pose.rotate(camera.orientation);
                float scale=Math.min(.010F,.61F/Math.max(1,font.width(range)));
                pose.scale(scale,-scale,scale);
                collector.submitText(pose,-font.width(range)*.5F,0,Component.literal(range).getVisualOrderText(),
                    true,net.minecraft.client.gui.Font.DisplayMode.NORMAL,0xf000f0,
                    node==focus?0xffffe2a6:0xffe0f5e9,0x8c0e2028,0);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static String shortName(String name) {
        return name.codePointCount(0,name.length())<=6 ? name : name.substring(0,name.offsetByCodePoints(0,5))+"…";
    }
}
