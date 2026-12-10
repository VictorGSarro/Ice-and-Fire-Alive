package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Orders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** wandering on foot (staff), or lying dazed after a fall: it doesn't take off by itself */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonFlightGateMixin {
    @Inject(method = "isAllowedToTriggerFlight()Z", at = @At("RETURN"), cancellable = true)
    private void iafvivo$gate(CallbackInfoReturnable<Boolean> cir) {
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        if (cir.getReturnValueZ() && (!Orders.mayFly(d) || dev.iafvivo.Flight.grounded(d))) cir.setReturnValue(false);
    }

    /** knocked flat (stunned): its AI doesn't move it either */
    @Inject(method = "canMove()Z", at = @At("RETURN"), cancellable = true)
    private void iafvivo$stunned(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && dev.iafvivo.Acts.stunned((EntityDragonBase) (Object) this)) cir.setReturnValue(false);
    }
}
