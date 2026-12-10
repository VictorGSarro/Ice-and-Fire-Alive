package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Grapple;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In a duel in the air nobody steers (the server moves the pair). Ice and Fire takes a passenger that isn't steering
 * for prey in its mouth (and drops it): the rider of a dueling dragon stays in the saddle instead.
 */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonGrappleMixin {
    @Inject(method = "getControllingPassenger()Lnet/minecraft/world/entity/LivingEntity;", at = @At("RETURN"), cancellable = true)
    private void iafvivo$locked(CallbackInfoReturnable<LivingEntity> cir) {
        if (cir.getReturnValue() != null && Grapple.locked((EntityDragonBase) (Object) this)) cir.setReturnValue(null);
    }

    @Inject(method = "updatePreyInMouth(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void iafvivo$riderNotPrey(Entity rider, CallbackInfo ci) {
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        if (!(rider instanceof Player) || !Grapple.locked(d)) return;
        Vec3 at = d.getRiderPosition();
        rider.setPos(at.x, at.y + rider.getBbHeight(), at.z);   // in the saddle, as Ice and Fire seats its rider
        ci.cancel();
    }
}
