package dev.iafvivo.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** lets the edge warning play the dragon's own hurt sound */
@Mixin(value = LivingEntity.class, remap = false)
public interface LivingSoundAccess {
    @Invoker("getHurtSound") SoundEvent iafvivo$hurtSound(DamageSource source);
}
