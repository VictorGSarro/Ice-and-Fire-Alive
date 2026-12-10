package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Flight;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ridden flight (see Flight): crosshair-guided travel, wing states, one tap of space to take off, shift brakes. */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonFlightMixin {
    @Inject(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
    private void iafvivo$fly(Vec3 input, CallbackInfo ci) {
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        if (dev.iafvivo.FluteDown.travel(d, ci)) return;                 // called by the flute: hovering down
        if (!d.allowLocalMotionControl || !(d.getControllingPassenger() instanceof Player rider)) return;
        if (Flight.grounded(d)) { d.setFlying(false); d.setHovering(false); return; }    // falling out of the sky: no catching itself
        if (!(d.isFlying() || d.isHovering()) || d.isInWater() || !d.isControlledByLocalInstance()) return;
        Flight.travel(d, rider);
        ci.cancel();
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void iafvivo$wings(CallbackInfo ci) {
        Flight.trackLanding((EntityDragonBase) (Object) this);
        Flight.afterTick((EntityDragonBase) (Object) this);
        dev.iafvivo.Stride.smoothTurn((EntityDragonBase) (Object) this);
    }

    /** the flute high up: hover down instead of dropping out of the sky */
    @Inject(method = "onHearFlute(Lnet/minecraft/world/entity/player/Player;)V", at = @At("HEAD"), cancellable = true)
    private void iafvivo$fluteDown(Player p, CallbackInfo ci) {
        if (dev.iafvivo.FluteDown.hear((EntityDragonBase) (Object) this, p)) ci.cancel();
    }

    @Inject(method = "isDiving()Z", at = @At("HEAD"), cancellable = true)
    private void iafvivo$dive(CallbackInfoReturnable<Boolean> cir) {
        if (Flight.diving((EntityDragonBase) (Object) this)) cir.setReturnValue(true);
    }

    /** take off with one tap of space (Ice and Fire wanted it held for a second) */
    @ModifyConstant(method = "updateRider()V", constant = @Constant(intValue = 20, ordinal = 0))
    private int iafvivo$quickTakeoff(int ticks) {
        // just landed: space has to be let go and pressed again before it takes off
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        return Flight.takeoffHeld(d) || Flight.grounded(d) ? Integer.MAX_VALUE : 1;
    }

    /** space in the water: take off straight from it */
    @Inject(method = "updateRider()V", at = @At("TAIL"))
    private void iafvivo$waterTakeoff(CallbackInfo ci) {
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        if (d.getControllingPassenger() instanceof Player && d.isGoingUp() && d.isInWater() && !d.isFlying() && !d.isHovering()) {
            d.setHovering(true);
            d.setDeltaMovement(d.getDeltaMovement().add(0, 0.6, 0));
        }
    }

    /** shift in the air brakes (see Flight) instead of changing the dragon's command */
    @Redirect(method = "updateRider()V", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;setCommand(I)V"))
    private void iafvivo$noCommand(EntityDragonBase self, int command) {
        if (!(self.getControllingPassenger() instanceof Player)) self.setCommand(command);
    }
}
