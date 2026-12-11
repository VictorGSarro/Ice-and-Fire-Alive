package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Stride;
import dev.iafvivo.Hitbox;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Lying on the ground (knocked flat): the body bends to the ground under it. The body lies along the slope between
 * chest and hips; then neck and tail, joint by joint, bend up or down so each joint keeps the height above the ground
 * it has in the animation on flat ground. All on top of the animated pose.
 */
final class Lie {
    private Lie() {}

    static final String[] NECK = {"Neck1", "Neck2", "Neck3", "Head"};
    static final String[] TAIL = {"BodyLower", "Tail1", "Tail2", "Tail3", "Tail4", "Tail5"};
    static final Vector3f HEAD_END = new Vector3f(0, 0, -8f), TAIL_END = new Vector3f(0, 0, 7.5f);
    static final float MAX_BEND = 0.6f, REACH = 4f;   // rad per joint; blocks up or down

    /** per dragon: the ground heights found this tick, by block column */
    /** the ground under the body, probed once a tick (or once every `every` ticks: a body lying still) */
    static final class Cache { long tick = Long.MIN_VALUE; int every = 1; final Map<Long, Double> h = new HashMap<>(); Matrix4f flatRoot; }
    static final String[] WING_R = {"armR1", "armR2"}, WING_L = {"armL1", "armL2"};
    static final Vector3f CLAW_R = new Vector3f(-0.1f, 19f, -0.1f), CLAW_L = new Vector3f(0.1f, 19f, -0.1f);

    // ---- forward kinematics of the model (units, model space: y down, the head toward -z)
    private static Matrix4f local(AdvancedModelBox b) {
        return new Matrix4f().translation(b.rotationPointX, b.rotationPointY, b.rotationPointZ).rotateZYX(b.rotateAngleZ, b.rotateAngleY, b.rotateAngleX);
    }
    /** world matrices of a chain from the body down (parent first) */
    private static Matrix4f[] chain(TabulaModel m, String[] names, boolean unused) { return chain(m, names, (Matrix4f) null); }
    private static Matrix4f[] chain(TabulaModel m, String[] names, Matrix4f rootOverride) {
        Matrix4f root = rootOverride != null ? new Matrix4f(rootOverride) : local(m.getCube("BodyUpper"));
        Matrix4f[] out = new Matrix4f[names.length + 1];
        out[0] = root;                                       // [0]: the parent of names[0]
        Matrix4f cur = new Matrix4f(root);
        for (int i = 0; i < names.length; i++) { cur = new Matrix4f(cur).mul(local(m.getCube(names[i]))); out[i + 1] = cur; }
        return out;
    }
    /** joint positions: each bone's pivot, and the chain's end */
    private static Vector3f[] joints(Matrix4f[] w, Vector3f end) {
        Vector3f[] j = new Vector3f[w.length];
        for (int i = 1; i < w.length; i++) j[i - 1] = w[i].getTranslation(new Vector3f());
        j[w.length - 1] = w[w.length - 1].transformPosition(new Vector3f(end));
        return j;
    }

    /** ground under a model point, as blocks above (or below) the dragon's own footing; clamped to REACH */
    private static double ground(EntityDragonBase d, Cache c, Vector3f p, float bpu) {
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), lx = Math.cos(yaw), lz = Math.sin(yaw);
        double x = d.getX() + fx * (-p.z * bpu) + lx * (p.x * bpu), z = d.getZ() + fz * (-p.z * bpu) + lz * (p.x * bpu);
        int bx = Mth.floor(x), bz = Mth.floor(z);
        long key = BlockPos.asLong(bx, 0, bz);
        Double h = c.h.get(key);
        if (h == null) {
            Level lvl = d.level();
            double y0 = d.getY();
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(bx, Mth.floor(y0 + REACH), bz);
            double found = -REACH;
            BlockState top = lvl.getBlockState(q);
            if (Stride.footing(lvl, q, top)) found = REACH;
            else for (int i = 0; i <= REACH * 2 + 1; i++) {
                q.move(0, -1, 0);
                BlockState st = lvl.getBlockState(q);
                if (Stride.footing(lvl, q, st)) { found = q.getY() + Stride.surface(lvl, q, st, x, z) - y0; break; }
            }
            h = Mth.clamp(found, -REACH, REACH);
            c.h.put(key, h);
        }
        return h;
    }

    /** turn a bone by angle about an axis given in model space (the bone's parent frame is pw) */
    private static void turn(AdvancedModelBox b, Matrix4f pw, Vector3f axis, float angle) {
        Matrix3f pr = new Matrix3f(); pw.get3x3(pr);
        Vector3f a = new Matrix3f(pr).transpose().transform(new Vector3f(axis)).normalize();
        Quaternionf q = new Quaternionf().rotationAxis(angle, a.x, a.y, a.z).mul(new Quaternionf().rotationZYX(b.rotateAngleZ, b.rotateAngleY, b.rotateAngleX));
        Vector3f e = new Vector3f();
        Clip.zyx(q, e);
        b.rotateAngleX = e.x; b.rotateAngleY = e.y; b.rotateAngleZ = e.z;
    }

    /**
     * Reach: the neck bends (joint by joint, a few passes) so the head's centre comes to a point (model units); the
     * head itself is then turned level, looking ahead. Weighted (0..1) over the pose there was.
     */
    static void reach(TabulaModel m, Vector3f target, float w) {
        if (w <= 0.01f || m.getCube("Head") == null) return;
        String[] bones = {"Neck1", "Neck2", "Neck3"};
        Vector3f headCentre = new Vector3f(0, 0, -4f);
        for (int pass = 0; pass < 4; pass++) {
            for (int i = bones.length - 1; i >= 0; i--) {
                Matrix4f[] wm = chain(m, NECK, false);
                Vector3f joint = wm[i + 1].getTranslation(new Vector3f());
                Vector3f end = wm[NECK.length].transformPosition(new Vector3f(headCentre));
                Vector3f a = new Vector3f(end).sub(joint), b = new Vector3f(target).sub(joint);
                if (a.lengthSquared() < 1e-4f || b.lengthSquared() < 1e-4f) continue;
                a.normalize(); b.normalize();
                float ang = (float) Math.acos(Mth.clamp(a.dot(b), -1f, 1f));
                if (ang < 1e-3f) continue;
                Vector3f axis = new Vector3f(a).cross(b);
                if (axis.lengthSquared() < 1e-8f) continue;
                turn(m.getCube(bones[i]), wm[i], axis, Math.min(ang, 0.5f) * w);
            }
        }
        // the head level (its forward horizontal), so the face is offered, not the top of the skull
        Matrix4f[] wm = chain(m, NECK, false);
        Matrix4f hw = wm[NECK.length];
        Vector3f fwd = hw.transformDirection(new Vector3f(0, 0, -1f));
        float flat = (float) Math.sqrt(fwd.x * fwd.x + fwd.z * fwd.z);
        if (flat > 1e-3f) {
            float tilt = (float) Math.atan2(-fwd.y, flat);              // > 0: looking up (y is down)
            Vector3f axis = new Vector3f(fwd.x, 0, fwd.z).cross(0, -1, 0);
            turn(m.getCube("Head"), wm[NECK.length - 1], axis, (-tilt + 0.15f) * w);
        }
    }

    /** knocked flat: the body set along the ground, then neck and tail (whole body, the animation's pose underneath) */
    /** world matrices along a path of bones from the body (path[0] = BodyUpper) */
    static Matrix4f[] path(TabulaModel m, String[] path) {
        Matrix4f[] out = new Matrix4f[path.length];
        Matrix4f cur = local(m.getCube(path[0]));
        out[0] = cur;
        for (int i = 1; i < path.length; i++) { cur = new Matrix4f(cur).mul(local(m.getCube(path[i]))); out[i] = cur; }
        return out;
    }
    /** bring the end of a limb (or neck) to a point: the bones from `first` on bend, a few passes, at most 0.5 rad a step */
    static void reachPath(TabulaModel m, String[] names, int first, Vector3f endLocal, Vector3f target, float w) {
        if (w <= 0.01f) return;
        for (String n : names) if (m.getCube(n) == null) return;
        for (int pass = 0; pass < 4; pass++) {
            for (int i = names.length - 1; i >= first; i--) {
                Matrix4f[] wm = path(m, names);
                Vector3f joint = wm[i].getTranslation(new Vector3f());
                Vector3f end = wm[names.length - 1].transformPosition(new Vector3f(endLocal));
                Vector3f a = new Vector3f(end).sub(joint), b = new Vector3f(target).sub(joint);
                if (a.lengthSquared() < 1e-4f || b.lengthSquared() < 1e-4f) continue;
                a.normalize(); b.normalize();
                float ang = (float) Math.acos(Mth.clamp(a.dot(b), -1f, 1f));
                Vector3f axis = new Vector3f(a).cross(b);
                if (ang < 1e-3f || axis.lengthSquared() < 1e-8f) continue;
                turn(m.getCube(names[i]), wm[i - 1], axis, Math.min(ang, 0.5f) * w);
            }
        }
    }

    /**
     * Never in the ground: joint by joint from the body out, a joint closer to the ground under it than `clear`
     * (units) is lifted out by turning the bone before it. Only ever lifts; on real terrain (the probe), every frame.
     */
    static void keepAbove(TabulaModel m, EntityDragonBase d, float bpu, Cache c, String[] names, Vector3f end, int skip, float clear) {
        for (String n : names) if (m.getCube(n) == null) return;
        long tick = d.level().getGameTime() / c.every;
        if (tick != c.tick) { c.tick = tick; c.h.clear(); }
        for (int i = skip; i < names.length; i++) {
            Matrix4f[] wm = chain(m, names, false);
            Vector3f[] j = joints(wm, end);
            Vector3f a = j[i], b = j[i + 1];
            float lim = (float) (Hitbox.GROUND - ground(d, c, b, bpu) / bpu) - clear;   // highest y allowed (y is down)
            if (b.y <= lim) continue;
            Vector3f seg = new Vector3f(b).sub(a);
            float len = seg.length(), flat = (float) Math.sqrt(seg.x * seg.x + seg.z * seg.z);
            if (len < 1e-3 || flat < 0.1f * len) continue;
            float elev = (float) Math.asin(Mth.clamp(-seg.y / len, -1f, 1f));
            float target = (float) Math.asin(Mth.clamp((a.y - lim) / len, -1f, 1f));
            float da = Math.min(target - elev, MAX_BEND);
            if (da <= 1e-3f) continue;
            turn(m.getCube(names[i]), wm[i], new Vector3f(seg.x, 0, seg.z).cross(0, -1, 0), da);
        }
    }

    /**
     * Facing something: the neck brings the head toward it (as far as the neck reaches; push > 0 reaches further, in
     * its face) and the head turns to look straight at it. The point is in model units.
     */
    static void face(TabulaModel m, Vector3f target, float w, float push) {
        if (w <= 0.01f || m.getCube("Head") == null) return;
        Matrix4f[] wm = chain(m, NECK, false);
        Vector3f base = wm[1].getTranslation(new Vector3f());
        Vector3f head = wm[NECK.length].transformPosition(new Vector3f(0, 0, -4f));
        float reachLen = head.distance(base) * (1f + 0.3f * push);
        Vector3f dir = new Vector3f(target).sub(base);
        float dl = dir.length();
        if (dl < 1e-3f) return;
        Vector3f goal = new Vector3f(base).add(dir.mul(Math.min(dl - 6f, reachLen) / dl));
        reach(m, goal, w);
        // the face toward it
        wm = chain(m, NECK, false);
        Matrix4f hw = wm[NECK.length];
        Vector3f fwd = hw.transformDirection(new Vector3f(0, 0, -1f)).normalize();
        Vector3f to = new Vector3f(target).sub(hw.getTranslation(new Vector3f())).normalize();
        Vector3f axis = new Vector3f(fwd).cross(to);
        float ang = (float) Math.acos(Mth.clamp(fwd.dot(to), -1f, 1f));
        if (axis.lengthSquared() > 1e-8f && ang > 1e-3f) turn(m.getCube("Head"), wm[NECK.length - 1], axis, Math.min(ang, 0.9f) * w);
    }

    // how far each neck joint (and the head) may turn from its rest: pitch, yaw, roll (rad)
    static final float[][] NECK_LIMIT = {{0.75f, 0.55f, 0.35f}, {0.75f, 0.6f, 0.35f}, {0.75f, 0.6f, 0.35f}, {0.8f, 0.75f, 0.45f}};
    /** keeps every neck joint and the head within a real neck's reach (no wringing round, no breaking back) */
    static void limitNeck(TabulaModel m) {
        for (int i = 0; i < NECK.length; i++) {
            AdvancedModelBox b = m.getCube(NECK[i]);
            if (b == null) continue;
            float[] l = NECK_LIMIT[i];
            b.rotateAngleX = b.defaultRotationX + Mth.clamp(Mth.wrapDegrees((b.rotateAngleX - b.defaultRotationX) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD, -l[0], l[0]);
            b.rotateAngleY = b.defaultRotationY + Mth.clamp(Mth.wrapDegrees((b.rotateAngleY - b.defaultRotationY) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD, -l[1], l[1]);
            b.rotateAngleZ = b.defaultRotationZ + Mth.clamp(Mth.wrapDegrees((b.rotateAngleZ - b.defaultRotationZ) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD, -l[2], l[2]);
        }
    }

    static void bend(TabulaModel m, EntityDragonBase d, float bpu, float w, Cache c) {
        if (!body(m, d, bpu, w, c, false)) return;
        chains(m, d, bpu, w, c, new String[][]{NECK, TAIL}, new Vector3f[]{HEAD_END, TAIL_END}, new int[]{0, 0});
    }

    /** asleep, first part (before the limbs are put on the ground): the body along the slope, side to side too */
    static boolean sleepBody(TabulaModel m, EntityDragonBase d, float bpu, Cache c) { return body(m, d, bpu, 1f, c, true); }
    /** asleep, last part: neck, tail and folded wings lie on the ground as it is, never in it */
    static void sleepChains(TabulaModel m, EntityDragonBase d, float bpu, Cache c) {
        if (c.flatRoot == null) return;
        // the tail from its root (the hips stay where the legs hold them)
        chains(m, d, bpu, 1f, c, new String[][]{NECK, TAIL, WING_R, WING_L}, new Vector3f[]{HEAD_END, TAIL_END, CLAW_R, CLAW_L}, new int[]{0, 1, 0, 0});
    }

    /** lying on top of the other: the body stays where it is held, only the tail sinks down along the other's */
    static void drapeTail(TabulaModel m, EntityDragonBase d, float bpu, Cache c) {
        AdvancedModelBox body = m.getCube("BodyUpper");
        if (body == null || m.getCube("Tail5") == null) return;
        long tick = d.level().getGameTime() / c.every;
        if (tick != c.tick) { c.tick = tick; c.h.clear(); }
        c.flatRoot = local(body);
        // only part of the way down: it comes to rest over the other's tail (which lies along the ground), not through it
        chains(m, d, bpu, 0.55f, c, new String[][]{TAIL}, new Vector3f[]{TAIL_END}, new int[]{1});
    }

    static boolean body(TabulaModel m, EntityDragonBase d, float bpu, float w, Cache c, boolean roll) {
        c.flatRoot = null;
        if (w <= 0.01f) return false;
        AdvancedModelBox body = m.getCube("BodyUpper");
        if (body == null || m.getCube("Tail5") == null || m.getCube("Head") == null || m.getCube("armR2") == null) return false;
        long tick = d.level().getGameTime() / c.every;
        if (tick != c.tick) { c.tick = tick; c.h.clear(); }
        c.flatRoot = local(body);                                        // the pose as the animation has it, on flat ground
        Vector3f chest = new Vector3f(body.rotationPointX, body.rotationPointY, body.rotationPointZ);
        Vector3f hip = joints(chain(m, TAIL, c.flatRoot), TAIL_END)[1];
        double gC = ground(d, c, chest, bpu), gH = ground(d, c, hip, bpu);
        Vector3f v = new Vector3f(hip).sub(chest);
        float flat = (float) Math.sqrt(v.x * v.x + v.z * v.z);
        if (flat > 1e-3) {
            float rise = (float) ((gH - gC) / bpu);
            float ang = Mth.clamp((float) Math.atan2(rise, flat), -0.7f, 0.7f) * w;
            Vector3f axis = new Vector3f(v.x, 0, v.z).cross(0, -1, 0);
            if (axis.lengthSquared() > 1e-6) turn(body, new Matrix4f(), axis, ang);
            if (roll) {
                // side to side: ground under either flank, half way between chest and hips
                Vector3f mid = new Vector3f(chest).add(hip).mul(0.5f), side = new Vector3f(-v.z, 0, v.x).normalize(6f);
                double gA = ground(d, c, new Vector3f(mid).add(side), bpu), gB = ground(d, c, new Vector3f(mid).sub(side), bpu);
                float rl = Mth.clamp((float) Math.atan2((gA - gB) / bpu, 12f), -0.6f, 0.6f) * w;
                // turning about the spine (chest -> hips) by +a lifts the flank on the side of (spine x down)
                Vector3f spine = new Vector3f(v.x, 0, v.z).normalize();
                float sgn = Math.signum(new Vector3f(spine).cross(side).dot(0, -1, 0));   // > 0: a +turn raises side A
                if (Math.abs(rl) > 1e-3) turn(body, new Matrix4f(), spine, rl * (sgn == 0 ? 1 : sgn));
            }
        }
        body.rotationPointY -= (float) (gC / bpu) * w;
        return true;
    }

    static void chains(TabulaModel m, EntityDragonBase d, float bpu, float w, Cache c, String[][] names, Vector3f[] ends, int[] skip) {
        for (int k = 0; k < names.length; k++) {
            Vector3f[] flat = joints(chain(m, names[k], c.flatRoot), ends[k]);
            bendChain(m, d, bpu, w, c, names[k], ends[k], flat, skip[k]);
        }
    }

    /** joint by joint from the body out: each segment turned (up or down) so its end keeps its height over the ground */
    private static void bendChain(TabulaModel m, EntityDragonBase d, float bpu, float w, Cache c, String[] names, Vector3f end, Vector3f[] j0, int skip) {
        // the heights the joints should have: as in the animation on flat ground, raised (or lowered) by the ground
        // under them (y is down); partly, as the whole is weighted by w
        float[] want = new float[j0.length];
        for (int i = 0; i < j0.length; i++) want[i] = j0[i].y - (float) (ground(d, c, j0[i], bpu) / bpu) * w;
        for (int i = skip; i < names.length; i++) {
            Matrix4f[] wm = chain(m, names, false);
            Vector3f[] j = joints(wm, end);
            Vector3f a = j[i], b = j[i + 1];
            Vector3f seg = new Vector3f(b).sub(a);
            float len = seg.length(), flat = (float) Math.sqrt(seg.x * seg.x + seg.z * seg.z);
            if (len < 1e-3 || flat < 0.15f * len) continue;
            float elev = (float) Math.asin(Mth.clamp(-seg.y / len, -1f, 1f));
            float target = (float) Math.asin(Mth.clamp((a.y - want[i + 1]) / len, -1f, 1f));
            float da = Mth.clamp(target - elev, -MAX_BEND, MAX_BEND);
            if (Math.abs(da) < 1e-3) continue;
            Vector3f axis = new Vector3f(seg.x, 0, seg.z).cross(0, -1, 0);
            turn(m.getCube(names[i]), wm[i], axis, da);
        }
    }
}
