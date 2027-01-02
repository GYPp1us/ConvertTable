package com.conval.converttable.biosphere.guide;
import com.conval.converttable.biosphere.survey.LensOverlay;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
public final class FieldGuideClient implements ClientModInitializer {
    public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(GuidePacket.TYPE,(book,ctx)->{
            var mc=ctx.client();if(mc.level!=null && mc.level.dimension().identifier().toString().equals(book.dimension()))
                mc.gui.setScreen(new GuideScreen(book.book()));
        });
        LensOverlay.register();
    }
}
