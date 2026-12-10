package dev.iafvivo.mixin;

import dev.iafvivo.client.Outline;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** the far roar: the players it found glow for this player only */
@Mixin(value = Minecraft.class, remap = false)
public abstract class OutlineMixin {
    @Inject(method = "shouldEntityAppearGlowing(Lnet/minecraft/world/entity/Entity;)Z", at = @At("RETURN"), cancellable = true)
    private void iafvivo$roared(Entity e, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && Outline.glows(e)) cir.setReturnValue(true);
    }
}
