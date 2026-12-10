package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.CommonProxy;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonDestructionManager;
import com.github.alexthe666.iceandfire.enums.EnumParticles;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Breath look: fewer but bigger flames (size in FlameParticleMixin), on half of the stream's steps, and smoke rising
 * from the stream (white vapour for ice).
 */
@Mixin(value = IafDragonDestructionManager.class, remap = false)
public abstract class FlameMixin {
    @Redirect(method = "drawFlame", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
    private static int iafvivo$halfTheSteps(RandomSource r, int bound) { return r.nextInt(2); }

    @Redirect(method = "drawFlame", at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/iceandfire/CommonProxy;spawnDragonParticle(Lcom/github/alexthe666/iceandfire/enums/EnumParticles;DDDDDDLcom/github/alexthe666/iceandfire/entity/EntityDragonBase;)V"))
    private static void iafvivo$flameAndSmoke(CommonProxy proxy, EnumParticles p, double x, double y, double z, double vx, double vy, double vz, EntityDragonBase d) {
        proxy.spawnDragonParticle(p, x, y, z, vx, vy, vz, d);
        RandomSource r = d.getRandom();
        if (r.nextFloat() > 0.35f) return;
        // somewhere along the stream, toward its far end, drifting up
        double t = 0.25 + r.nextDouble() * 0.75;
        double sx = x + (d.burnParticleX - x) * t + (r.nextDouble() - 0.5) * 1.5;
        double sy = y + (d.burnParticleY - y) * t + (r.nextDouble() - 0.5) * 1.5;
        double sz = z + (d.burnParticleZ - z) * t + (r.nextDouble() - 0.5) * 1.5;
        boolean ice = p == EnumParticles.DragonIce;
        d.level().addParticle(ice ? ParticleTypes.CLOUD : ParticleTypes.LARGE_SMOKE, sx, sy, sz,
                (r.nextDouble() - 0.5) * 0.05, 0.04 + r.nextDouble() * 0.06, (r.nextDouble() - 0.5) * 0.05);
        if (!ice && r.nextFloat() < 0.25f)
            d.level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, sx, sy, sz, 0, 0.03, 0);
    }
}
