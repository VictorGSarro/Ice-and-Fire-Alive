package dev.iafvivo.mixin;

import dev.iafvivo.client.PlayerPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** our own player animations (climbing, striking, rolling) laid over the vanilla pose, part by part */
@Mixin(value = HumanoidModel.class, remap = false)
public abstract class HumanoidPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void iafvivo$pose(LivingEntity e, float limbSwing, float limbAmount, float age, float headYaw, float headPitch, CallbackInfo ci) {
        PlayerPose.pose((HumanoidModel<?>) (Object) this, e);
    }
}
