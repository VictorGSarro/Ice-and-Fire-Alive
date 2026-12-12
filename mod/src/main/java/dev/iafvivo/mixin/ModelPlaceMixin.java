package dev.iafvivo.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** the moment a boss's model is drawn: where it sits in the world (for its body's parts, exactly as on screen) */
@Mixin(value = LivingEntityRenderer.class, remap = false)
public abstract class ModelPlaceMixin {
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"),
            require = 0)
    private void iafvivo$place(LivingEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light, CallbackInfo ci) {
        dev.iafvivo.Safe.run("Seen.model", () -> dev.iafvivo.client.Seen.model(e, ps, pt));
    }
}
