package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityFireDragon;
import com.github.alexthe666.iceandfire.entity.EntityIceDragon;
import com.github.alexthe666.iceandfire.entity.EntityLightningDragon;
import dev.iafvivo.Lock;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** With a locked target the rider's fire charge flies at the target instead of along the rider's look. */
@Mixin(value = {EntityFireDragon.class, EntityIceDragon.class, EntityLightningDragon.class}, remap = false)
public abstract class DragonChargeMixin {
    @Redirect(method = "riderShootFire", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 iafvivo$aimCharge(Entity controller) {
        Vec3 dir = Lock.chargeDirection((EntityDragonBase) (Object) this);
        return dir != null ? dir : controller.getLookAngle();
    }
}
