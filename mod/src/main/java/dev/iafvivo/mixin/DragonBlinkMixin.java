package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Blink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** irregular blinking while awake, slow blinking when tired (replaces the fixed 2.5 s rhythm) */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonBlinkMixin {
    @Inject(method = "isBlinking()Z", at = @At("HEAD"), cancellable = true)
    private void iafvivo$blink(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(Blink.isBlinking((EntityDragonBase) (Object) this));
    }
}
