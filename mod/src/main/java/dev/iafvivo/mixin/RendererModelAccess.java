package dev.iafvivo.mixin;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** a renderer's model, to draw Ice and Fire's cyclops with ours (in life and in death, for every mod that draws it) */
@Mixin(value = LivingEntityRenderer.class, remap = false)
public interface RendererModelAccess {
    @SuppressWarnings("rawtypes")
    @Mutable @Accessor("model") void iafvivo$setModel(EntityModel model);
}
