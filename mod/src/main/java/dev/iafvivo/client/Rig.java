package dev.iafvivo.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A monster's model as Blockbench made it (assets/iafvivo/rigs/NAME.json, made by tools/rig/bbmodel_para_rig.py):
 * its bones (groups) with their pivots and rotations and its cubes (box UV), built into Minecraft's own model parts.
 * Any new monster is a new file, no new code: the animations (iafvivo-anim-1) name its bones.
 * A cube that was turned on its own becomes a child part of its bone, the way Blockbench exports it.
 */
public final class Rig {
    public final ModelPart root;
    /** every bone by its name (the names in Blockbench, which the animations use) */
    public final Map<String, ModelPart> bones = new LinkedHashMap<>();
    /** each bone's rest: {x, y, z offset, x, y, z rotation (rad)} */
    final Map<String, float[]> rest = new HashMap<>();
    /** the lowest and highest point of the model at rest (Blockbench units, y up) */
    public final float ground, top;
    public final String firstBone;

    private Rig(JsonObject o) {
        JsonArray tex = o.getAsJsonArray("texture");
        ground = o.has("ground") ? o.get("ground").getAsFloat() : 0f;
        top = o.has("top") ? o.get("top").getAsFloat() : 32f;
        Map<String, JsonObject> bone = new LinkedHashMap<>();
        for (var b : o.getAsJsonArray("bones")) bone.put(b.getAsJsonObject().get("name").getAsString(), b.getAsJsonObject());
        Map<String, List<JsonObject>> cubes = new HashMap<>();
        for (var c : o.getAsJsonArray("cubes")) cubes.computeIfAbsent(c.getAsJsonObject().get("bone").getAsString(), k -> new ArrayList<>()).add(c.getAsJsonObject());

        MeshDefinition mesh = new MeshDefinition();
        Map<String, PartDefinition> defs = new HashMap<>();
        String first = null;
        for (var en : bone.entrySet()) {
            JsonObject b = en.getValue();
            String name = en.getKey();
            if (first == null) first = name;
            float[] p = v(b, "pivot"), r = v(b, "rot");
            String parent = b.has("parent") && !b.get("parent").isJsonNull() ? b.get("parent").getAsString() : null;
            PartDefinition up = parent != null && defs.containsKey(parent) ? defs.get(parent) : mesh.getRoot();
            float[] pp = parent != null && bone.containsKey(parent) ? v(bone.get(parent), "pivot") : null;
            float ox = pp == null ? -p[0] : -(p[0] - pp[0]), oy = pp == null ? 24f - p[1] : -(p[1] - pp[1]), oz = pp == null ? p[2] : p[2] - pp[2];
            CubeListBuilder cl = CubeListBuilder.create();
            List<JsonObject> own = cubes.getOrDefault(name, List.of());
            List<JsonObject> turned = new ArrayList<>();
            for (JsonObject c : own) {
                if (c.has("rot")) { turned.add(c); continue; }
                box(cl, c, p);
            }
            PartDefinition def = up.addOrReplaceChild(name, cl, PartPose.offsetAndRotation(ox, oy, oz,
                    -r[0] * Mth.DEG_TO_RAD, -r[1] * Mth.DEG_TO_RAD, r[2] * Mth.DEG_TO_RAD));
            int k = 0;
            for (JsonObject c : turned) {
                float[] co = v(c, "origin"), cr = v(c, "rot");
                CubeListBuilder one = CubeListBuilder.create();
                box(one, c, co);
                def.addOrReplaceChild("#" + (k++), one, PartPose.offsetAndRotation(-(co[0] - p[0]), -(co[1] - p[1]), co[2] - p[2],
                        -cr[0] * Mth.DEG_TO_RAD, -cr[1] * Mth.DEG_TO_RAD, cr[2] * Mth.DEG_TO_RAD));
            }
            defs.put(name, def);
        }
        firstBone = first;
        root = LayerDefinition.create(mesh, tex.get(0).getAsInt(), tex.get(1).getAsInt()).bakeRoot();
        collect(root, bone);
    }

    /** each bone found by its path from the root (the parts nest as the bones do) */
    private void collect(ModelPart top, Map<String, JsonObject> names) {
        for (String n : names.keySet()) {
            List<String> path = new ArrayList<>();
            String at = n;
            while (at != null && names.containsKey(at) && path.size() < 64) {
                path.add(0, at);
                JsonObject b = names.get(at);
                at = b.has("parent") && !b.get("parent").isJsonNull() ? b.get("parent").getAsString() : null;
            }
            ModelPart p = top;
            for (String s : path) { if (!p.hasChild(s)) { p = null; break; } p = p.getChild(s); }
            if (p != null) {
                bones.put(n, p);
                rest.put(n, new float[]{p.x, p.y, p.z, p.xRot, p.yRot, p.zRot});
            }
        }
    }

    /** a box in its part: Blockbench from/to (absolute) seen from the part's pivot o */
    private static void box(CubeListBuilder cl, JsonObject c, float[] o) {
        float[] f = v(c, "from"), t = v(c, "to"), uv = v(c, "uv");
        float inf = c.has("inflate") ? c.get("inflate").getAsFloat() : 0f;
        boolean mir = c.has("mirror") && c.get("mirror").getAsBoolean();
        cl.texOffs((int) uv[0], (int) uv[1]).mirror(mir)
                .addBox(o[0] - t[0], o[1] - t[1], f[2] - o[2], t[0] - f[0], t[1] - f[1], t[2] - f[2], new CubeDeformation(inf));
    }

    private static float[] v(JsonObject o, String k) {
        if (!o.has(k)) return new float[]{0, 0, 0};
        JsonArray a = o.getAsJsonArray(k);
        float[] r = new float[a.size()];
        for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsFloat();
        return r;
    }

    /** back to the rest pose (before each frame is posed) */
    public void reset() {
        for (var e : bones.entrySet()) {
            float[] r = rest.get(e.getKey());
            ModelPart p = e.getValue();
            p.x = r[0]; p.y = r[1]; p.z = r[2]; p.xRot = r[3]; p.yRot = r[4]; p.zRot = r[5];
            p.visible = true; p.skipDraw = false;
            p.xScale = 1f; p.yScale = 1f; p.zScale = 1f;
        }
    }

    public float[] rest(String bone) { return rest.get(bone); }

    private static final Map<String, Rig> CACHE = new HashMap<>();
    /** the rig of that name (null when there is no such file or it can't be read) */
    public static Rig get(String name) {
        return CACHE.computeIfAbsent(name, n -> {
            try (var in = Rig.class.getResourceAsStream("/assets/iafvivo/rigs/" + n + ".json")) {
                if (in == null) return null;
                return new Rig(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (Exception ex) {
                org.slf4j.LoggerFactory.getLogger("iafvivo").warn("[IaF Vivo] rig {} could not be read", n, ex);
                return null;
            }
        });
    }
}
