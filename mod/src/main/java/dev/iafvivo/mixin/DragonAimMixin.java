package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Lock;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With a locked target the rider's fire goes at the target instead of wherever the rider looks. */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonAimMixin {
    /** the rider's breath reaches twice as far (it was 10 blocks per stage), as far as the flames are drawn */
    @ModifyVariable(method = "rayTraceRider(Lnet/minecraft/world/entity/Entity;DF)Lnet/minecraft/world/phys/HitResult;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double iafvivo$longerBreath(double dist) { return dist * 2.0; }

    @Inject(method = "rayTraceRider(Lnet/minecraft/world/entity/Entity;DF)Lnet/minecraft/world/phys/HitResult;",
            at = @At("HEAD"), cancellable = true)
    private void iafvivo$aimAtLock(Entity rider, double dist, float partial, CallbackInfoReturnable<HitResult> cir) {
        LivingEntity t = Lock.target((EntityDragonBase) (Object) this);
        if (t != null) cir.setReturnValue(new EntityHitResult(t, t.getBoundingBox().getCenter()));
    }
}
