package com.conval.converttable.biosphere.survey;

import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.guide.FieldLessons;
import com.conval.converttable.biosphere.registry.FrostRegistry;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** A position index contains loaded core block entities only. Looking never requests or loads chunks. */
public final class Observation {
    private static final Map<ServerLevel,Map<Long,Set<CoreEntity>>> loaded=new IdentityHashMap<>();
    private static final Map<UUID,Long> cooldown=new HashMap<>();
    private Observation(){}
    static long lastLookTick(ServerPlayer p){return cooldown.getOrDefault(p.getUUID(),Long.MIN_VALUE);}
    public static boolean holding(Player p){return p!=null&&(p.getMainHandItem().is(FrostRegistry.SURVEY)||p.getOffhandItem().is(FrostRegistry.SURVEY));}
    public static void register(){
        PayloadTypeRegistry.serverboundPlay().register(SurveyPacket.Look.TYPE,SurveyPacket.Look.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SurveyPacket.Frame.TYPE,SurveyPacket.Frame.CODEC);
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((be,world)->{
            if(be instanceof CoreEntity c)loaded.computeIfAbsent(world,w->new HashMap<>())
                    .computeIfAbsent(chunk(c.getBlockPos()),k->new LinkedHashSet<>()).add(c);
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((be,world)->{
            if(be instanceof CoreEntity c){var index=loaded.get(world);if(index==null)return;
                long key=chunk(c.getBlockPos());var set=index.get(key);if(set!=null){set.remove(c);if(set.isEmpty())index.remove(key);}
            }
        });
        ServerLevelEvents.UNLOAD.register((s,l)->loaded.remove(l));
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->cooldown.remove(h.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{loaded.clear();cooldown.clear();});
        ServerPlayNetworking.registerGlobalReceiver(SurveyPacket.Look.TYPE,(q,ctx)->{
            var p=ctx.player();if(!holding(p)||!p.isAlive()||!ServerPlayNetworking.canSend(p,SurveyPacket.Frame.TYPE))return;
            long now=p.level().getServer().getTickCount(),last=cooldown.getOrDefault(p.getUUID(),now-8);
            if(now>=last && now-last<8)return;
            cooldown.put(p.getUUID(),now);
            ServerPlayNetworking.send(p,sample(p,q));
        });
    }
    static List<BlockPos> nearest(Set<BlockPos> points,Comparator<BlockPos> byDistance){
        if(points.size()<=SurveyPacket.LIMIT)return points.stream().sorted(byDistance).toList();
        var heap=new PriorityQueue<BlockPos>(SurveyPacket.LIMIT,byDistance.reversed());
        for(var p:points){if(heap.size()<SurveyPacket.LIMIT)heap.add(p);else if(byDistance.compare(p,heap.peek())<0){heap.poll();heap.add(p);}}
        return heap.stream().sorted(byDistance).toList();
    }
    private static long chunk(BlockPos p){return ChunkPos.pack(p.getX()>>4,p.getZ()>>4);}
    static SurveyPacket.Frame sample(ServerPlayer p,SurveyPacket.Look q){
        var w=p.level();String dim=w.dimension().identifier().toString(); Optional<SurveyPacket.Field> result=Optional.empty();
        if(holding(p)){
            var idx=loaded.get(w); if(idx!=null){
                var at=p.blockPosition();int cx=at.getX()>>4,cz=at.getZ()>>4;CoreEntity best=null;double score=Double.MAX_VALUE;
                var view=p.getLookAngle();var eye=p.getEyePosition();
                for(int z=cz-6;z<=cz+6;z++)for(int x=cx-6;x<=cx+6;x++){
                    var cores=idx.get(ChunkPos.pack(x,z));if(cores==null)continue;
                    for(var c:cores){if(c.isRemoved()||c.coreId()==null)continue;
                        var delta=Vec3.atCenterOf(c.getBlockPos()).subtract(eye);double d=delta.length(),alignment=delta.normalize().dot(view);
                        if(d>96)continue;
                        // Nearer cores win unless the reader is deliberately sighting a more distant one.
                        double rank=d+(1-alignment)*(p.isUsingItem()?100:10);
                        if(rank<score || (rank==score&&best!=null&&c.getBlockPos().compareTo(best.getBlockPos())<0)){best=c;score=rank;}
                    }
                }
                if(best!=null){
                    var s=BiosphereApi.survey(p,best.coreId()); if(s.isPresent()){
                        var raw=s.get();var f=raw.core();
                        Comparator<BlockPos> order=Comparator.comparingDouble((BlockPos b)->b.distSqr(at)).thenComparing(BlockPos::compareTo);
                        var holes=nearest(raw.suspectedHoles().keySet(),order).stream().map(b->new SurveyPacket.Aperture(b,raw.suspectedHoles().get(b))).toList();
                        var stones=nearest(f.appliedStones().keySet(),order).stream().map(b->new SurveyPacket.Stone(b,f.appliedStones().get(b))).toList();
                        int wards=(int)f.appliedStones().values().stream().filter(v->v==BiosphereApi.Stone.WARD).count();
                        result=Optional.of(new SurveyPacket.Field(f.world(),f.core(),best.getBlockPos(),f.sequence(),f.phase(),f.seal(),f.distances(),holes,stones,raw.suspectedHoles().size(),f.appliedStones().size(),wards,SurveyContours.query(p,f.core())));
                        FieldLessons.witness(p,p.getUUID().equals(best.owner()),raw);
                    }
                }
            }
        }
        return new SurveyPacket.Frame(q.session(),q.serial(),dim,result);
    }
}
