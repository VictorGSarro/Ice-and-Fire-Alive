package dev.iafvivo.client;

import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.util.Mth;

/**
 * Changing how it holds itself (standing, sitting, lying down to sleep, waking, taking to the air) never snaps:
 * the pose it had the moment before is kept and eased into the new one over a moment, bone by bone, whatever made
 * either pose (Ice and Fire, the procedural body, an animation).
 */
final class Blend {
    private Blend() {}
    static final String[] BONES = {"BodyUpper", "BodyLower", "Neck1", "Neck2", "Neck3", "Head", "Jaw",
            "Tail1", "Tail2", "Tail3", "Tail4", "Tail5", "Club",
            "ThighL", "ThighR", "LegL", "LegR", "FootL", "FootR",
            "ToeL1", "ToeL2", "ToeL3", "ToeR1", "ToeR2", "ToeR3", "ToeL1.1", "ToeL2.1", "ToeL3.1", "ToeR1.1", "ToeR2.1", "ToeR3.1",
            "armL1", "armL2", "armR1", "armR2", "ClawL", "ClawR", "membraneL6", "membraneR6",
            "fingerL1.1", "fingerL2.1", "fingerL3.1", "fingerL4.1", "fingerR1.1", "fingerR2.1", "fingerR3.1", "fingerR4.1"};
    static final int STAND = 0, SIT = 1, SLEEP = 2, AIR = 3, PERCH = 4, SWIM = 5;

    static final class St {
        int key = -1; float t = 1f, len = 1f; boolean have, quick;   // quick: its own animation makes the change, only the seam is eased
        final float[][] from = new float[BONES.length][6], last = new float[BONES.length][6];
    }

    /** how long the change from one way of holding itself to another takes (s); 0: no easing (its own animation does it) */
    static float length(int from, int to) {
        if (to == SLEEP) return 1.8f;                       // settling down to sleep
        if (from == SLEEP) return 1.4f;                     // getting up
        if (to == SIT) return 0.9f;
        if (from == SIT) return 0.8f;
        if (from == AIR || to == AIR) return 0.35f;          // take off and landing have their own animations: only the seams
        return 0.5f;
    }

    static void apply(TabulaModel m, St s, int key, float dt) {
        if (s.key != -1 && key != s.key && s.have) {
            for (int i = 0; i < BONES.length; i++) System.arraycopy(s.last[i], 0, s.from[i], 0, 6);   // mid-change: from where it is now
            s.len = s.quick ? 0.25f : length(s.key, key); s.t = 0f;
        }
        if (key != s.key || s.t >= s.len) s.quick = false;
        s.key = key;
        boolean easing = s.t < s.len && s.len > 0f;
        float k = 1f;
        if (easing) { s.t += dt; float x = Mth.clamp(s.t / s.len, 0f, 1f); k = x * x * (3 - 2 * x); }
        for (int i = 0; i < BONES.length; i++) {
            AdvancedModelBox b = m.getCube(BONES[i]);
            if (b == null) continue;
            if (easing && k < 1f) {
                float[] f = s.from[i];
                b.rotateAngleX = Clip.lerpAngle(k, f[0], b.rotateAngleX);
                b.rotateAngleY = Clip.lerpAngle(k, f[1], b.rotateAngleY);
                b.rotateAngleZ = Clip.lerpAngle(k, f[2], b.rotateAngleZ);
                b.rotationPointX = Mth.lerp(k, f[3], b.rotationPointX);
                b.rotationPointY = Mth.lerp(k, f[4], b.rotationPointY);
                b.rotationPointZ = Mth.lerp(k, f[5], b.rotationPointZ);
            }
            float[] l = s.last[i];
            l[0] = b.rotateAngleX; l[1] = b.rotateAngleY; l[2] = b.rotateAngleZ;
            l[3] = b.rotationPointX; l[4] = b.rotationPointY; l[5] = b.rotationPointZ;
        }
        s.have = true;
    }
}
