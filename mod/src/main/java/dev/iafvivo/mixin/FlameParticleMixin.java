package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.client.particle.ParticleDragonFlame;
import com.github.alexthe666.iceandfire.client.particle.ParticleDragonFrost;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Breath particles drawn 3.5x bigger (fewer of them are spawned, see FlameMixin). */
@Mixin(value = {ParticleDragonFlame.class, ParticleDragonFrost.class}, remap = false)
public abstract class FlameParticleMixin {
    @Inject(method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLcom/github/alexthe666/iceandfire/entity/EntityDragonBase;I)V",
            at = @At("RETURN"))
    private void iafvivo$bigger(CallbackInfo ci) { ((Particle) (Object) this).scale(3.5f); }
}
