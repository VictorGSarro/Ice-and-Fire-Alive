package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.iafvivo.Body;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Records how a boss is drawn, as it is drawn: where its model sits (the renderer's own transform, taken at the moment
 * the model is drawn) and, for a dragon, every part's place and turn after Ice and Fire's animation and ours. The
 * body's parts (climbing, the blows it takes and deals, its weak points) are built from this, so they are the model
 * on screen, not an estimate of it.
 */
public final class Seen {
    private Seen() {}

    /** the renderer is about to draw the model with this transform (camera-relative, as the world is drawn) */
    public static void model(LivingEntity e, PoseStack ps, float pt) {
        if (!(e instanceof EntityCyclops) && !(e instanceof EntityDragonBase)) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) return;   // a menu drawing it (not the world)
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double x = Mth.lerp(pt, e.xo, e.getX()), y = Mth.lerp(pt, e.yo, e.getY()), z = Mth.lerp(pt, e.zo, e.getZ());
        Matrix4f rel = new Matrix4f().translate((float) (cam.x - x), (float) (cam.y - y), (float) (cam.z - z)).mul(ps.last().pose());
        // where it is drawn must be where it is (anything else is not the world's drawing)
        var t = rel.getTranslation(new org.joml.Vector3f());
        if (t.length() > e.getBbWidth() + e.getBbHeight() + 4) return;
        float yaw = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        Matrix4f core = new Matrix4f().rotateY(-(180f - yaw) * Mth.DEG_TO_RAD).mul(rel);
        Body.SEEN.put(e.getId(), new Body.Seen(core, System.nanoTime()));
    }

    /** a dragon's parts, as Ice and Fire and the alive layers posed them for this frame */
    public static void dragon(TabulaModel model, EntityDragonBase d) {
        Body.DragonRig r = Body.DragonRig.get();
        if (r == null) return;
        float[][] out = new float[r.size()][];
        for (int i = 0; i < r.size(); i++) {
            AdvancedModelBox b = model.getCube(r.names.get(i));
            out[i] = b == null ? null : new float[]{b.rotationPointX, b.rotationPointY, b.rotationPointZ, b.rotateAngleX, b.rotateAngleY, b.rotateAngleZ, b.showModel ? 1f : 0f};
        }
        Body.DRAGON_POSE.put(d.getId(), out);
    }
}
