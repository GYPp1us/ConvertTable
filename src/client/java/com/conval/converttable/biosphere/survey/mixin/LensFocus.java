package com.conval.converttable.biosphere.survey.mixin;

import com.conval.converttable.biosphere.registry.FrostRegistry;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class LensFocus {
    @Inject(method="getFieldOfViewModifier",at=@At("RETURN"),cancellable=true)
    private void ogunaFocus(boolean firstPerson,float effectScale,CallbackInfoReturnable<Float> result){
        var p=(AbstractClientPlayer)(Object)this;
        if(firstPerson&&com.conval.converttable.biosphere.survey.Observation.holding(p)&&p.isUsingItem()&&p.getUseItem().is(FrostRegistry.SURVEY))result.setReturnValue(result.getReturnValue()*.35f);
    }
}
