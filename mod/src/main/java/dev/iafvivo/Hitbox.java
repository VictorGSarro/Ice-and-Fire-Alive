package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import dev.iafvivo.mixin.DragonPartsAccess;
import dev.iafvivo.mixin.PartScaleInvoker;
import net.minecraft.util.Mth;

/**
 * Ice and Fire's hit parts (head, neck, wings, tail) put where this model's body actually is: along its long neck
 * and tail, on the wing-arms standing, over the open wings flying; lower sitting, flat asleep. The same on both
 * sides, so what the player clicks (the head, the tail...) is what the server accepts: a stroke, a blow, the staff
 * work anywhere on the body.
 */
public final class Hitbox {
    private Hitbox() {}

    // model units (y down, head toward -z, +x the dragon's left): {x, y, z, width, height}
    private static final float[] HEAD = {0, 11.3f, -29.2f, 8, 7}, NECK = {0, 11.5f, -16.5f, 6.5f, 6.5f};
    private static final float[] WU_G = {-10.4f, 9.5f, -3f, 6, 7}, WL_G = {-20f, 15.6f, -4.5f, 6, 8};
    private static final float[] WU_F = {-20f, 9.3f, -2f, 18, 4}, WL_F = {-44f, 8f, -4f, 20, 4};
    private static final float[] T1 = {0, 10.9f, 11.3f, 7, 6}, T2 = {0, 9.9f, 19.8f, 6, 5}, T3 = {0, 8.6f, 32.2f, 6, 5}, T4 = {0, 8.7f, 43.7f, 4.5f, 4};
    public static final float GROUND = 24.016f;

    /** asking to be stroked: the head held low in front, at a height the player reaches (model units, like HEAD) */
    public static float[] askHead(EntityDragonBase d) {
        float bpu = d.getRenderSize() / 3f / 16f;
        float up = Math.min(GROUND - HEAD[1], 1.25f / bpu);
        return new float[]{0, GROUND - up, ASK_Z, HEAD[3], HEAD[4]};
    }
    public static final float ASK_Z = -26f;
    /** where that head is in the world: in front of the dragon facing yaw (deg) */
    public static net.minecraft.world.phys.Vec3 askHeadAt(EntityDragonBase d, double x, double y, double z, float yawDeg) {
        float bpu = d.getRenderSize() / 3f / 16f;
        float[] p = askHead(d);
        double yaw = yawDeg * Mth.DEG_TO_RAD;
        return new net.minecraft.world.phys.Vec3(x - Math.sin(yaw) * (-p[2] * bpu), y + (GROUND - p[1]) * bpu, z + Math.cos(yaw) * (-p[2] * bpu));
    }

    public static void place(EntityMutlipartPart part, EntityDragonBase d) {
        DragonPartsAccess a = (DragonPartsAccess) d;
        boolean air = d.isFlying() || d.isHovering();
        float[] p; boolean mirror = false;
        if (part == a.iafvivo$head()) p = Acts.asking(d) ? askHead(d) : HEAD;
        else if (part == a.iafvivo$neck()) p = NECK;
        else if (part == a.iafvivo$rightWingUpper()) p = air ? WU_F : WU_G;
        else if (part == a.iafvivo$rightWingLower()) p = air ? WL_F : WL_G;
        else if (part == a.iafvivo$leftWingUpper()) { p = air ? WU_F : WU_G; mirror = true; }
        else if (part == a.iafvivo$leftWingLower()) { p = air ? WL_F : WL_G; mirror = true; }
        else if (part == a.iafvivo$tail1()) p = T1;
        else if (part == a.iafvivo$tail2()) p = T2;
        else if (part == a.iafvivo$tail3()) p = T3;
        else if (part == a.iafvivo$tail4()) p = T4;
        else return;
        float bpu = d.getRenderSize() / 3f / 16f;
        float mx = mirror ? -p[0] : p[0], up = GROUND - p[1], mz = p[2];
        if (!air && d.isSleeping()) up = Math.min(up, p[4] * 0.5f + 1f);                 // all of it on the ground
        else if (!air && d.isInSittingPose() && mz > 0) up = Math.max(p[4] * 0.5f, up - 5f);   // hips and tail down
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), lx = Math.cos(yaw), lz = Math.sin(yaw);
        double x = d.getX() + fx * (-mz * bpu) + lx * (mx * bpu), z = d.getZ() + fz * (-mz * bpu) + lz * (mx * bpu);
        float w = Math.max(0.3f, p[3] * bpu), h = Math.max(0.3f, p[4] * bpu);
        PartScaleInvoker s = (PartScaleInvoker) part;
        if (Math.abs(part.getBbWidth() - w) > 0.05f || Math.abs(part.getBbHeight() - h) > 0.05f) { s.iafvivo$setScaleX(w); s.iafvivo$setScaleY(h); }
        part.setPos(x, d.getY() + up * bpu - h * 0.5, z);
    }
}
