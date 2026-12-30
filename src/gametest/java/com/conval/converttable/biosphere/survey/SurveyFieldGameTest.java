package com.conval.converttable.biosphere.survey;
import com.conval.converttable.biosphere.engine.*;
import com.conval.converttable.biosphere.guide.*;
import com.conval.converttable.biosphere.registry.*;
import com.conval.converttable.biosphere.core.ClimateWire;
import com.conval.converttable.biosphere.altar.Rite;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import com.example.converttable.ConvertTable;
public final class SurveyFieldGameTest {
    static void ok(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    @GameTest(maxTicks=900)
    public void heldObservationAndFieldBookUseRuntimeFacts(GameTestHelper h){
        var l=h.getLevel();var at=h.absolutePos(new BlockPos(0,12,0));var p=h.makeMockServerPlayerInLevel();
        p.setNoGravity(true);p.setPos(at.getX()+.5,at.getY(),at.getZ()+2);
        var main=InteractionHand.MAIN_HAND;var off=InteractionHand.OFF_HAND;p.setItemInHand(main,new ItemStack(FrostRegistry.WAND));
        var op=UUID.randomUUID();var escort=UUID.randomUUID();
        h.onEachTick(()->{
            var seeded=BiosphereApi.seed(p,op,escort,at);if(seeded.equals("WAITING_IO"))return;
            ok(seeded.equals("OK"),"seed "+seeded);
            var id=((CoreEntity)l.getBlockEntity(at)).coreId();var d=new SurveyPacket.Look(7,33);
            ok(Observation.sample(p,d).field().isEmpty(),"no hand, no snapshot");
            p.setItemInHand(off,new ItemStack(FrostRegistry.SURVEY));
            var live=BiosphereApi.survey(p,id).orElseThrow();var raw=Observation.sample(p,d).field().orElseThrow(()->new AssertionError("no near core"));
            ok(raw.root().equals(at)&&raw.core().equals(id)&&raw.reaches().equals(live.core().distances()),"real core identity and lengths");
            ok(raw.holeCount()==live.suspectedHoles().size()&&raw.stoneCount()==live.core().appliedStones().size(),"real markers");
            var packet=GuidePacket.forReader(p);var authoritative=ClimateWire.Catalog.from(BiosphereApi.catalog(l));
            ok(packet.book().equals(authoritative),"all pools/terrain/biomes come from the live world's catalog");
            for(String lesson:List.of("root","read","summon","lens","inspect","enclose","climate","yield"))
                ok(l.getServer().getAdvancements().get(ConvertTable.id("snowline/"+lesson))!=null,"advancement loaded "+lesson);
            ok(p.getAdvancements().getOrStartProgress(l.getServer().getAdvancements().get(ConvertTable.id("snowline/inspect"))).isDone(),"observation really awards inspect");
            var real=RitePages.all();var ids=new HashSet<>();
            for(var r:real){ok(ids.add(r.id())&&Rite.match(r.left(),r.right(),r.rule().material,r.rule().amount)==r.rule(),"real unique recipe");
                ok(r.rule()!=Rite.RECAST||r.outcomes().size()==3&&r.outcomes().stream().noneMatch(s->s.is(r.leftStack().getItem())),"only the other three slates");
                ok(r.rule()!=Rite.SPIRIT||r.outcomes().isEmpty(),"spirit is not an item");}
            ok(real.stream().map(RitePages::rule).distinct().count()==Rite.values().length,"all seven ritual kinds");
            p.setPos(at.getX()+120.5,at.getY(),at.getZ());ok(Observation.sample(p,d).field().isEmpty(),"96-block bound");
            p.setItemInHand(off,ItemStack.EMPTY);ok(Observation.sample(p,d).field().isEmpty(),"stowed");
            System.out.println("SUR_NATIVE_SERVER held/offhand/stowed/distance; "+authoritative.pools().size()+" groups; "+
                authoritative.pools().stream().mapToInt(x->x.members().size()).sum()+" live keys; "+real.size()+" valid examples; eight advancement entries");
            h.succeed();
        });
    }
}
