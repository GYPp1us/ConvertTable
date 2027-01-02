package com.conval.converttable.biosphere.guide;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
public final class FieldGuide implements ModInitializer {
    public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(GuidePacket.TYPE,GuidePacket.CODEC);
        FieldLessons.register();
        com.conval.converttable.biosphere.survey.Observation.register();
    }
}
