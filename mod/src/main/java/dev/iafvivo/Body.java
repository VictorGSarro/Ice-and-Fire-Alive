package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A boss's body as boxes in the world, part by part: what you climb on and what a blow (or its own fist) touches.
 * A monster with a rig (the cyclops) is its own model's cubes, posed: on the client as it is drawn this frame, on
 * the server at rest plus the clip it is playing (its blows). A dragon is a handful of boxes round its body (chest,
 * neck, head, tail, legs, wings), folded or spread as it flies. Where you can take hold from the ground: a part
 * marked as a way in (a dragon's wings, feet and tail; any part of the cyclops you can reach).
 */
public final class Body {
    private Body() {}

    /** a part of the body: an oriented box (centre, three unit axes, half sizes), in the world */
    public static final class Box {
        public final String part;
        public final boolean entry;
        public final Vec3 c;
        public final Vec3[] ax;
        public final double[] h;
        Box(String part, boolean entry, Vec3 c, Vec3[] ax, double[] h) { this.part = part; this.entry = entry; this.c = c; this.ax = ax; this.h = h; }

        /** a point given in the box's own measure (-1..1 on each axis) */
        public Vec3 at(float[] l) {
            return c.add(ax[0].scale(l[0] * h[0])).add(ax[1].scale(l[1] * h[1])).add(ax[2].scale(l[2] * h[2]));
        }
        /** the box's own measure of a point */
        public float[] local(Vec3 p) {
            Vec3 d = p.subtract(c);
            return new float[]{(float) (d.dot(ax[0]) / Math.max(1e-4, h[0])), (float) (d.dot(ax[1]) / Math.max(1e-4, h[1])), (float) (d.dot(ax[2]) / Math.max(1e-4, h[2]))};
        }
        /** the nearest point on the box's surface, in its own measure */
        public float[] surface(Vec3 p) {
            float[] l = local(p);
            boolean inside = true;
            for (int i = 0; i < 3; i++) { if (Math.abs(l[i]) > 1f) inside = false; l[i] = Mth.clamp(l[i], -1f, 1f); }
            if (inside) {          // under the skin: out by the nearest face
                int best = 0; double bd = Double.MAX_VALUE;
                for (int i = 0; i < 3; i++) { double d = (1 - Math.abs(l[i])) * h[i]; if (d < bd) { bd = d; best = i; } }
                l[best] = l[best] >= 0 ? 1f : -1f;
            }
            return l;
        }
        /** the way out of the face a point lies on (world) */
        public Vec3 normal(float[] l) {
            int best = 0; double bv = -1;
            for (int i = 0; i < 3; i++) { double v = Math.abs(l[i]) * (h[i] > 0.05 ? 1 : 0.999); if (v > bv) { bv = v; best = i; } }
            return ax[best].scale(l[best] >= 0 ? 1 : -1);
        }
        public boolean inside(Vec3 p, float margin) {
            float[] l = local(p);
            for (int i = 0; i < 3; i++) if (Math.abs(l[i]) * h[i] > h[i] - margin) return false;
            return true;
        }
        /** whether it touches a box of the world (separating axes) */
        public boolean touches(AABB b) {
            Vec3 bc = b.getCenter();
            double[] bh = {b.getXsize() / 2, b.getYsize() / 2, b.getZsize() / 2};
            Vec3[] wa = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
            Vec3 t = bc.subtract(c);
            List<Vec3> axes = new ArrayList<>();
            for (Vec3 a : wa) axes.add(a);
            for (Vec3 a : ax) axes.add(a);
            for (Vec3 a : ax) for (Vec3 w : wa) { Vec3 x = a.cross(w); if (x.lengthSqr() > 1e-6) axes.add(x.normalize()); }
            for (Vec3 l : axes) {
                double ra = 0, rb = 0;
                for (int i = 0; i < 3; i++) { ra += h[i] * Math.abs(ax[i].dot(l)); rb += bh[i] * Math.abs(wa[i].dot(l)); }
                if (Math.abs(t.dot(l)) > ra + rb) return false;
            }
            return true;
        }
        /** where a ray first enters it (distance along the ray, or -1) */
        public double ray(Vec3 from, Vec3 dir) {
            Vec3 d = from.subtract(c);
            double tmin = -1e9, tmax = 1e9;
            for (int i = 0; i < 3; i++) {
                double e = ax[i].dot(d), f = ax[i].dot(dir);
                if (Math.abs(f) < 1e-9) { if (Math.abs(e) > h[i]) return -1; continue; }
                double t1 = (-h[i] - e) / f, t2 = (h[i] - e) / f;
                if (t1 > t2) { double s = t1; t1 = t2; t2 = s; }
                tmin = Math.max(tmin, t1); tmax = Math.min(tmax, t2);
                if (tmin > tmax) return -1;
            }
            return tmax < 0 ? -1 : Math.max(0, tmin);
        }
    }

    /** a spot on the body: which box, where on it (its own measure) and the point in the world */
    public record Spot(int box, float[] l, Vec3 at, String part) {}

    // ------------------------------------------------------------------------------------------- the boxes of a boss
    public static List<Box> boxes(LivingEntity b, float partial) {
        if (b instanceof EntityCyclops) {
            RigData r = RigData.get("ciclope");
            if (r != null) return r.boxes(b, partial, pose(b, r));
        }
        if (b instanceof EntityDragonBase d) return dragon(d, partial);
        return List.of();
    }

    /** the cyclops's pose now: its last drawn pose (client), or rest and its blow (server) */
    public static final Map<Integer, float[][]> CLIENT_POSE = new ConcurrentHashMap<>();
    static float[][] pose(LivingEntity b, RigData r) {
        if (b.level().isClientSide) {
            float[][] p = CLIENT_POSE.get(b.getId());
            if (p != null && p.length == r.names.size()) return p;
            return r.rest();
        }
        return Brute.serverPose(b, r);
    }

    /** the cyclops: its size and how its model sits in the world (as it is drawn) */
    public static float scale(LivingEntity b, RigData r) {
        float height = Math.max(1f, r.top - r.ground) / 16f;
        return (float) (b.getBbHeight() / height * Num.ciclope_tamanho);
    }
    public static Matrix4f placed(LivingEntity b, RigData r, float partial) {
        float yaw = Mth.rotLerp(partial, b.yBodyRotO, b.yBodyRot);
        float k = scale(b, r);
        return new Matrix4f()
                .translate((float) Mth.lerp(partial, b.xo, b.getX()), (float) Mth.lerp(partial, b.yo, b.getY()), (float) Mth.lerp(partial, b.zo, b.getZ()))
                .rotateY((180f - yaw) * Mth.DEG_TO_RAD)
                .scale(-k, -k, k)
                .translate(0f, -1.501f + r.ground / 16f, 0f)
                .scale(1f / 16f);
    }
    /** a bone's joint (its pivot) in the world */
    public static Vec3 joint(LivingEntity b, String bone, float partial) {
        RigData r = RigData.get("ciclope");
        if (r == null || !(b instanceof EntityCyclops)) return null;
        int i = r.names.indexOf(bone);
        if (i < 0) return null;
        Matrix4f[] m = r.matrices(pose(b, r));
        Vector3f v = placed(b, r, partial).mul(m[i]).transformPosition(new Vector3f());
        return new Vec3(v.x, v.y, v.z);
    }
    /** a point given in a bone's own space (model units), in the world */
    public static Vec3 onBone(LivingEntity b, String bone, float x, float y, float z, float partial) {
        RigData r = RigData.get("ciclope");
        if (r == null) return null;
        int i = r.names.indexOf(bone);
        if (i < 0) return null;
        Matrix4f[] m = r.matrices(pose(b, r));
        Vector3f v = placed(b, r, partial).mul(m[i]).transformPosition(new Vector3f(x, y, z));
        return new Vec3(v.x, v.y, v.z);
    }

    // ------------------------------------------------------------------------------------------- finding a spot
    /** the nearest point of the body to p (only the ways in, if asked) */
    public static Spot nearest(List<Box> bx, Vec3 p, boolean entryOnly) {
        Spot best = null; double bd = Double.MAX_VALUE;
        for (int i = 0; i < bx.size(); i++) {
            Box x = bx.get(i);
            if (entryOnly && !x.entry) continue;
            float[] l = x.surface(p);
            Vec3 at = x.at(l);
            // a face buried inside another part is no surface
            boolean buried = false;
            for (int j = 0; j < bx.size() && !buried; j++) if (j != i && bx.get(j).inside(at, 0.06f)) buried = true;
            double d = at.distanceToSqr(p) + (buried ? 4.0 : 0);
            if (d < bd) { bd = d; best = new Spot(i, l, at, x.part); }
        }
        return best;
    }

    /** where a blow lands: the climber's spot, the arrow's tip, or the attacker's aim */
    public static Spot hit(LivingEntity b, DamageSource s) {
        List<Box> bx = boxes(b, 1f);
        if (bx.isEmpty()) return null;
        Entity att = s.getEntity(), direct = s.getDirectEntity();
        if (att instanceof Player p && Climb.on(p) == b) {
            Spot c = Climb.spot(p, bx);
            if (c != null) return c;
        }
        if (direct != null && direct != att) return nearest(bx, direct.position().add(direct.getDeltaMovement().scale(0.5)), false);
        if (att instanceof LivingEntity l) {
            Vec3 eye = l.getEyePosition(), look = l.getLookAngle();
            int best = -1; double bt = 8;
            for (int i = 0; i < bx.size(); i++) { double t = bx.get(i).ray(eye, look); if (t >= 0 && t < bt) { bt = t; best = i; } }
            if (best >= 0) { Box x = bx.get(best); Vec3 at = eye.add(look.scale(bt)); return new Spot(best, x.surface(at), at, x.part); }
            return nearest(bx, eye.add(look.scale(Math.min(4.5, eye.distanceTo(b.position())))), false);
        }
        return nearest(bx, b.position().add(0, b.getBbHeight() * 0.5, 0), false);
    }

    // ------------------------------------------------------------------------------------------- a dragon
    /** a dragon's body: boxes in its own frame (fractions of its hitbox), folded wings on the ground, spread in the air */
    static List<Box> dragon(EntityDragonBase d, float partial) {
        double W = d.getBbWidth(), H = d.getBbHeight();
        Vec3 base = new Vec3(Mth.lerp(partial, d.xo, d.getX()), Mth.lerp(partial, d.yo, d.getY()), Mth.lerp(partial, d.zo, d.getZ()));
        float yaw = Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw)), up = new Vec3(0, 1, 0);
        boolean air = d.isFlying() || d.isHovering();
        List<Box> out = new ArrayList<>();
        // part, way in, centre {right, up, forward}, half sizes {right, up, forward} (times W, H, W)
        Object[][] parts = {
                {"peito", false, new double[]{0, 0.55, 0.05}, new double[]{0.34, 0.24, 0.62}},
                {"pescoco", false, new double[]{0, 0.78, 0.78}, new double[]{0.13, 0.13, 0.3}},
                {"cabeca", false, new double[]{0, 0.92, 1.15}, new double[]{0.15, 0.12, 0.24}},
                {"cauda", true, new double[]{0, 0.42, -0.95}, new double[]{0.13, 0.1, 0.38}},
                {"cauda", true, new double[]{0, 0.28, -1.65}, new double[]{0.08, 0.07, 0.36}},
                {"perna", true, new double[]{0.27, 0.2, 0.38}, new double[]{0.1, 0.2, 0.1}},
                {"perna", true, new double[]{-0.27, 0.2, 0.38}, new double[]{0.1, 0.2, 0.1}},
                {"perna", true, new double[]{0.29, 0.2, -0.42}, new double[]{0.11, 0.2, 0.12}},
                {"perna", true, new double[]{-0.29, 0.2, -0.42}, new double[]{0.11, 0.2, 0.12}},
                air ? new Object[]{"asa", true, new double[]{1.15, 0.7, 0.05}, new double[]{0.8, 0.04, 0.45}}
                    : new Object[]{"asa", true, new double[]{0.4, 0.62, 0.0}, new double[]{0.06, 0.24, 0.55}},
                air ? new Object[]{"asa", true, new double[]{-1.15, 0.7, 0.05}, new double[]{0.8, 0.04, 0.45}}
                    : new Object[]{"asa", true, new double[]{-0.4, 0.62, 0.0}, new double[]{0.06, 0.24, 0.55}},
        };
        for (Object[] p : parts) {
            double[] cc = (double[]) p[2], hh = (double[]) p[3];
            Vec3 c = base.add(right.scale(cc[0] * W)).add(up.scale(cc[1] * H)).add(fwd.scale(cc[2] * W));
            out.add(new Box((String) p[0], (Boolean) p[1], c, new Vec3[]{right, up, fwd}, new double[]{hh[0] * W, hh[1] * H, hh[2] * W}));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------- a rig, both sides
    /** a rig file read for its shape only (bones, joints, cubes): no drawing, so the server can use it too */
    public static final class RigData {
        public final List<String> names = new ArrayList<>();     // named bones, then the turned cubes' own joints
        final List<Integer> parent = new ArrayList<>();
        final List<float[]> restPose = new ArrayList<>();         // {x, y, z, xr, yr, zr} (model units, rad)
        final List<int[]> cubeBone = new ArrayList<>();
        final List<float[]> cubeMin = new ArrayList<>(), cubeMax = new ArrayList<>();
        final List<String> cubePart = new ArrayList<>();
        public int named;
        public final float ground, top;

        private RigData(JsonObject o) {
            ground = o.has("ground") ? o.get("ground").getAsFloat() : 0f;
            top = o.has("top") ? o.get("top").getAsFloat() : 32f;
            Map<String, JsonObject> bone = new LinkedHashMap<>();
            for (var b : o.getAsJsonArray("bones")) bone.put(b.getAsJsonObject().get("name").getAsString(), b.getAsJsonObject());
            Map<String, float[]> piv = new HashMap<>();
            for (var en : bone.entrySet()) {
                JsonObject b = en.getValue();
                float[] p = v(b, "pivot"), r = v(b, "rot");
                String pn = b.has("parent") && !b.get("parent").isJsonNull() ? b.get("parent").getAsString() : null;
                float[] pp = pn != null ? piv.get(pn) : null;
                names.add(en.getKey());
                parent.add(pn != null ? names.indexOf(pn) : -1);
                restPose.add(pp == null ? new float[]{-p[0], 24f - p[1], p[2], -r[0] * Mth.DEG_TO_RAD, -r[1] * Mth.DEG_TO_RAD, r[2] * Mth.DEG_TO_RAD}
                        : new float[]{-(p[0] - pp[0]), -(p[1] - pp[1]), p[2] - pp[2], -r[0] * Mth.DEG_TO_RAD, -r[1] * Mth.DEG_TO_RAD, r[2] * Mth.DEG_TO_RAD});
                piv.put(en.getKey(), p);
            }
            named = names.size();
            for (var ce : o.getAsJsonArray("cubes")) {
                JsonObject c = ce.getAsJsonObject();
                String bn = c.get("bone").getAsString();
                int bi = names.indexOf(bn);
                if (bi < 0 || bi >= named) continue;
                float[] p = piv.get(bn), f = v(c, "from"), t = v(c, "to");
                float[] o2 = p;
                if (c.has("rot") && !c.get("rot").isJsonNull()) {
                    float[] co = v(c, "origin"), cr = v(c, "rot");
                    names.add(bn + "#" + names.size());
                    parent.add(bi);
                    restPose.add(new float[]{-(co[0] - p[0]), -(co[1] - p[1]), co[2] - p[2], -cr[0] * Mth.DEG_TO_RAD, -cr[1] * Mth.DEG_TO_RAD, cr[2] * Mth.DEG_TO_RAD});
                    bi = names.size() - 1;
                    o2 = co;
                }
                float[] mn = {o2[0] - t[0], o2[1] - t[1], f[2] - o2[2]};
                cubeBone.add(new int[]{bi});
                cubeMin.add(mn);
                cubeMax.add(new float[]{mn[0] + t[0] - f[0], mn[1] + t[1] - f[1], mn[2] + t[2] - f[2]});
                cubePart.add(bn);
            }
        }

        /** the rest pose of the named bones */
        public float[][] rest() {
            float[][] r = new float[named][];
            for (int i = 0; i < named; i++) r[i] = restPose.get(i).clone();
            return r;
        }

        /** every bone's matrix in model space (model units), from the named bones' pose */
        public Matrix4f[] matrices(float[][] pose) {
            Matrix4f[] m = new Matrix4f[names.size()];
            for (int i = 0; i < names.size(); i++) {
                float[] p = i < named && pose != null && i < pose.length && pose[i] != null ? pose[i] : restPose.get(i);
                int pa = parent.get(i);
                Matrix4f x = pa >= 0 ? new Matrix4f(m[pa]) : new Matrix4f();
                x.translate(p[0], p[1], p[2]).rotateZYX(p[5], p[4], p[3]);
                m[i] = x;
            }
            return m;
        }

        public List<Box> boxes(LivingEntity b, float partial, float[][] pose) {
            Matrix4f e = placed(b, this, partial);
            Matrix4f[] m = matrices(pose);
            List<Box> out = new ArrayList<>(cubeBone.size());
            for (int i = 0; i < cubeBone.size(); i++) {
                Matrix4f w = new Matrix4f(e).mul(m[cubeBone.get(i)[0]]);
                float[] mn = cubeMin.get(i), mx = cubeMax.get(i);
                Vector3f c = w.transformPosition(new Vector3f((mn[0] + mx[0]) / 2, (mn[1] + mx[1]) / 2, (mn[2] + mx[2]) / 2));
                Vec3[] ax = new Vec3[3];
                double[] h = new double[3];
                for (int a = 0; a < 3; a++) {
                    Vector3f d = w.transformDirection(new Vector3f(a == 0 ? 1 : 0, a == 1 ? 1 : 0, a == 2 ? 1 : 0));
                    float len = d.length();
                    ax[a] = new Vec3(d.x / len, d.y / len, d.z / len);
                    h[a] = Math.max(0.02, (mx[a] - mn[a]) / 2 * len);
                }
                out.add(new Box(cubePart.get(i), true, new Vec3(c.x, c.y, c.z), ax, h));
            }
            return out;
        }

        private static float[] v(JsonObject o, String k) {
            if (!o.has(k) || o.get(k).isJsonNull()) return new float[]{0, 0, 0};
            JsonArray a = o.getAsJsonArray(k);
            float[] r = new float[a.size()];
            for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsFloat();
            return r;
        }

        private static final Map<String, RigData> CACHE = new ConcurrentHashMap<>();
        public static RigData get(String name) {
            return CACHE.computeIfAbsent(name, n -> {
                try (var in = Body.class.getResourceAsStream("/assets/iafvivo/rigs/" + n + ".json")) {
                    if (in == null) return null;
                    return new RigData(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
                } catch (Exception ex) {
                    org.slf4j.LoggerFactory.getLogger("iafvivo").warn("[IaF Vivo] rig {} could not be read", n, ex);
                    return null;
                }
            });
        }
    }
}
