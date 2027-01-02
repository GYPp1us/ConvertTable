package com.conval.converttable.biosphere.survey;

import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.conval.converttable.biosphere.engine.SurveyContours;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class SurveyPacket {
    private SurveyPacket(){}
    public static final int LIMIT=96;
    public record Look(long session,long serial) implements CustomPacketPayload {
        public static final Type<Look> TYPE=new Type<>(ConvertTable.id("oguna_look"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Look> CODEC=StreamCodec.of(
                (b,q)->{b.writeLong(q.session);b.writeLong(q.serial);},b->new Look(b.readLong(),b.readLong()));
        public Type<Look> type(){return TYPE;}
    }
    public record Aperture(BlockPos pos,int cells){}
    public record Stone(BlockPos pos,BiosphereApi.Stone kind){}
    public record Field(UUID world,UUID core,BlockPos root,long seq,String phase,String seal,
                        List<Integer> reaches,List<Aperture> holes,List<Stone> stones,int holeCount,int stoneCount,int wards,Optional<SurveyContours.Frame> contours){
        public Field{
            reaches=List.copyOf(reaches);holes=List.copyOf(holes);stones=List.copyOf(stones);contours=Objects.requireNonNull(contours);
            if(reaches.size()!=3||reaches.stream().anyMatch(i->i<0)||holes.size()>LIMIT||stones.size()>LIMIT
                    ||holeCount<holes.size()||stoneCount<stones.size()||wards<0||wards>stoneCount
                    ||contours.isPresent()&&!contours.get().core().equals(core))
                throw new IllegalArgumentException("Inconsistent survey snapshot");
        }
    }
    public record Frame(long session,long serial,String dimension,Optional<Field> field) implements CustomPacketPayload {
        public static final Type<Frame> TYPE=new Type<>(ConvertTable.id("oguna_frame"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Frame> CODEC=new StreamCodec<>() {
            public void encode(RegistryFriendlyByteBuf b,Frame m){
                b.writeLong(m.session); b.writeLong(m.serial); b.writeUtf(m.dimension,256); b.writeBoolean(m.field.isPresent());
                if(m.field.isEmpty())return;
                var f=m.field.get(); b.writeUUID(f.world);b.writeUUID(f.core);b.writeBlockPos(f.root);b.writeLong(f.seq);
                b.writeUtf(f.phase,36);b.writeUtf(f.seal,36);for(int r:f.reaches)b.writeVarInt(r);
                b.writeVarInt(f.holeCount);b.writeVarInt(f.stoneCount);b.writeVarInt(f.wards);
                b.writeVarInt(f.holes.size());for(var h:f.holes){b.writeBlockPos(h.pos);b.writeVarInt(h.cells);}
                b.writeVarInt(f.stones.size());for(var s:f.stones){b.writeBlockPos(s.pos);b.writeEnum(s.kind);}
                b.writeBoolean(f.contours.isPresent());f.contours.ifPresent(geometry->SurveyContours.CODEC.encode(b,geometry));
            }
            public Frame decode(RegistryFriendlyByteBuf b){
                long session=b.readLong(),serial=b.readLong(); String dim=b.readUtf(256);
                if(!b.readBoolean())return new Frame(session,serial,dim,Optional.empty());
                UUID world=b.readUUID(), core=b.readUUID();var pos=b.readBlockPos();long seq=b.readLong();
                String phase=b.readUtf(36),seal=b.readUtf(36);
                var radii=List.of(b.readVarInt(),b.readVarInt(),b.readVarInt());
                int hc=b.readVarInt(),sc=b.readVarInt(),wards=b.readVarInt();
                var h=new ArrayList<Aperture>(); var s=new ArrayList<Stone>();
                for(int n=bound(b.readVarInt());n>0;n--)h.add(new Aperture(b.readBlockPos(),b.readVarInt()));
                for(int n=bound(b.readVarInt());n>0;n--)s.add(new Stone(b.readBlockPos(),b.readEnum(BiosphereApi.Stone.class)));
                return new Frame(session,serial,dim,Optional.of(new Field(world,core,pos,seq,phase,seal,radii,List.copyOf(h),List.copyOf(s),hc,sc,wards,b.readBoolean()?Optional.of(SurveyContours.CODEC.decode(b)):Optional.empty())));
            }
        };
        private static int bound(int n){if(n<0||n>LIMIT)throw new IllegalArgumentException("Invalid visor sample count "+n);return n;}
        public Type<Frame> type(){return TYPE;}
    }
}
