package com.example.converttable.mixin;

import com.example.converttable.TuningOrbit;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class TuningUseMixin {
    @Inject(method="startUseItem",at=@At("HEAD"),cancellable=true)
    private void convertTable$useOrbit(CallbackInfo ci) {
        if (TuningOrbit.use()) ci.cancel();
    }
}
