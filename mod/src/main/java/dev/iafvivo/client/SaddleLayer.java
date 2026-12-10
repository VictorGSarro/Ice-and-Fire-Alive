package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.IafEntityRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Saddle;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** draws the saddle over the dragon (its texture lives with Ice and Fire's dragon textures, in the main jar) */
public final class SaddleLayer<M extends EntityModel<EntityDragonBase>> extends RenderLayer<EntityDragonBase, M> {
    static final ResourceLocation FIRE = ResourceLocation.fromNamespaceAndPath("iceandfire", "textures/models/firedragon/saddle.png"),
            ICE = ResourceLocation.fromNamespaceAndPath("iceandfire", "textures/models/icedragon/saddle.png"),
            LIGHTNING = ResourceLocation.fromNamespaceAndPath("iceandfire", "textures/models/lightningdragon/saddle.png");

    SaddleLayer(RenderLayerParent<EntityDragonBase, M> parent) { super(parent); }

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, EntityDragonBase d, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (!Saddle.saddled(d) || d.isModelDead()) return;
        ResourceLocation tex = d.dragonType == DragonType.ICE ? ICE : d.dragonType == DragonType.LIGHTNING ? LIGHTNING : FIRE;
        getParentModel().renderToBuffer(ps, buf.getBuffer(RenderType.entityCutoutNoCull(tex)), light, OverlayTexture.NO_OVERLAY);
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Add {
        @SuppressWarnings({"unchecked", "rawtypes"})
        @SubscribeEvent
        public static void layers(EntityRenderersEvent.AddLayers e) {
            for (var holder : new Object[]{IafEntityRegistry.FIRE_DRAGON, IafEntityRegistry.ICE_DRAGON, IafEntityRegistry.LIGHTNING_DRAGON}) {
                EntityType<?> type = (EntityType<?>) ((dev.vladeezyy.iceandfire.platform.RegistryEntry) holder).get();
                var r = e.getRenderer((EntityType) type);
                if (r instanceof LivingEntityRenderer lr) { lr.addLayer(new FoldedLayer(lr)); lr.addLayer(new SaddleLayer(lr)); }
            }
        }
    }
}
