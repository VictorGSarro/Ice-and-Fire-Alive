package dev.iafvivo.mixin;

import dev.iafvivo.client.Floppy;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** a creature flung from a dragon's jaws: once its pose is set, every part of it is wrenched askew (a broken body) */
@Mixin(value = LivingEntityRenderer.class, remap = false)
public abstract class RagdollBreakMixin<T extends LivingEntity, M extends EntityModel<T>> {
    @Shadow protected M model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V", shift = At.Shift.AFTER))
    private void iafvivo$broken(T e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light, CallbackInfo ci) {
        Floppy.breakBody(e, model, partial);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("RETURN"))
    private void iafvivo$mend(T e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light, CallbackInfo ci) {
        Floppy.restore();
    }
}
