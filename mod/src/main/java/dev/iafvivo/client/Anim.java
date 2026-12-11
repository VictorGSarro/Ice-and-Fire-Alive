package dev.iafvivo.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.Mth;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * An editor animation (iafvivo-anim-1) for any model that is not a dragon: the player, a monster's rig.
 * Each bone's change on its rest pose (degrees, the model's own axes) and the lift of the body; played the way the
 * editor plays it: a smooth curve through the keys, or eased from key to key. The bone "root" turns the whole body.
 */
public final class Anim {
    public final String name;
    public final boolean loop, smooth;
    public final float length;
    final float[] times, lifts;
    final String[] bones;
    final float[][][] rot;            // [frame][bone] {x, y, z} rad

    private Anim(String name, JsonObject o) {
        this.name = name;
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
                if (!b.has(bones[k])) { if (i > 0) rot[i][k] = rot[i - 1][k].clone(); continue; }
                var a = b.getAsJsonArray(bones[k]);
                for (int c = 0; c < 3; c++) rot[i][k][c] = a.get(c).getAsFloat() * Mth.DEG_TO_RAD;
            }
        }
        length = o.has("length") ? o.get("length").getAsFloat() : times[n - 1];
    }

    private static final Map<String, Anim> CACHE = new HashMap<>();
    /** the animation of that name in assets/iafvivo/anims (null when missing) */
    public static Anim get(String name) {
        if (name == null || name.isEmpty()) return null;
        return CACHE.computeIfAbsent(name, n -> {
            try (var in = Anim.class.getResourceAsStream("/assets/iafvivo/anims/" + n + ".json")) {
                if (in == null) return null;
                return new Anim(n, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (Exception e) {
                return null;
            }
        });
    }

    /** a sampled pose: each bone's change (rad) and the lift (units) */
    public static final class Pose {
        public final Map<String, float[]> d = new HashMap<>();
        public float lift;
        public void clear() { d.clear(); lift = 0f; }
    }

    /** the pose at time t (s) */
    public void sample(float t, Pose out) {
        out.clear();
        int n = times.length;
        if (loop && length > 0) t = ((t % length) + length) % length;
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
        for (int k = 0; k < bones.length; k++) {
            float[] v = new float[3];
            for (int j = 0; j < 3; j++)
                v[j] = curve ? cr(rot[a][k][j], rot[b][k][j], rot[c][k][j], rot[e][k][j], s) : Mth.lerp(se, rot[b][k][j], rot[c][k][j]);
            out.d.put(bones[k], v);
        }
    }

    private int idx(int k) { int n = times.length; return loop ? ((k % n) + n) % n : Mth.clamp(k, 0, n - 1); }
    private static float cr(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }
}
