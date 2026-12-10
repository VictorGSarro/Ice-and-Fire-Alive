package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafDragonLogic;
import dev.iafvivo.Feeding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** a tamed dragon does not age by the tick: it grows a day at a time, when it has eaten enough that day (Feeding) */
@Mixin(value = IafDragonLogic.class, remap = false)
public abstract class DragonAgingMixin {
    @Redirect(method = "updateDragonServer()V",
            at = @At(value = "INVOKE", target = "Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;isAgingDisabled()Z"))
    private boolean iafvivo$aging(EntityDragonBase d) {
        return d.isAgingDisabled() || Feeding.controls(d);
    }
}
