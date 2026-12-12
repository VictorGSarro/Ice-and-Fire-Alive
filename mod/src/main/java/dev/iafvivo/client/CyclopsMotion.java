package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import dev.iafvivo.Body;
import dev.iafvivo.Boss;
import dev.iafvivo.Num;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The cyclops' body as the dragons' (Alive, Gait, Stride): the clips say what it means to do and how it carries
 * itself; this says what its weight does about it. Four layers, each with its own job and none touching another's:
 *
 *   1. the base: standing, walking, running, the furious run, blended by how fast it really goes, with the cycle driven
 *      by the ground it covers (the feet do not slide), and the clip of what it does over it (a blow, a turn, a fall);
 *   2. its motion: it leans into a turn, its chest turns before its hips, braking throws it forward and setting off
 *      leaves it behind, every footfall goes through it;
 *   3. what hangs on it: the belly and the chest's fat, the arms, the jaw, on slow springs that lag, overshoot and
 *      settle (a fall or a landing sets them going hard);
 *   4. the ground: each foot is put on the ground under it (a step, a slope), the hips drop to the lower foot and the
 *      legs bend for it (the dragons' two-bone legs), within what its legs can do.
 *
 * Everything here adds to the pose and is weighed down while it falls, lies there or holds someone, so it never
 * fights the clip.
 */
final class CyclopsMotion {
    private CyclopsMotion() {}

    /** how far its body goes in one cycle of each clip (model units), as the clips were made */
    static final float WALK_STRIDE = 20f, RUN_STRIDE = 28.5f, FURY_STRIDE = 30.5f;
    static final float THIGH = 11.64f, SHIN = 12.15f;

    static final class M {
        // ---- measured each tick
        double ox = Double.NaN, oz;
        float spd, fwd, yawRate, fwdAcc, latAcc;          // blocks/s, blocks/s, rad/s, blocks/s^2, blocks/s^2
        float phase, phaseO;                              // the locomotion cycle (0..1 a cycle, keeps counting)
        float wMove, wRun, wFury;                         // how much it walks / runs / runs in fury
        float kick, kickSide; boolean kicked;             // a footfall to feel (strength, which side)
        // ---- per frame
        float lastAge = Float.NaN, liftO, liftV;
        final Alive.Spring lean = new Alive.Spring(), pitch = new Alive.Spring(), lead = new Alive.Spring(),
                bellyX = new Alive.Spring(), bellyY = new Alive.Spring(), bellyZ = new Alive.Spring(),
                chestX = new Alive.Spring(), chestZ = new Alive.Spring(),
                armX = new Alive.Spring(), armZ = new Alive.Spring(), headX = new Alive.Spring(), jaw = new Alive.Spring();
        float pelvis, riseR, riseL, slope, dt;
        final float[] sole = new float[6];               // per leg: shin x, shin z, thigh z (rad) laying the sole on the ground
        final Anim.Pose a = new Anim.Pose(), b = new Anim.Pose(), base = new Anim.Pose();
    }
    private static final Map<EntityCyclops, M> MS = new WeakHashMap<>();
    static M m(EntityCyclops c) { return MS.computeIfAbsent(c, k -> new M()); }

    static float k(EntityCyclops c) {
        Body.RigData rd = Body.RigData.get("ciclope");
        return rd != null ? Body.scale(c, rd) : 2.6f;
    }

    // ------------------------------------------------------------------------------------------- each tick
    /** how it moves (from where it really went), its cycle, its footfalls; returns the footfall's side (+1 left, -1 right, 0 none) */
    static int tick(EntityCyclops c, boolean rooted, boolean acting) {
        M m = m(c);
        double dx = c.getX() - c.xo, dz = c.getZ() - c.zo;
        if (Double.isNaN(m.ox)) { m.ox = c.getX(); m.oz = c.getZ(); }
        float yaw = c.yBodyRot * Mth.DEG_TO_RAD;
        float fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        float fwd = (float) (dx * fx + dz * fz) * 20f;
        float spd = (float) Math.sqrt(dx * dx + dz * dz) * 20f;
        if (rooted) { fwd = 0; spd = 0; }
        float yr = Mth.wrapDegrees(c.yBodyRot - c.yBodyRotO) * Mth.DEG_TO_RAD * 20f;
        float acc = (fwd - m.fwd) * 20f;
        m.fwdAcc = Alive.approach(m.fwdAcc, Mth.clamp(acc, -20f, 20f), 6f, 0.05f);
        m.latAcc = Alive.approach(m.latAcc, fwd * yr, 6f, 0.05f);
        m.yawRate = Alive.approach(m.yawRate, yr, 8f, 0.05f);
        m.fwd = fwd;
        m.spd = Alive.approach(m.spd, spd, 10f, 0.05f);
        // which clip carries it: by its real speed, never snapped
        float wm = rooted || acting ? 0f : smooth(0.12f, 0.7f, m.spd);
        float wr = smooth(2.3f, 3.9f, m.spd);
        float wf = Boss.enraged(c) && m.spd > 3.4f ? 1f : 0f;
        m.wMove = Alive.approach(m.wMove, wm, 5f, 0.05f);
        m.wRun = Alive.approach(m.wRun, wr, 4f, 0.05f);
        m.wFury = Alive.approach(m.wFury, wf, 3f, 0.05f);
        // the cycle moves with the ground it covers (one cycle = the body's travel in the clip)
        float k = k(c);
        float stride = Mth.lerp(m.wRun, WALK_STRIDE, Mth.lerp(m.wFury, RUN_STRIDE, FURY_STRIDE)) * k / 16f;
        m.phaseO = m.phase;
        if (m.wMove > 0.02f) m.phase += (float) Math.sqrt(dx * dx + dz * dz) / Math.max(0.5f, stride);
        else {                                           // standing: it settles its feet, the cycle eases to a stance
            float half = Math.round(m.phase * 2f) / 2f;
            m.phase = Alive.approach(m.phase, half, 3f, 0.05f);
        }
        int before = Mth.floor(m.phaseO * 2f), after = Mth.floor(m.phase * 2f);
        if (after != before && m.wMove > 0.3f) {
            m.kick = 1f + 0.4f * m.wRun + 0.3f * m.wFury;
            m.kickSide = (after & 1) == 0 ? 1f : -1f;    // phase 0: the left foot comes down, 0.5: the right
            m.kicked = true;
            return (int) m.kickSide;
        }
        return 0;
    }

    static float smooth(float a, float b, float x) { float t = Mth.clamp((x - a) / (b - a), 0f, 1f); return t * t * (3 - 2 * t); }

    // ------------------------------------------------------------------------------------------- layer 1: the base
    /** standing, walking, running, the furious run: blended into m.base */
    static Anim.Pose base(EntityCyclops c, float age, float pt) {
        M m = m(c);
        m.base.clear();
        Anim idle = Anim.get("ciclope_parado"), walk = Anim.get("ciclope_andar"), run = Anim.get("ciclope_correr"), fury = Anim.get("ciclope_furia");
        float ph = Mth.lerp(pt, m.phaseO, m.phase);
        float wm = m.wMove;
        if (idle != null && wm < 0.999f) { idle.sample(age / 20f + c.getId() * 0.37f, m.a); add(m.base, m.a, 1f - wm); }
        if (wm > 0.001f) {
            float wr = run == null ? 0f : m.wRun, wf = fury == null ? 0f : m.wFury;
            if (walk != null && wr < 0.999f) { walk.sample(frac(ph) * walk.length, m.a); add(m.base, m.a, wm * (1f - wr)); }
            if (run != null && wr > 0.001f && wf < 0.999f) { run.sample(frac(ph) * run.length, m.a); add(m.base, m.a, wm * wr * (1f - wf)); }
            if (fury != null && wr > 0.001f && wf > 0.001f) { fury.sample(frac(ph) * fury.length, m.a); add(m.base, m.a, wm * wr * wf); }
        }
        return m.base;
    }
    static float frac(float x) { return x - Mth.floor(x); }

    static void add(Anim.Pose into, Anim.Pose p, float w) {
        if (w <= 1e-4f) return;
        for (var e : p.d.entrySet()) {
            float[] t = into.d.computeIfAbsent(e.getKey(), x -> new float[3]), v = e.getValue();
            t[0] += v[0] * w; t[1] += v[1] * w; t[2] += v[2] * w;
        }
        into.lift += p.lift * w;
    }
    /** p over 'into' by weight w (bones p does not move keep what is there) */
    static void over(Anim.Pose into, Anim.Pose p, float w) {
        if (w <= 1e-4f) return;
        for (var e : p.d.entrySet()) {
            float[] t = into.d.computeIfAbsent(e.getKey(), x -> new float[3]), v = e.getValue();
            t[0] = Mth.lerp(w, t[0], v[0]); t[1] = Mth.lerp(w, t[1], v[1]); t[2] = Mth.lerp(w, t[2], v[2]);
        }
        into.lift = Mth.lerp(w, into.lift, p.lift);
    }

    // ------------------------------------------------------------------------------------------- layers 2 and 3
    /**
     * Its weight: phys weighs the leaning and the inertia (down while it acts, gone while it lies there); fat the
     * belly, chest and arms (they always hang on it, and a fall sets them going).
     */
    static void secondary(EntityCyclops c, Rig rig, float age, float lift, float phys, float fat) {
        M m = m(c);
        float dt = Float.isNaN(m.lastAge) ? 0f : Mth.clamp((age - m.lastAge) / 20f, 0f, 0.1f);
        m.lastAge = age; m.dt = dt;
        float bal = (float) Num.ciclope_balanco, ine = (float) Num.ciclope_inercia, gor = (float) Num.ciclope_gordura * fat;
        float hzK = 1.6f / (float) Math.max(0.3, Num.ciclope_assentar);
        float tilt = (float) Num.ciclope_inclinacao_max * Mth.DEG_TO_RAD;
        if (dt > 0f) {
            // a drop that stops (it lands, sits, falls): what hangs on it goes on down
            float lv = (lift - m.liftO) / dt;
            float jolt = Mth.clamp(lv - m.liftV, -60f, 60f);
            m.liftV = lv;
            if (jolt > 4f) {
                m.bellyX.v += jolt * 0.022f * gor; m.chestX.v += jolt * 0.014f * gor;
                m.armX.v += jolt * 0.01f * gor; m.jaw.v += jolt * 0.02f * gor;
            }
            // a footfall goes through it all
            if (m.kicked) {
                m.kicked = false;
                float s = m.kick * phys;
                m.bellyX.v += 1.1f * s * gor; m.bellyZ.v += 0.55f * m.kickSide * s * gor;
                m.chestX.v += 0.6f * s * gor; m.chestZ.v += 0.3f * m.kickSide * s * gor;
                m.pitch.v += 0.18f * s; m.armX.v += 0.35f * s; m.headX.v -= 0.3f * s; m.jaw.v += 0.7f * s;
                m.lean.v += 0.08f * m.kickSide * s;
            }
        }
        m.liftO = lift;
        float turnLean = Mth.clamp(-m.yawRate * Math.max(0f, m.fwd) * 0.09f * bal, -tilt, tilt) * phys;
        float brake = Mth.clamp(-m.fwdAcc * 0.045f * ine, -tilt, tilt) * phys;
        float leadT = Mth.clamp(m.yawRate * 0.2f * bal, -0.45f, 0.45f) * phys;
        float lean = m.lean.step(turnLean, 0.9f * hzK, 0.55f, 0.5f, dt);
        float pitch = m.pitch.step(brake, 1.1f * hzK, 0.38f, 0.5f, dt);
        float lead = m.lead.step(leadT, 1.6f * hzK, 0.7f, 0.6f, dt);
        float bx = m.bellyX.step(m.fwdAcc * 0.035f * gor * phys, 1.3f * hzK, 0.22f, 0.45f, dt);
        float by = m.bellyY.step(-m.yawRate * 0.16f * gor * phys, 0.9f * hzK, 0.22f, 0.4f, dt);
        float bz = m.bellyZ.step(-m.latAcc * 0.035f * gor * phys, 1.1f * hzK, 0.22f, 0.4f, dt);
        float cx = m.chestX.step(m.fwdAcc * 0.018f * gor * phys, 1.8f * hzK, 0.25f, 0.3f, dt);
        float cz = m.chestZ.step(-m.latAcc * 0.018f * gor * phys, 1.6f * hzK, 0.25f, 0.3f, dt);
        float ax = m.armX.step(m.fwdAcc * 0.055f * ine * phys, 0.8f * hzK, 0.3f, 0.6f, dt);
        float az = m.armZ.step(-m.yawRate * Math.max(0f, m.fwd) * 0.05f * ine * phys, 0.75f * hzK, 0.3f, 0.5f, dt);
        float hx = m.headX.step(0f, 1.6f * hzK, 0.4f, 0.3f, dt);
        float jw = m.jaw.step(0f, 2.2f, 0.3f, 0.25f, dt);
        ModelPart body = rig.bones.get(rig.firstBone);
        if (body != null) body.zRot += lean * 0.4f;
        add(rig, "UpperBody", pitch, lead * 0.6f, lean * 0.6f);
        add(rig, "Head", -pitch * 0.55f + hx, lead * 0.5f, -lean * 0.4f);
        add(rig, "Belly", bx, by - lead * 0.25f, bz);
        add(rig, "Chest", cx, 0f, cz);
        add(rig, "rightarm", ax, 0f, az);
        add(rig, "leftarm", ax, 0f, az);
        add(rig, "rightarm2", ax * -0.4f, 0f, 0f);
        add(rig, "leftarm2", ax * -0.4f, 0f, 0f);
        add(rig, "Jaw", Math.max(-0.05f, jw), 0f, 0f);
    }

    static void add(Rig r, String bone, float x, float y, float z) {
        ModelPart p = r.bones.get(bone);
        if (p != null) { p.xRot += x; p.yRot += y; p.zRot += z; }
    }

    // ------------------------------------------------------------------------------------------- layer 4: the ground
    /**
     * Each foot on the ground under it: the hips come down to the lower foot (never more than its legs allow), the
     * higher one bends its knee for the step (two-bone leg, as the dragons'), and the chest leans into a slope.
     */
    static void ground(EntityCyclops c, Rig rig, float pt, float w) {
        M m = m(c);
        Body.RigData rd = Body.RigData.get("ciclope");
        if (rd == null) return;
        float k = k(c);
        float dt = m.dt;
        if (w <= 0.001f) {
            m.pelvis = Alive.approach(m.pelvis, 0f, 6f, dt); m.riseR = Alive.approach(m.riseR, 0f, 6f, dt); m.riseL = Alive.approach(m.riseL, 0f, 6f, dt);
        } else {
            float[][] pose = pose(rig, rd);
            Matrix4f[] mx = rd.matrices(pose);
            Matrix4f place = Body.placed(c, rd, pt);
            double y = Mth.lerp(pt, c.yo, c.getY());
            float[] d = new float[2], fwd = new float[2];
            String[] legs = {"rightleg", "leftleg"};
            for (int i = 0; i < 2; i++) {
                int hi = rd.names.indexOf(legs[i]), ki = rd.names.indexOf(legs[i] + "2");
                if (hi < 0 || ki < 0) return;
                Vector3f foot = new Vector3f(0f, SHIN, -1f);
                Vector3f fm = mx[ki].transformPosition(new Vector3f(foot));
                Vector3f hm = mx[hi].transformPosition(new Vector3f());
                fwd[i] = -(fm.z - hm.z);
                Vector3f fw = new Matrix4f(place).mul(mx[ki]).transformPosition(foot);
                double g = Alive.probe(c.level(), fw.x, fw.z, y + Num.ciclope_pe_subir_max + 0.4, Num.ciclope_pe_subir_max + Num.ciclope_corpo_descer_max + 1.2);
                d[i] = Double.isNaN(g) ? 0f : (float) (g - y);
            }
            float pel = Mth.clamp(Math.min(d[0], d[1]), (float) -Num.ciclope_corpo_descer_max, 0f);
            float up = (float) Num.ciclope_pe_subir_max;
            m.pelvis = Alive.ease(m.pelvis, pel * w, 7f, 0.08f, dt);
            m.riseR = Alive.ease(m.riseR, Mth.clamp(d[0] - pel, 0f, up) * w, 9f, 0.1f, dt);
            m.riseL = Alive.ease(m.riseL, Mth.clamp(d[1] - pel, 0f, up) * w, 9f, 0.1f, dt);
            float span = Math.abs(fwd[0] - fwd[1]) * k / 16f;
            float sl = span > 0.4f ? (float) Math.atan2((fwd[0] > fwd[1] ? d[0] - d[1] : d[1] - d[0]), span) : 0f;
            m.slope = Alive.approach(m.slope, sl * w, 4f, dt);
        }
        ModelPart body = rig.bones.get(rig.firstBone);
        if (body != null) body.y -= m.pelvis * 16f / k;
        add(rig, "UpperBody", Mth.clamp(m.slope * 0.45f, -0.3f, 0.3f), 0f, 0f);
        bend(rig, rd, "rightleg", m.riseR * 16f / k);
        bend(rig, rd, "leftleg", m.riseL * 16f / k);
        soles(c, rig, rd, pt, w, m);
    }

    /**
     * The sole flat on the ground under it, whatever the animation does above: for each foot that is down (a
     * swinging one is left as the clip has it), the lower leg turns until the bottom of the foot lies along the
     * ground's slope, and the thigh takes up part of the turn so the foot stays where it was put. Solved on the
     * whole posed leg (not a fixed angle on the model), so it holds through every clip and every step.
     */
    static void soles(EntityCyclops c, Rig rig, Body.RigData rd, float pt, float w, M m) {
        String[] legs = {"rightleg", "leftleg"};
        float dt = m.dt;
        for (int i = 0; i < 2; i++) {
            ModelPart hip = rig.bones.get(legs[i]), knee = rig.bones.get(legs[i] + "2");
            int ki = rd.names.indexOf(legs[i] + "2"), ci = -1;
            for (int j = rd.named; j < rd.names.size(); j++) if (rd.names.get(j).startsWith(legs[i] + "2#")) { ci = j; break; }
            if (hip == null || knee == null || ki < 0) continue;
            float tx = 0f, tz = 0f, th = 0f;
            if (w > 0.001f) {
                Matrix4f place = Body.placed(c, rd, pt);
                Matrix4f[] mx = rd.matrices(pose(rig, rd));
                Vector3f fw = new Matrix4f(place).mul(mx[ki]).transformPosition(new Vector3f(0f, SHIN, -1f));
                double y0 = fw.y + 1.5;
                double g = Alive.probe(c.level(), fw.x, fw.z, y0, 3.5);
                if (!Double.isNaN(g)) {
                    float contact = Mth.clamp(1f - (float) (fw.y - g - 0.08) / 0.5f, 0f, 1f);
                    // the ground's slope under the foot
                    double gx1 = Alive.probe(c.level(), fw.x + 0.45, fw.z, y0, 3.5), gx0 = Alive.probe(c.level(), fw.x - 0.45, fw.z, y0, 3.5);
                    double gz1 = Alive.probe(c.level(), fw.x, fw.z + 0.45, y0, 3.5), gz0 = Alive.probe(c.level(), fw.x, fw.z - 0.45, y0, 3.5);
                    double sx = Double.isNaN(gx1) || Double.isNaN(gx0) ? 0 : Mth.clamp((gx1 - gx0) / 0.9, -1, 1);
                    double sz = Double.isNaN(gz1) || Double.isNaN(gz0) ? 0 : Mth.clamp((gz1 - gz0) / 0.9, -1, 1);
                    Vector3f down = new Vector3f((float) sx, -1f, (float) sz).normalize();   // into the ground
                    if (contact > 0.01f) {
                        float[] sol = solve(rig, rd, place, hip, knee, ki, ci, down);
                        tx = sol[0] * contact; tz = sol[1] * contact; th = sol[2] * contact;
                    }
                }
            }
            m.sole[i * 3] = Alive.ease(m.sole[i * 3], tx * w, 10f, 0.12f, dt);
            m.sole[i * 3 + 1] = Alive.ease(m.sole[i * 3 + 1], tz * w, 10f, 0.12f, dt);
            m.sole[i * 3 + 2] = Alive.ease(m.sole[i * 3 + 2], th * w, 10f, 0.12f, dt);
            knee.xRot += m.sole[i * 3]; knee.zRot += m.sole[i * 3 + 1]; hip.zRot += m.sole[i * 3 + 2];
        }
    }

    /** the turn of shin (x, z) and thigh (z) that lays the sole along `down`: a few small steps on the posed leg */
    static float[] solve(Rig rig, Body.RigData rd, Matrix4f place, ModelPart hip, ModelPart knee, int ki, int ci, Vector3f down) {
        float x0 = knee.xRot, z0 = knee.zRot, h0 = hip.zRot;
        float dx = 0f, dz = 0f, dh = 0f, e = 0.02f;
        Vector3f foot0 = footAt(rig, rd, place, ki);
        for (int it = 0; it < 3; it++) {
            knee.xRot = x0 + dx; knee.zRot = z0 + dz; hip.zRot = h0 + dh;
            Vector3f n = sole(rig, rd, place, ki, ci);
            knee.xRot += e; Vector3f nx = sole(rig, rd, place, ki, ci); knee.xRot -= e;
            knee.zRot += e; Vector3f nz = sole(rig, rd, place, ki, ci); knee.zRot -= e;
            // two unknowns, three equations: least squares on n + Jx dx + Jz dz = down
            Vector3f jx = nx.sub(n, new Vector3f()).div(e), jz = nz.sub(n, new Vector3f()).div(e), r = down.sub(n, new Vector3f());
            float a11 = jx.dot(jx), a12 = jx.dot(jz), a22 = jz.dot(jz), b1 = jx.dot(r), b2 = jz.dot(r);
            float det = a11 * a22 - a12 * a12;
            if (Math.abs(det) < 1e-6f) break;
            dx += Mth.clamp((b1 * a22 - b2 * a12) / det, -0.3f, 0.3f);
            dz += Mth.clamp((a11 * b2 - a12 * b1) / det, -0.3f, 0.3f);
            // the thigh brings the foot back over where it stood (sideways), the shin turning back as much
            knee.xRot = x0 + dx; knee.zRot = z0 + dz; hip.zRot = h0 + dh;
            Vector3f f = footAt(rig, rd, place, ki), off = f.sub(foot0, new Vector3f()); off.y = 0;
            hip.zRot += e; Vector3f fh = footAt(rig, rd, place, ki).sub(f); fh.y = 0; hip.zRot -= e;
            float jj = fh.dot(fh) / (e * e);
            if (jj > 1e-6f) {
                float step = Mth.clamp(-off.dot(fh) / e / jj * 0.6f, -0.25f, 0.25f);
                dh += step; dz -= step;
            }
        }
        knee.xRot = x0; knee.zRot = z0; hip.zRot = h0;
        float lim = (float) Num.ciclope_pe_inclinar_max * Mth.DEG_TO_RAD;
        return new float[]{Mth.clamp(dx, -lim, lim), Mth.clamp(dz, -lim, lim), Mth.clamp(dh, -lim, lim)};
    }
    static Vector3f sole(Rig rig, Body.RigData rd, Matrix4f place, int ki, int ci) {
        Matrix4f[] mx = rd.matrices(pose(rig, rd));
        Matrix4f m = new Matrix4f(place).mul(mx[ci >= 0 ? ci : ki]);
        return m.transformDirection(new Vector3f(0f, 1f, 0f)).normalize();
    }
    static Vector3f footAt(Rig rig, Body.RigData rd, Matrix4f place, int ki) {
        Matrix4f[] mx = rd.matrices(pose(rig, rd));
        return new Matrix4f(place).mul(mx[ki]).transformPosition(new Vector3f(0f, SHIN, -1f));
    }

    /** the leg folds so its foot comes up by u (model units), the foot staying where it was over the ground */
    static void bend(Rig rig, Body.RigData rd, String leg, float u) {
        if (u < 0.01f) return;
        ModelPart hip = rig.bones.get(leg), knee = rig.bones.get(leg + "2");
        if (hip == null || knee == null) return;
        float[][] pose = pose(rig, rd);
        Matrix4f[] mx = rd.matrices(pose);
        int hi = rd.names.indexOf(leg), ki = rd.names.indexOf(leg + "2");
        Vector3f h = mx[hi].transformPosition(new Vector3f()), f = mx[ki].transformPosition(new Vector3f(0f, SHIN, -1f));
        float down = f.y - h.y, fw = -(f.z - h.z);
        float a = THIGH, b = SHIN, max = (float) Num.ciclope_perna_ext_max * (a + b), min = Math.abs(a - b) + 2f;
        float d0 = Mth.clamp((float) Math.sqrt(down * down + fw * fw), min, max);
        float down1 = down - u;
        float d1 = Mth.clamp((float) Math.sqrt(down1 * down1 + fw * fw), min, max);
        float k0 = knee(a, b, d0), k1 = knee(a, b, d1);
        float al0 = (float) Math.atan2(b * Mth.sin(k0), a + b * Mth.cos(k0)), al1 = (float) Math.atan2(b * Mth.sin(k1), a + b * Mth.cos(k1));
        float ph0 = (float) Math.atan2(fw, down), ph1 = (float) Math.atan2(fw, down1);
        hip.xRot -= (ph1 + al1) - (ph0 + al0);
        knee.xRot += k1 - k0;
    }
    static float knee(float a, float b, float d) {
        return (float) Math.acos(Mth.clamp((d * d - a * a - b * b) / (2 * a * b), -1f, 1f));
    }

    static float[][] pose(Rig rig, Body.RigData rd) {
        float[][] out = new float[rd.named][];
        for (int i = 0; i < rd.named; i++) {
            ModelPart p = rig.bones.get(rd.names.get(i));
            out[i] = p == null ? null : new float[]{p.x, p.y, p.z, p.xRot, p.yRot, p.zRot};
        }
        return out;
    }
}
