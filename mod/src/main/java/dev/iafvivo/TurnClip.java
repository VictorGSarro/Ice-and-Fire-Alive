package dev.iafvivo;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.Mth;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A standing turn, made from an animation (assets/iafvivo/anims): how the heading comes round over time, a small lean
 * of the body, and the neck's own motion (offsets on its joints, degrees). Clips turn left; a right turn mirrors them.
 * Everything that stands on the ground (steps, where the wing-hands hold, the tail) stays procedural.
 */
public final class TurnClip {
    public final float step, length, angle;
    final float[] yaw, pitch, roll, lift;
    /** when the feet are off the ground (seconds), or null for a turn on the feet */
    public final float[] air;
    public final Map<String, float[][]> bones = new LinkedHashMap<>();

    private TurnClip(JsonObject o) {
        step = o.get("step").getAsFloat(); length = o.get("length").getAsFloat(); angle = o.get("angle").getAsFloat();
        yaw = floats(o.getAsJsonArray("yaw")); pitch = floats(o.getAsJsonArray("pitch")); roll = floats(o.getAsJsonArray("roll"));
        lift = o.has("lift") ? floats(o.getAsJsonArray("lift")) : null;
        air = o.has("air") ? floats(o.getAsJsonArray("air")) : null;
        for (var e : o.getAsJsonObject("bones").entrySet()) {
            JsonArray rows = e.getValue().getAsJsonArray();
            float[][] v = new float[rows.size()][];
            for (int i = 0; i < v.length; i++) v[i] = floats(rows.get(i).getAsJsonArray());
            bones.put(e.getKey(), v);
        }
    }

    static float[] floats(JsonArray a) {
        float[] f = new float[a.size()];
        for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
        return f;
    }

    static TurnClip load(String name) {
        try (var in = TurnClip.class.getResourceAsStream("/assets/iafvivo/anims/" + name + ".json")) {
            if (in == null) return null;
            return new TurnClip(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception e) {
            return null;
        }
    }

    public static final TurnClip TURN_90 = load("giro_90"), TURN_180 = load("giro_180");

    private float sample(float[] a, float t) {
        float f = Mth.clamp(t / step, 0f, a.length - 1f);
        int i = Math.min(a.length - 2, (int) f);
        return Mth.lerp(f - i, a[i], a[i + 1]);
    }

    /** how far round the turn is at time t (0 at the start, 1 at the end) */
    public float progress(float t) { return sample(yaw, t) / angle; }
    public float pitch(float t) { return sample(pitch, t); }
    public float roll(float t) { return sample(roll, t); }
    /** height of the body (model units, + = up) */
    public float lift(float t) { return lift == null ? 0f : sample(lift, t); }

    /** a joint's offset (degrees x, y, z) at time t */
    public float[] bone(String name, float t) {
        float[][] v = bones.get(name);
        if (v == null) return null;
        float f = Mth.clamp(t / step, 0f, v.length - 1f);
        int i = Math.min(v.length - 2, (int) f);
        float k = f - i;
        return new float[]{Mth.lerp(k, v[i][0], v[i + 1][0]), Mth.lerp(k, v[i][1], v[i + 1][1]), Mth.lerp(k, v[i][2], v[i + 1][2])};
    }
}
