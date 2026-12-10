package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = EntityDragonBase.class, remap = false)
public interface DragonGrowInvoker {
    @Invoker("updateAttributes") void iafvivo$updateAttributes();
}
