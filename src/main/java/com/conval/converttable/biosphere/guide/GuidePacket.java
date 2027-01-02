package com.conval.converttable.biosphere.guide;

import com.conval.converttable.biosphere.core.ClimateWire;
import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.example.converttable.ConvertTable;
import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Immutable, reader-initiated print of the same catalogue that drives the actual core. */
public record GuidePacket(String dimension, ClimateWire.Catalog book) implements CustomPacketPayload {
    public static final Type<GuidePacket> TYPE = new Type<>(ConvertTable.id("snow_field_guide"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GuidePacket> CODEC = new StreamCodec<>() {
        public void encode(RegistryFriendlyByteBuf b, GuidePacket p) {
            b.writeUtf(p.dimension,256);
            b.writeVarInt(p.book.pools().size());
            for(var pool:p.book.pools()) {
                b.writeUtf(pool.id(),256); b.writeUtf(pool.terrain(),256);
                b.writeVarInt(pool.members().size());
                for(var row:pool.members()) { b.writeUtf(row.item(),256); b.writeUtf(row.biome(),256); }
            }
        }
        public GuidePacket decode(RegistryFriendlyByteBuf b) {
            String dimension=b.readUtf(256);
            int n=count(b,512), total=0;
            var pools=new ArrayList<ClimateWire.Pool>(n);
            for(int i=0;i<n;i++) {
                String id=b.readUtf(256), terrain=b.readUtf(256); int m=count(b,256);
                if((total+=m)>4096) throw new IllegalArgumentException("Oversized field guide");
                var members=new ArrayList<ClimateWire.Member>(m);
                for(int j=0;j<m;j++)members.add(new ClimateWire.Member(b.readUtf(256),b.readUtf(256)));
                pools.add(new ClimateWire.Pool(id,terrain,List.copyOf(members)));
            }
            return new GuidePacket(dimension,new ClimateWire.Catalog(List.copyOf(pools)));
        }
    };
    private static int count(RegistryFriendlyByteBuf b,int max) {
        int n=b.readVarInt(); if(n<1||n>max)throw new IllegalArgumentException("Invalid guide row count: "+n);return n;
    }
    public static GuidePacket forReader(ServerPlayer reader) {
        return new GuidePacket(reader.level().dimension().identifier().toString(),ClimateWire.Catalog.from(BiosphereApi.catalog(reader.level())));
    }
    public Type<GuidePacket> type(){return TYPE;}
}
