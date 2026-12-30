package com.conval.converttable.biosphere.guide;

import com.conval.converttable.biosphere.engine.BiosphereApi;
import com.conval.converttable.biosphere.escort.EscortSpirit;
import com.example.converttable.ConvertTable;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.level.ServerPlayer;

/** Criteria about actions are awarded only by the authoritative action/observation, never by a page turn or a client flag. */
public final class FieldLessons {
    private FieldLessons(){}
    public static void register(){
        ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
            if(entity instanceof EscortSpirit spirit && spirit.owner()!=null && world.getPlayerByUUID(spirit.owner()) instanceof ServerPlayer p)
                award(p,"summon");
        });
    }
    public static void award(ServerPlayer player,String lesson) {
        var entry=player.level().getServer().getAdvancements().get(ConvertTable.id("snowline/"+lesson));
        // A resource pack can deliberately remove an advancement; that does not disable the instrument.
        if(entry!=null&&entry.value().criteria().containsKey("witness")&&!player.getAdvancements().getOrStartProgress(entry).isDone())
            player.getAdvancements().award(entry,"witness");
    }
    public static void witness(ServerPlayer player, boolean owner, BiosphereApi.Survey s){
        award(player,"inspect");
        if(!owner)return;
        if(!s.core().key().isEmpty())award(player,"climate");
        if("CLOSED".equals(s.core().seal()))award(player,"enclose");
        if(s.core().outputSlot().count()>0)award(player,"yield");
    }
}
