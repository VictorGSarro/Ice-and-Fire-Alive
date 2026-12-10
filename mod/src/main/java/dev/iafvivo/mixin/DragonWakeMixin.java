package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Rest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** sleeping off its wounds: the time of day doesn't wake it */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonWakeMixin {
    @Inject(method = "isTimeToWake()Z", at = @At("RETURN"), cancellable = true)
    private void iafvivo$rest(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && Rest.resting((EntityDragonBase) (Object) this)) cir.setReturnValue(false);
    }
}
