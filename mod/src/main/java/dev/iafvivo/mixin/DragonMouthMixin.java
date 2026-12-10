package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Lock;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Flames leave from the mouth: on the client, the mouth of the model as drawn; on the server, for a ridden dragon,
 * from where its head points (the rider's aim or the locked target).
 */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonMouthMixin {
    @Inject(method = "getHeadPosition()Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"), cancellable = true)
    private void iafvivo$mouth(CallbackInfoReturnable<Vec3> cir) {
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        if (d.level().isClientSide) {                       // client: the mouth as the model is drawn right now
            Vec3 mouth = dev.iafvivo.MouthCache.get(d);
            if (mouth != null) { cir.setReturnValue(mouth); return; }
        }
        if (!d.isBreathingFire() || !(d.getControllingPassenger() instanceof Player rider)) return;
        Vec3 head = cir.getReturnValue();
        Vec3 base = d.position().add(0, d.getBbHeight() * 0.75, 0);
        double len = head.distanceTo(base);
        LivingEntity t = d.level().isClientSide ? null : Lock.target(d);
        Vec3 dir = t != null ? t.getBoundingBox().getCenter().subtract(base).normalize() : rider.getLookAngle();
        cir.setReturnValue(base.add(dir.scale(len)));
    }
}
