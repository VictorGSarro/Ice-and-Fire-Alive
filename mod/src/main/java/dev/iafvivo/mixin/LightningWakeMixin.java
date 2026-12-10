package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import dev.iafvivo.Rest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** the lightning dragon has its own waking time (not the base one): sleeping off its wounds, that doesn't wake it either */
@Mixin(value = EntityLightningDragon.class, remap = false)
public abstract class LightningWakeMixin {
    @Inject(method = "isTimeToWake()Z", at = @At("RETURN"), cancellable = true)
    private void iafvivo$rest(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && Rest.resting((EntityLightningDragon) (Object) this)) cir.setReturnValue(false);
    }
}
