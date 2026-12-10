package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Lock;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the rider aims (right click held) the dragon keeps its heading and the camera turns freely; only the head
 * follows the crosshair. On release the body turns back to the camera slowly.
 */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonRideAimMixin {
    @Redirect(method = "positionRider", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;setYRot(F)V"))
    private void iafvivo$keepHeading(EntityDragonBase self, float yaw) {
        self.setYRot(Lock.riderYaw(self, yaw));
    }

    @Redirect(method = "positionRider", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;setYHeadRot(F)V"))
    private void iafvivo$keepHead(EntityDragonBase self, float yaw) {
        if (Lock.aiming(self)) return;
        self.setYHeadRot(Lock.settling(self) ? self.getYRot() : yaw);
    }

    /** the rider goes up and down with the body in a hopping turn */
    @Inject(method = "positionRider", at = @At("TAIL"))
    private void iafvivo$hopRider(Entity passenger, Entity.MoveFunction move, CallbackInfo ci) {
        EntityDragonBase self = (EntityDragonBase) (Object) this;
        // the rider follows the drawn body (lifted, pitched, rolled): always down on its back
        if (self.level().isClientSide && self.hasPassenger(passenger)) {
            net.minecraft.world.phys.Vec3 seat = dev.iafvivo.SeatCache.get(self);
            if (seat != null) { passenger.setPos(passenger.getX() + seat.x, passenger.getY() + seat.y, passenger.getZ() + seat.z); return; }
        }
        Lock.Turn tr = Lock.standingTurn(self);
        if (tr == null || tr.clip.air == null || passenger != self.getControllingPassenger()) return;
        float bpu = self.getRenderSize() / 3f / 16f;
        passenger.setPos(passenger.getX(), passenger.getY() + tr.clip.lift(tr.t) * bpu, passenger.getZ());
    }
}
