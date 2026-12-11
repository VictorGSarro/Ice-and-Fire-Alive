package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Stride;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** On the ground: the limbs lead and the body follows, never faster than the legs can step, never onto nothing. */
@Mixin(value = Entity.class, remap = false)
public abstract class DragonStrideMixin {
    @ModifyVariable(method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Vec3 iafvivo$limitStride(Vec3 motion) {
        if (!((Object) this instanceof EntityDragonBase d) || !Stride.onFeet(d) || !d.onGround()) return motion;
        net.minecraft.world.entity.player.Player rider = d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player p ? p : null;
        // ridden: decided where the rider steers (his client); on its own: on the server
        if (rider != null ? d.isControlledByLocalInstance() : !d.level().isClientSide) {
            Vec3 m = Stride.edge(d, rider, motion);
            if (m != null) {
                d.setDeltaMovement(m.x, d.getDeltaMovement().y, m.z);
                return m;
            }
        }
        double h = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if ((dev.iafvivo.Acts.locked(d) || rider == null && dev.iafvivo.Posture.changing(d)) && (rider != null ? d.isControlledByLocalInstance() : !d.level().isClientSide)) {   // eating, stroked, knocked flat
            d.setDeltaMovement(0, d.getDeltaMovement().y, 0);
            return new Vec3(0, motion.y, 0);
        }
        if (rider != null && dev.iafvivo.Flight.settling(d)) {                // just landed: it finishes setting down first
            d.setDeltaMovement(0, d.getDeltaMovement().y, 0);
            return new Vec3(0, motion.y, 0);
        }
        if (rider != null && h > 1e-6) {
            // ridden: its own pace by growth stage (walk, or gallop with shift: the shift slowdown doesn't apply)
            double input = Stride.running(d) ? 1.0 : Math.min(1.0, Math.sqrt(rider.zza * rider.zza + rider.xxa * rider.xxa));
            double k = Stride.groundSpeed(d) * input / h;
            motion = new Vec3(motion.x * k, motion.y, motion.z * k);
            h = Stride.groundSpeed(d) * input;
        }
        if (rider == null && !d.level().isClientSide && h > 1e-4) {
            // on its own it walks where it faces: a path that bends away is followed by turning (smoothly) and going
            // round, slowing down while it turns, never by sliding sideways or snapping round
            Vec3 f = Vec3.directionFromRotation(0, d.yBodyRot);
            double cos = (motion.x * f.x + motion.z * f.z) / h;
            double nx = motion.x / h * 0.3 + f.x * 0.7, nz = motion.z / h * 0.3 + f.z * 0.7, nl = Math.sqrt(nx * nx + nz * nz);
            double sp = h * Mth.clamp((cos + 0.3) / 1.3, 0.1, 1.0);
            if (nl > 1e-4) { motion = new Vec3(nx / nl * sp, motion.y, nz / nl * sp); h = sp; }
        }
        if (rider == null && !d.level().isClientSide && h > 0.02 && Stride.aiRun(d)) {
            // on its own with a reason to hurry (a target, or its owner far ahead): it gallops
            double want = Stride.groundSpeed(d) * 0.85;
            if (h < want) { double k = want / h; motion = new Vec3(motion.x * k, motion.y, motion.z * k); h = want; }
        }
        if (h < 1e-6) { Stride.allowedSpeed(d, 0); return motion; }
        double v = Stride.allowedSpeed(d, h);
        if (v >= h) return motion;
        double k = v / h;
        Vec3 dm = d.getDeltaMovement();
        d.setDeltaMovement(dm.x * k, dm.y, dm.z * k);
        return new Vec3(motion.x * k, motion.y, motion.z * k);
    }
}
