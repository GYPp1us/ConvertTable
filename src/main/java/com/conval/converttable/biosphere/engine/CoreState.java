package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import java.io.*;
import java.util.*;

/** Persisted core identity, monotonic revisions, three independent waves, exact bed provenance and one book. */
final class CoreState {
    enum Origin { WORLDGEN, ENROLLED, ECO, HARVEST_VOID, PLAYER, UNKNOWN }
    enum Ring { OUTER, MIDDLE, INNER }
    static final class Bed {
        String role,initialBiome,state,slate,original; Origin origin;int cost;long revision,ashSince=-1;boolean ash,clear;
        Bed(String role,String biome,String state,Origin origin,boolean clear){this.role=role;this.initialBiome=biome;this.state=state;this.original=state;this.origin=origin;this.clear=clear;this.slate="open";}
        void write(DataOutput out)throws IOException{out.writeUTF(role);out.writeUTF(initialBiome);out.writeUTF(state);out.writeUTF(original);out.writeUTF(slate);out.writeByte(origin.ordinal());out.writeInt(cost);out.writeLong(revision);out.writeLong(ashSince);out.writeBoolean(ash);out.writeBoolean(clear);}
        static Bed read(DataInput in)throws IOException{String role=in.readUTF(),b=in.readUTF(),s=in.readUTF(),orig=in.readUTF(),sl=in.readUTF();var bed=new Bed(role,b,s,Origin.values()[in.readUnsignedByte()],false);bed.original=orig;bed.slate=sl;bed.cost=in.readInt();bed.revision=in.readLong();bed.ashSince=in.readLong();bed.ash=in.readBoolean();bed.clear=in.readBoolean();return bed;}
    }
    final UUID id,owner;final long root,birth; long speedRemainder;long rev=1,climateRev=1,sealRev=1,loadedTick,clock100,frontierCommits,seq=1;
    boolean retired;String pool="meadow",key="";final Map<String,Long> cursors=new HashMap<>();
    final Wave[] rings=new Wave[3];Closure closure;Closure.Aperture probe;final LongOpenHashSet testedHoles=new LongOpenHashSet();
    Long2ObjectLinkedOpenHashMap<Bed> beds=new Long2ObjectLinkedOpenHashMap<>();final Long2ObjectOpenHashMap<String> stones=new Long2ObjectOpenHashMap<>();
    final ClaimSet claims=new ClaimSet();final LongOpenHashSet protectedEdits=new LongOpenHashSet();
    final Long2IntOpenHashMap leaks=new Long2IntOpenHashMap();final LongOpenHashSet candidates=new LongOpenHashSet();
    Book book=new Book();String reason="SPROUTING";
    CoreState(UUID id,UUID owner,long root,long birth){this.id=id;this.owner=owner;this.root=root;this.birth=birth;restart();}
    void restart(){for(int i=0;i<3;i++)rings[i]=new Wave(root);closure=new Closure(root);probe=null;testedHoles.clear();leaks.clear();seq++;}
    int limit(int ring){long t=clock100/100;long delay=ring*10L;if(t<delay)return -1;return (int)Math.min(Integer.MAX_VALUE-18,(t-delay)/(ring==2?5:2)*10);}
    int lux(){return stones.isEmpty()?0:(int)Math.min(3,stones.values().stream().filter("LUX"::equals).count());}
    boolean ward(){return stones.containsValue("WARD");}
    int tempo(){if(stones.isEmpty())return 10000;if(stones.containsValue("FROZEN"))return 0;return (100+15*lux())*(stones.containsValue("SLOW")?35:100);}
    byte[] encode()throws IOException{var bytes=new ByteArrayOutputStream();try(var o=new DataOutputStream(bytes)){
        o.writeInt(0x454e4703);uuid(o,id);uuid(o,owner);o.writeLong(root);o.writeLong(birth);o.writeLong(rev);o.writeLong(climateRev);o.writeLong(sealRev);o.writeLong(loadedTick);o.writeLong(clock100);o.writeLong(speedRemainder);o.writeLong(frontierCommits);o.writeLong(seq);o.writeBoolean(retired);o.writeUTF(pool);o.writeUTF(key);o.writeInt(cursors.size());for(var e:cursors.entrySet()){o.writeUTF(e.getKey());o.writeLong(e.getValue());}o.writeInt(beds.size());for(var e:beds.long2ObjectEntrySet()){o.writeLong(e.getLongKey());e.getValue().write(o);}o.writeInt(stones.size());for(var e:stones.long2ObjectEntrySet()){o.writeLong(e.getLongKey());o.writeUTF(e.getValue());}for(var set:List.of(claims,protectedEdits)){o.writeInt(set.size());for(long v:set)o.writeLong(v);}book.write(o);for(var ring:rings)ring.write(o);}
        return bytes.toByteArray();}
    static CoreState decode(byte[] bytes)throws IOException{try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){if(in.readInt()!=0x454e4703)throw new IOException("Unknown core state schema");var c=new CoreState(uuid(in),uuid(in),in.readLong(),in.readLong());
        c.rev=in.readLong();c.climateRev=in.readLong();c.sealRev=in.readLong();c.loadedTick=in.readLong();c.clock100=in.readLong();c.speedRemainder=in.readLong();c.frontierCommits=in.readLong();c.seq=in.readLong();c.retired=in.readBoolean();c.pool=in.readUTF();c.key=in.readUTF();int deck=Wave.bound(in.readInt(),1<<15);for(int i=0;i<deck;i++)c.cursors.put(in.readUTF(),in.readLong());int n=Wave.bound(in.readInt(),2_000_000);for(int i=0;i<n;i++)c.beds.put(in.readLong(),Bed.read(in));n=Wave.bound(in.readInt(),1<<18);for(int i=0;i<n;i++)c.stones.put(in.readLong(),in.readUTF());for(var set:List.of(c.claims,c.protectedEdits)){n=Wave.bound(in.readInt(),8_000_000);for(int i=0;i<n;i++)set.add(in.readLong());}c.book=Book.read(in);for(int i=0;i<3;i++)c.rings[i]=Wave.read(in);if(in.available()!=0)throw new IOException("Trailing core data");return c;}}
    static void uuid(DataOutput o,UUID id)throws IOException{o.writeLong(id.getMostSignificantBits());o.writeLong(id.getLeastSignificantBits());}
    static UUID uuid(DataInput in)throws IOException{return new UUID(in.readLong(),in.readLong());}
}
