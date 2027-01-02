package com.conval.converttable.biosphere.guide;
import static org.junit.jupiter.api.Assertions.*;
import com.conval.converttable.biosphere.core.ClimateWire;
import com.conval.converttable.biosphere.survey.SurveyPacket;
import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.conval.converttable.biosphere.engine.SurveyContours;
import com.conval.converttable.biosphere.altar.Rite;
import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
class GuidePacketsTest {
    private static RegistryFriendlyByteBuf buffer(){return new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);}
    @Test void dataPackNamesAndEveryVariantSurviveTheWire() {
        var rows=new ArrayList<ClimateWire.Member>();
        for(int i=0;i<64;i++)rows.add(new ClimateWire.Member("custom:key_"+i,"custom:valley_"+i));
        var packet=new GuidePacket("custom:alpine",new ClimateWire.Catalog(List.of(new ClimateWire.Pool("custom-range","new-terrain",rows),
            new ClimateWire.Pool("short","cave",List.of(new ClimateWire.Member("minecraft:ice","minecraft:frozen_peaks"))))));
        var b=buffer();try{GuidePacket.CODEC.encode(b,packet);assertEquals(packet,GuidePacket.CODEC.decode(b));assertEquals(0,b.readableBytes());}finally{b.release();}
    }
    @Test void rejectOversizeWithoutAllocatingUnboundedLists(){
        var b=buffer();try{b.writeUtf("minecraft:overworld");b.writeVarInt(513);assertThrows(IllegalArgumentException.class,()->GuidePacket.CODEC.decode(b));}finally{b.release();}
    }
    @Test void observedFieldIncludesItsDimensionSessionAndAllCappedCounts(){
        var holes=new ArrayList<SurveyPacket.Aperture>();var stones=new ArrayList<SurveyPacket.Stone>();
        for(int i=0;i<SurveyPacket.LIMIT;i++){var p=new BlockPos(-i,87,i);holes.add(new SurveyPacket.Aperture(p,3));stones.add(new SurveyPacket.Stone(p,BiosphereApi.Stone.WARD));}
        var core=UUID.randomUUID();var origin=new BlockPos(-3336,72,87);
        var realShape=new SurveyContours.Frame(SurveyContours.State.READY,core,80,900,12,origin,0,2,0,0,7,4,
                List.of(new SurveyContours.Segment(2,origin,origin.east(3))));
        for(var field:List.of(Optional.<SurveyPacket.Field>empty(),Optional.of(new SurveyPacket.Field(UUID.randomUUID(),core,new BlockPos(-3333,76,90),23,"SPROUTING","OPEN",List.of(100,70,40),holes,stones,500,320,220,Optional.of(realShape))))){
            var packet=new SurveyPacket.Frame(7,95,"custom:moon",field);var b=buffer();try{SurveyPacket.Frame.CODEC.encode(b,packet);assertEquals(packet,SurveyPacket.Frame.CODEC.decode(b));assertEquals(0,b.readableBytes());}finally{b.release();}
        }
    }
    @Test void viewerExamplesAreUnorderedUniqueAndHaveNoAmbiguousAlternatives() {
        var all=RitePages.all();assertEquals(29,all.size());assertEquals(29,all.stream().map(r->r.rule()+"/"+r.left()+"/"+r.right()).distinct().count());
        for(var r:all){var expected=r.rule();assertSame(expected,Rite.match(r.left(),r.right(),expected.material,expected.amount));assertSame(expected,Rite.match(r.right(),r.left(),expected.material,expected.amount));}
        assertEquals(4,all.stream().filter(r->r.rule()==Rite.RECAST).count());assertEquals(6,all.stream().filter(r->r.rule()==Rite.SPIRIT).count());
    }
}
