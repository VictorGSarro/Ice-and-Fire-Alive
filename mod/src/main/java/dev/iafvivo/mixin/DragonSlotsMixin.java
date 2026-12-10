package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.ArmorSync;
import net.minecraft.world.Container;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** armour (or the saddle) put on or taken off: everyone sees it right away */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonSlotsMixin {
    @Inject(method = "containerChanged(Lnet/minecraft/world/Container;)V", at = @At("TAIL"))
    private void iafvivo$sync(Container c, CallbackInfo ci) {
        ArmorSync.changed((EntityDragonBase) (Object) this);
    }
}
