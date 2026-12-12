package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.client.model.animator.DragonTabulaModelAnimator;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.client.Alive;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** after Ice and Fire poses the dragon for this frame, the alive layers are added on top */
@Mixin(value = DragonTabulaModelAnimator.class, remap = false)
public abstract class DragonAnimatorMixin {
    @Inject(method = "setRotationAngles(Ldev/vladeezyy/rampart/client/model/TabulaModel;Lcom/github/alexthe666/iceandfire/entity/EntityDragonBase;FFFFFF)V",
            at = @At("RETURN"))
    private void iafvivo$alive(TabulaModel model, EntityDragonBase dragon, float limbSwing, float limbSwingAmount,
                               float ageInTicks, float netHeadYaw, float headPitch, float scale, CallbackInfo ci) {
        dev.iafvivo.Safe.run("Alive", () -> Alive.apply(model, dragon, ageInTicks));   // a bad frame is drawn as Ice and Fire posed it
        dev.iafvivo.Safe.run("Seen.dragon", () -> dev.iafvivo.client.Seen.dragon(model, dragon));   // its parts as drawn
    }
}
