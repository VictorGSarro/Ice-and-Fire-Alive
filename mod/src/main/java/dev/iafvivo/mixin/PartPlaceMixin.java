package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import dev.iafvivo.Hitbox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** after Ice and Fire places a dragon's hit part: put it on the body as this model has it (Hitbox) */
@Mixin(value = EntityMutlipartPart.class, remap = false)
public abstract class PartPlaceMixin {
    @Inject(method = "tick()V", at = @At("RETURN"))
    private void iafvivo$place(CallbackInfo ci) {
        EntityMutlipartPart self = (EntityMutlipartPart) (Object) this;
        if (!self.isRemoved() && self.getParent() instanceof EntityDragonBase d) Hitbox.place(self, d);
    }
}
