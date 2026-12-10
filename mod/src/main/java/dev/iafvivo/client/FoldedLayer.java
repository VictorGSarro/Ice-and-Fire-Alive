package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** the folded wings' membranes 1 and 6, drawn alone with their own texture (see Folded) */
public final class FoldedLayer<M extends EntityModel<EntityDragonBase>> extends RenderLayer<EntityDragonBase, M> {
    private static final ObjectList<?> NONE = new ObjectArrayList<>();

    FoldedLayer(RenderLayerParent<EntityDragonBase, M> parent) { super(parent); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, EntityDragonBase d, float limb, float amount, float partial, float age, float yaw, float pitch) {
        if (!Folded.any(d) || d.isInvisible() || !(getParentModel() instanceof TabulaModel m)) return;
        ResourceLocation tex = Folded.asa(d);
        if (tex == null) return;
        List<AdvancedModelBox> emptied = new ArrayList<>(), shown = new ArrayList<>();
        List<ObjectList> kept = new ArrayList<>();
        try {
            for (Map.Entry<String, AdvancedModelBox> e : m.getCubes().entrySet()) {
                AdvancedModelBox b = e.getValue();
                if (b == null) continue;
                if (wanted(d, e.getKey())) { b.showModel = true; shown.add(b); }
                else { emptied.add(b); kept.add(b.cubeList); b.cubeList = (ObjectList) NONE; }
            }
            m.renderToBuffer(ps, buf.getBuffer(RenderType.entityCutoutNoCull(tex)), light, LivingEntityRenderer.getOverlayCoords(d, 0f));
        } finally {
            for (int i = 0; i < emptied.size(); i++) emptied.get(i).cubeList = kept.get(i);
            for (AdvancedModelBox b : shown) b.showModel = false;
        }
    }

    private static boolean wanted(EntityDragonBase d, String n) {
        if (!n.startsWith("membrane") || n.length() != 10) return false;
        int side = n.charAt(8) == 'R' ? 0 : n.charAt(8) == 'L' ? 1 : -1;
        char k = n.charAt(9);
        return side >= 0 && (k == '1' || k == '6') && Folded.side(d, side);
    }
}
