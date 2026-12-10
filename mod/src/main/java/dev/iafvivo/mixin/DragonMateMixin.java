package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Pair;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** a dragon in a pair breeds only with its partner, flowers or not */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonMateMixin {
    @Inject(method = "canMate(Lnet/minecraft/world/entity/animal/Animal;)Z", at = @At("HEAD"), cancellable = true)
    private void iafvivo$onlyItsPair(Animal other, CallbackInfoReturnable<Boolean> cir) {
        if (!Pair.mayBreed((EntityDragonBase) (Object) this, other)) cir.setReturnValue(false);
    }
}
