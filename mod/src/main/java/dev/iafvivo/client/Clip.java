package dev.iafvivo.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * An animation made in the editor (assets/iafvivo/anims, format iafvivo-anim-1): key poses, each bone as a change on
 * the rest pose (Tabula axes), a lift of the body, played the way the editor plays it (a smooth curve through the keys,
 * or eased from key to key). Sampled into a Pose, which is then set onto the model or added to it.
 */
final class Clip {
    final boolean loop, smooth;
    final float length;
    final float[] times, lifts;
    final String[] bones;
    final float[][][] rot;            // [frame][bone] {x, y, z} rad

    private Clip(JsonObject o) {
        loop = o.has("loop") && o.get("loop").getAsBoolean();
        smooth = o.has("smooth") && o.get("smooth").getAsBoolean();
        var fr = o.getAsJsonArray("frames");
        int n = fr.size();
        times = new float[n]; lifts = new float[n];
        Set<String> names = new LinkedHashSet<>();
        for (var e : fr) names.addAll(e.getAsJsonObject().getAsJsonObject("bones").keySet());
        bones = names.toArray(new String[0]);
        rot = new float[n][bones.length][3];
        for (int i = 0; i < n; i++) {
            JsonObject f = fr.get(i).getAsJsonObject();
            times[i] = f.get("time").getAsFloat();
            lifts[i] = f.has("lift") ? f.get("lift").getAsFloat() : 0f;
            JsonObject b = f.getAsJsonObject("bones");
            for (int k = 0; k < bones.length; k++) {
                if (!b.has(bones[k])) continue;
                var a = b.getAsJsonArray(bones[k]);
                for (int c = 0; c < 3; c++) rot[i][k][c] = a.get(c).getAsFloat() * Mth.DEG_TO_RAD;
            }
        }
        length = o.has("length") ? o.get("length").getAsFloat() : times[n - 1];
    }

    static Clip load(String name) {
        try (var in = Clip.class.getResourceAsStream("/assets/iafvivo/anims/" + name + ".json")) {
            if (in == null) return null;
            return new Clip(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception e) {
            return null;
        }
    }

    static final Clip WALK = load("andar"), RUN = load("correr"), IDLE = load("parado"),
            SIT = load("sentado"), YAWN = load("sentado_bocejar"), SHAKE = load("sentado_sacudir"),
            FLAP = load("bater_asas"), HOVER = load("pairar"), GLIDE = load("planar"), DIVE = load("mergulho"),
            TAKE_OFF = load("decolar"), LAND = load("pousar"),
            EAT = load("comer"), STROKE = load("carinho"), HAPPY = load("feliz"), REFUSE = load("recusar"), ROAR = load("rugido"),
            IMPACT = load("impacto"), DOWN = load("caido"), GET_UP = load("levantar"),
            BITE = load("mordida"), SHAKE_PREY = load("abocanhar_sacudir"), TAIL_WHIP = load("rabada"), WING_BUFFET = load("asas_empurrao"),
            AIR_CLAWS = load("garras_ar"), FIRE_BLAST = load("fogo_explosao"), FIRE_IN = load("fogo_rajada_inicio"),
            FIRE = load("fogo_rajada"), FIRE_OUT = load("fogo_rajada_fim"),
            ROAR_FAR = load("rugido_distante"), ROAR_GENTLE = load("rugido_gentil"), ROAR_CHALLENGE = load("rugido_desafio"), ROAR_FEAR = load("rugido_medo"),
            NUZZLE = load("cabecada"), NUZZLE_R = load("cabecada_dir"), NUZZLE_RUB = load("cabecada_esfregar"), NUZZLE_RUB_R = load("cabecada_esfregar_dir");
    // changing how it holds itself, as an animal does it: stepping, leaning on the wings, pushing up, letting the weight down
    static final Clip SIT_IN = load("sentar_entrar"), SIT_OUT = load("sentar_sair"), LIE_DOWN = load("dormir_deitar"), WAKE_UP = load("dormir_levantar");
    // the wings in the air, from one way of flying to another
    static final Clip GLIDE_TO_FLAP = load("asas_planar_para_bater"), FLAP_TO_GLIDE = load("asas_bater_para_planar"),
            DIVE_OUT = load("asas_abrir_do_mergulho"), DIVE_IN = load("asas_fechar_para_mergulho");
    static boolean posture(Clip c) { return c != null && (c == SIT_IN || c == SIT_OUT || c == LIE_DOWN || c == WAKE_UP); }
    static final Clip SLEEP_TOP = load("dormir_em_cima");          // the pair asleep: draped on the other's back
    static final Clip SLEEP_SIDE = load("dormir_ao_lado");          // against the much bigger one (it on the left)
    static final Clip SLEEP_SIDE_R = load("dormir_abraco");         // (it on the right, where the other's head curls: face to face, its arm over the other's back)
    static final Clip SLEEP_UNDER = load("dormir_por_baixo");       // the one already asleep with the other on its back: flatter, wings in
    static final Clip SLEEP_TUCK = load("dormir_asa_recolhida");    // the one already asleep with the other against it: that wing tucked in
    static final Clip ROLL_IN = load("danca_virada_entrar"), ROLL_HELD = load("danca_virada_agarrado"), ROLL_OUT = load("danca_virada_soltar");   // the dance: the lower one, on its back
    static final Clip CLAWS_IN = load("danca_garras_cima_entrar"), CLAWS_HELD = load("danca_garras_cima_agarrado"), CLAWS_OUT = load("danca_garras_cima_soltar");   // the upper one

    /** a sampled pose: per bone its change on the rest pose (rad), and the lift (units) */
    static final class Pose {
        final Map<String, float[]> d = new HashMap<>();
        float lift;
        void clear() { d.clear(); lift = 0f; }
    }

    private static final Quaternionf Q0 = new Quaternionf(), Q1 = new Quaternionf(), Q2 = new Quaternionf(), Q3 = new Quaternionf();
    private static final Vector3f E = new Vector3f();

    /** the pose at time t (s); relative: as a change from the first key (for layers added onto another pose) */
    void sample(TabulaModel m, float t, Pose out, boolean relative) {
        out.clear();
        int n = times.length;
        if (loop) t = ((t % length) + length) % length;
        int i = n - 1; float s = 0f;
        if (!(t >= times[n - 1] && !loop)) {
            for (int k = 0; k < n; k++) {
                float end = k + 1 < n ? times[k + 1] : length;
                if (t < end || k == n - 1) { i = k; s = end > times[k] ? Mth.clamp((t - times[k]) / (end - times[k]), 0f, 1f) : 0f; break; }
            }
        }
        int a = idx(i - 1), b = i, c = idx(i + 1), e = idx(i + 2);
        boolean curve = smooth && n > 2;
        float se = s * s * (3 - 2 * s);
        out.lift = curve ? cr(lifts[a], lifts[b], lifts[c], lifts[e], s) : Mth.lerp(se, lifts[b], lifts[c]);
        if (relative) out.lift -= lifts[0];
        for (int k = 0; k < bones.length; k++) {
            AdvancedModelBox box = m.getCube(bones[k]);
            if (box == null) continue;
            float rx = box.defaultRotationX, ry = box.defaultRotationY, rz = box.defaultRotationZ;
            q(Q1, rx, ry, rz, rot[b][k]); q(Q2, rx, ry, rz, rot[c][k]);
            Quaternionf r;
            if (curve) {
                q(Q0, rx, ry, rz, rot[a][k]); q(Q3, rx, ry, rz, rot[e][k]);
                if (Q0.dot(Q1) < 0) Q0.mul(-1f); if (Q2.dot(Q1) < 0) Q2.mul(-1f); if (Q3.dot(Q1) < 0) Q3.mul(-1f);
                r = new Quaternionf(cr(Q0.x, Q1.x, Q2.x, Q3.x, s), cr(Q0.y, Q1.y, Q2.y, Q3.y, s), cr(Q0.z, Q1.z, Q2.z, Q3.z, s), cr(Q0.w, Q1.w, Q2.w, Q3.w, s)).normalize();
            } else r = new Quaternionf(Q1).slerp(Q2, se);
            zyx(r, E);
            float[] v = {wrap(E.x - rx), wrap(E.y - ry), wrap(E.z - rz)};
            if (relative) for (int j = 0; j < 3; j++) v[j] = wrap(v[j] - rot[0][k][j]);
            out.d.put(bones[k], v);
        }
    }

    private static final org.joml.Matrix3f M = new org.joml.Matrix3f();
    /** the angles of a rotation as Tabula has them (R = Rz Ry Rx) */
    static void zyx(Quaternionf q, Vector3f out) {
        q.get(M);
        out.set((float) Math.atan2(M.m12, M.m22), (float) Math.asin(Mth.clamp(-M.m02, -1f, 1f)), (float) Math.atan2(M.m01, M.m00));
    }

    private int idx(int k) { int n = times.length; return loop ? ((k % n) + n) % n : Mth.clamp(k, 0, n - 1); }
    private static void q(Quaternionf q, float rx, float ry, float rz, float[] d) { q.rotationZYX(rz + d[2], ry + d[1], rx + d[0]); }
    private static float cr(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }
    static float wrap(float a) { return (float) Math.atan2(Math.sin(a), Math.cos(a)); }

    /** the pose put onto the model (weight w: 1 = exactly the pose), for the bones that pass the filter */
    static void set(TabulaModel m, Pose p, float w, java.util.function.Predicate<String> which) {
        if (w <= 0.001f) return;
        for (var en : p.d.entrySet()) {
            if (!which.test(en.getKey())) continue;
            AdvancedModelBox b = m.getCube(en.getKey());
            if (b == null) continue;
            float[] v = en.getValue();
            b.rotateAngleX = lerpAngle(w, b.rotateAngleX, b.defaultRotationX + v[0]);
            b.rotateAngleY = lerpAngle(w, b.rotateAngleY, b.defaultRotationY + v[1]);
            b.rotateAngleZ = lerpAngle(w, b.rotateAngleZ, b.defaultRotationZ + v[2]);
        }
    }

    /** the pose added onto the model's (weight w), for the bones that pass the filter */
    static void add(TabulaModel m, Pose p, float w, java.util.function.Predicate<String> which) {
        if (w <= 0.001f) return;
        for (var en : p.d.entrySet()) {
            if (!which.test(en.getKey())) continue;
            AdvancedModelBox b = m.getCube(en.getKey());
            if (b == null) continue;
            float[] v = en.getValue();
            b.rotateAngleX += v[0] * w; b.rotateAngleY += v[1] * w; b.rotateAngleZ += v[2] * w;
        }
    }

    static float lerpAngle(float k, float a, float b) { return a + wrap(b - a) * k; }

    /** two samples mixed (k: share of the second), as a pose of its own */
    static void mix(Pose a, Pose b, float k, Pose out) {
        Map<String, float[]> d = new HashMap<>();
        Set<String> names = new LinkedHashSet<>(a.d.keySet()); names.addAll(b.d.keySet());
        for (String n : names) {
            float[] x = a.d.getOrDefault(n, ZERO), y = b.d.getOrDefault(n, ZERO);
            d.put(n, new float[]{x[0] + wrap(y[0] - x[0]) * k, x[1] + wrap(y[1] - x[1]) * k, x[2] + wrap(y[2] - x[2]) * k});
        }
        float lift = Mth.lerp(k, a.lift, b.lift);
        out.clear(); out.d.putAll(d); out.lift = lift;
    }
    static final float[] ZERO = {0, 0, 0};
}
