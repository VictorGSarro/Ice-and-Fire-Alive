package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Steer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** on the ground, unridden: our own steering (Steer) in place of Ice and Fire's ground move helper */
@Mixin(targets = "com.github.alexthe666.iceandfire.entity.IafDragonFlightManager$GroundMoveHelper", remap = false)
public abstract class GroundSteerMixin extends MoveControl {
    private GroundSteerMixin(Mob mob) { super(mob); }

    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true)
    private void iafvivo$steer(CallbackInfo ci) {
        if (!(mob instanceof EntityDragonBase d) || operation != MoveControl.Operation.MOVE_TO) return;
        int r = Steer.tick(d, wantedX, wantedY, wantedZ, speedModifier);
        if (r == 0) return;
        if (r == 2) operation = MoveControl.Operation.WAIT;
        ci.cancel();
    }
}
