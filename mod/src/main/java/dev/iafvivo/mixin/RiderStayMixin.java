package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shift never throws you off a dragon (shift + forward is the gallop, shift in the air brakes): getting off is its own key. */
@Mixin(value = Player.class, remap = false)
public abstract class RiderStayMixin {
    @Inject(method = "wantsToStopRiding()Z", at = @At("HEAD"), cancellable = true)
    private void iafvivo$runInsteadOfDismount(CallbackInfoReturnable<Boolean> cir) {
        Player p = (Player) (Object) this;
        if (p.getVehicle() instanceof EntityDragonBase) cir.setReturnValue(false);   // getting off is its own key (Ride, key.iafvivo.dismount)
    }
}
