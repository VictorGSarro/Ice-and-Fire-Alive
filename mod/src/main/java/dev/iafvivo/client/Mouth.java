package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.MouthCache;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Finds the mouth in the posed model (front-top of the lower jaw) and stores it in world space. */
final class Mouth {
    private Mouth() {}

    static void update(TabulaModel m, EntityDragonBase d, float partial) {
        AdvancedModelBox jaw = m.getCube("Jaw");
        if (jaw == null) return;
        Vector3f local = new Vector3f(0, 0, -5);
        if (!jaw.cubeList.isEmpty()) {
            var b = jaw.cubeList.get(0);
            local.set((b.posX1 + b.posX2) / 2f, b.posY1, b.posZ1 + 0.5f);
        }
        Vector3f p = Gait.world(jaw, false).transformPosition(local);         // model units
        Vec3 at = toWorld(d, p, partial, false);
        MouthCache.put(d, at);
    }

    /** model units (a point, or a direction) to the world, as the renderer places the model */
    static Vec3 toWorld(EntityDragonBase d, Vector3f p, float partial, boolean dir) {
        // same chain as the renderer: translate(0,-1.501,0) <- scale(size) <- dragon pitch <- flip(-1,-1,1) <- body yaw
        float size = d.getRenderSize() / 3f;
        p = new Vector3f(p.x / 16f, p.y / 16f - (dir ? 0f : 1.501f), p.z / 16f).mul(size);
        p.rotateX(Mth.lerp(partial, d.prevDragonPitch, d.getDragonPitch()) * Mth.DEG_TO_RAD);
        p.mul(-1f, -1f, 1f);
        p.rotateY((180f - Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot)) * Mth.DEG_TO_RAD);
        if (dir) return new Vec3(p.x, p.y, p.z);
        return new Vec3(Mth.lerp(partial, d.xo, d.getX()) + p.x, Mth.lerp(partial, d.yo, d.getY()) + p.y,
                Mth.lerp(partial, d.zo, d.getZ()) + p.z);
    }

}
