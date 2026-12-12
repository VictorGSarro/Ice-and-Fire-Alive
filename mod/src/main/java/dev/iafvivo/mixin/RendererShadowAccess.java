package dev.iafvivo.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** the shadow under a renderer's entity (the cyclops grew) */
@Mixin(value = EntityRenderer.class, remap = false)
public interface RendererShadowAccess {
    @Accessor("shadowRadius") void iafvivo$setShadow(float r);
}
