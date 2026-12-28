package frostprobe;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class BiomeGameTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
    private static String version(String id) {
        return FabricLoader.getInstance().getModContainer(id).orElseThrow().getMetadata().getVersion().getFriendlyString();
    }
    private static int wire(LevelChunk source, LevelChunk receiver) {
        ByteBuf raw=Unpooled.buffer();
        try {
            var packet=ClientboundChunksBiomesPacket.forChunks(List.of(source));
            ClientboundChunksBiomesPacket.STREAM_CODEC.encode(raw, packet);
            int bytes=raw.readableBytes();
            var received=ClientboundChunksBiomesPacket.STREAM_CODEC.decode(raw);
            check(raw.readableBytes()==0 && received.chunkBiomeData().size()==1, "wire frame bounds");
            var entry=received.chunkBiomeData().getFirst();
            check(entry.pos().equals(source.getPos()),"wrong chunk");
            var read=entry.getReadBuffer();
            try {
                receiver.replaceBiomes(read);
                check(read.readableBytes()==0,"section column decode");
            } finally { read.release(); }
            return bytes;
        } finally {raw.release();}
    }
    private static void change(LevelChunkSection s, BlockPos corner, long[] mask, Holder<Biome> value) {
        var old=s.getBiomes(); // RO input; fillBiome builds a new block-resolution palette.
        s.fillBiome((x,y,z)-> {
            int i=(x&15) | ((z&15)<<4) | ((y&15)<<8);
            return (mask[i>>6] & (1L<<(i&63)))!=0 ? value : old.get(x&15,y&15,z&15);
        },corner.getX(),corner.getY(),corner.getZ());
    }
    private static java.util.Set<BlockPos> flood(ServerLevel lvl,BlockPos center) {
        var q=new java.util.ArrayDeque<BlockPos>();var seen=new java.util.HashSet<BlockPos>();
        q.add(center);seen.add(center);
        while(!q.isEmpty()){
            var p=q.removeFirst();
            for(var face:net.minecraft.core.Direction.values()){
                var n=p.relative(face);
                // Probe fence = hard instrumentation limit, never a gameplay seal.
                if(Math.abs(n.getX()-center.getX())>3 || Math.abs(n.getY()-center.getY())>3
                        || Math.abs(n.getZ()-center.getZ())>3 || seen.contains(n))continue;
                if(lvl.getChunkSource().getChunkNow(n.getX()>>4,n.getZ()>>4)==null)
                    throw new IllegalStateException("fixture outside already loaded chunks");
                if(lvl.getBlockState(n).is(Blocks.GLASS))continue;
                seen.add(n);q.add(n);
            }
        }return seen;
    }
    private static void liveSeal(ServerLevel level,BlockPos sectionCorner) {
        // Positive-X wall sits exactly on an XZ chunk seam (local x=0 in next chunk).
        var center=sectionCorner.offset(14,8,8);
        for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++){
            var p=center.offset(x,y,z);
            if(level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null)
                throw new IllegalStateException("unloaded fixture, refusing to force-load");
            var shell=(Math.abs(x)==2||Math.abs(y)==2||Math.abs(z)==2);
            level.setBlockAndUpdate(p,(shell?Blocks.GLASS:Blocks.AIR).defaultBlockState());
        }
        var gap=center.east(2);var beyond=gap.east();
        check((gap.getX()&15)==0,"fixture missed seam");
        check(flood(level,center).size()==27,"closed 3x3x3 room leaked");
        level.setBlockAndUpdate(gap,Blocks.AIR.defaultBlockState());
        check(flood(level,center).contains(beyond),"real single block gap did not leak");
        level.setBlockAndUpdate(gap,Blocks.GLASS.defaultBlockState());
        check(!flood(level,center).contains(beyond),"resealed room leaked");
    }

    @GameTest(maxTicks=1100)
    public void measuredSingleBlockAndBatches(GameTestHelper test) throws Exception {
        check(version("minecraft").equals("26.4.1") && version("fabricloader").equals("0.20.1"),"wrong runtime");
        ServerLevel level=test.getLevel();
        var abs=test.absolutePos(new BlockPos(1,1,1));
        var corner=new BlockPos(abs.getX()&~15,abs.getY()&~15,abs.getZ()&~15);
        liveSeal(level,corner);
        var target=corner.offset(4,4,4); var fence=target.east();
        level.setBlockAndUpdate(fence,Blocks.GLASS.defaultBlockState());
        var chunk=level.getChunkAt(target);
        var section=chunk.getSections()[chunk.getSectionIndex(target.getY())];
        var receiver=new LevelChunk(level,chunk.getPos()); // not a graphical game client
        var registry=level.registryAccess().lookupOrThrow(Registries.BIOME);
        var desert=registry.getOrThrow(Biomes.DESERT);
        var snow=registry.getOrThrow(Biomes.SNOWY_PLAINS);
        var old=chunk.getBiome(target.getX(),target.getY(),target.getZ());
        var originalFence=chunk.getBiome(fence.getX(),fence.getY(),fence.getZ());
        var dest=old.is(Biomes.SNOWY_PLAINS)?desert:snow;
        int i=4+(4<<4)+(4<<8); long[] one=new long[64]; one[i>>6]=1L<<(i&63);
        change(section,corner,one,dest); chunk.markUnsaved();
        level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
        check(level.getBiome(target).equals(dest) && level.getBiome(fence).equals(originalFence),"block precision or wall bled");
        check(level.getBlockState(fence).is(Blocks.GLASS),"wall changed");
        int initialBytes=wire(chunk,receiver);
        for (int y=0;y<16;y++) for(int z=0;z<16;z++) for(int x=0;x<16;x++) {
            var p=corner.offset(x,y,z);
            check(receiver.getBiome(p.getX(),p.getY(),p.getZ()).equals(level.getBiome(p)),"wire mismatch: "+p);
        }
        var fullbuf=new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
        int fullBytes;
        try {
            ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(fullbuf,new ClientboundLevelChunkWithLightPacket(
                    chunk,level.getLightEngine(),null,null));
            fullBytes=fullbuf.readableBytes();
        } finally {fullbuf.release();}
        var report=new StringBuilder("tick,phase,server_tick,previous_tick_ms,work_ms,mutations,simulated_watcher_packets,payload_bytes\n");
        var receipt=String.format("runtime=%s loader=%s fabric-api=%s sections=%d wire=%d full=%d adjacentFenceUnchanged=true roundtripChecked=4096 closedRoom=27 singleHoleAcrossChunk=true resealed=true",
                version("minecraft"),version("fabricloader"),version("fabric-api"),chunk.getSectionsCount(),initialBytes,fullBytes);
        System.out.println("MYC_RECEIPT "+receipt);
        final int total=302;
        for(int t=1;t<=total;t++) {
            final int tick=t;
            test.runAtTickTime(t,()->{
                // One read of the previous tick's *server-measured* duration. A separate column
                // times only our insert+packet codec path. In analysis shift previous_ms by 1.
                var server=level.getServer(); int n=server.getTickCount();
                double prev=server.getTickTimesNanos()[Math.floorMod(n-1,100)]/1e6;
                int phase = tick<=30 ? 1 : ((tick-31)/30)%3;
                if(tick>=121 && tick<=210) phase=2-phase; // counterbalanced
                int pts=16; long start=System.nanoTime(); int bytes=0,packets=0;
                var value=(tick&1)==0?snow:desert;
                if(phase!=0) {
                    var batch=new long[64];
                    // Sixteen distinct blocks, same section. Repeated after a 16-tick cycle.
                    for(int j=0;j<pts;j++) {
                        int b=(7<<8) | ((tick&15)<<4) | j;
                        // Alternate per revisit, not per tick, so the repeated assignments differ.
                        value=((tick/16)&1)==0?snow:desert;
                        if(phase==1) {
                            var m=new long[64]; m[b>>>6]=1L<<(b&63);
                            change(section,corner,m,value);chunk.markUnsaved();
                            level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
                            bytes+=wire(chunk,receiver);packets++;
                        } else batch[b>>>6]|=1L<<(b&63);
                    }
                    if(phase==2) {
                        change(section,corner,batch,value);chunk.markUnsaved();
                        if((tick&3)==0) {
                            level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
                            bytes+=wire(chunk,receiver);packets++;
                        }
                    }
                    check(level.getBiome(corner.offset(15,7,tick&15)).equals(value),"authoritative ID late");
                }
                double work=(System.nanoTime()-start)/1e6;
                report.append(tick).append(',').append(phase).append(',').append(n).append(',').append(prev)
                      .append(',').append(work).append(',').append(phase==0?0:pts).append(',').append(packets).append(',').append(bytes).append('\n');
                if(tick==total) {
                    try {
                        Files.createDirectories(Path.of("reports"));
                        Files.writeString(Path.of("reports/myc-ticks.csv"),report.toString());
                        Files.writeString(Path.of("reports/myc-receipt.txt"),receipt+"\n");
                    } catch(Exception e){throw new RuntimeException(e);}
                    // A second sequential phase measures expansion engines on actual, separate game ticks.
                }
            });
        }
        var frontier=new FrontierCore();
        var rows=new StringBuilder("logical,engine,game_tick,previous_tick_ms,work_ms,growth,allocated_bytes\n");
        final int rounds=160;
        var alloc=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        if(!alloc.isThreadAllocatedMemorySupported())throw new IllegalStateException("allocation meter required");
        alloc.setThreadAllocatedMemoryEnabled(true);
        for(int u=0;u<rounds*3;u++){
            final int turn=u;
            test.runAtTickTime(330+u,()->{
                int logical=turn/3, which=(turn%3+logical)%3; // rotate each triplet
                var server=level.getServer();int n=server.getTickCount();
                double prev=server.getTickTimesNanos()[Math.floorMod(n-1,100)]/1e6;
                long before=alloc.getCurrentThreadAllocatedBytes();long start=System.nanoTime();int growth=frontier.tick(which,logical);
                double ms=(System.nanoTime()-start)/1e6;
                rows.append(logical).append(',').append(which).append(',').append(n).append(',').append(prev)
                    .append(',').append(ms).append(',').append(growth).append(',').append(alloc.getCurrentThreadAllocatedBytes()-before).append('\n');
            });
        }
        test.runAtTickTime(330+rounds*3,()->{
            var server=level.getServer();int n=server.getTickCount();
            rows.append(rounds).append(",-1,").append(n).append(',').append(server.getTickTimesNanos()[Math.floorMod(n-1,100)]/1e6).append(",0,0,0\n");
            frontier.verify();
            try {Files.writeString(Path.of("reports/myc-frontier-ticks.csv"),rows.toString());}
            catch(Exception e){throw new RuntimeException(e);}
            System.out.println("MYC_FRONTIER compared="+(FrontierCore.V*3*2)+" rings=3 oneHole=escaped allOtherWallPoints=closed");
            test.succeed();
        });
    }
}
