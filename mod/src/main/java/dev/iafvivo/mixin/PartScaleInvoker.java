package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = EntityMutlipartPart.class, remap = false)
public interface PartScaleInvoker {
    @Invoker("setScaleX") void iafvivo$setScaleX(float v);
    @Invoker("setScaleY") void iafvivo$setScaleY(float v);
}
