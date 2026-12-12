package dev.iafvivo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hurt only by a real blow, never by touching. Every part of a boss's body (Body's boxes, as posed this tick) has a
 * speed, measured from where it was the tick before; a part that touches you hurts only if it comes at you faster than
 * a threshold (its own motion and yours together), and once: someone already touching it is pressed, not hit, until
 * they come apart and it comes at them again.
 *
 * Each region of the body (head, trunk, belly, shoulders, arms, hands, legs, feet) has its own size for the blows it
 * lands, in the config (hitbox_*), without touching the model.
 */
public final class Impact {
    private Impact() {}

    static final class Track { long at = -1; Vec3[] c, v; }
    private static final Map<Entity, Track> T = Collections.synchronizedMap(new WeakHashMap<>());
    /** who it touched when (per boss): someone still touching it is not hit again */
    private static final Map<Entity, Map<String, long[]>> TOUCH = Collections.synchronizedMap(new WeakHashMap<>());

    /** this tick's boxes, and each one's speed (blocks a second); v is null when it cannot be measured yet */
    public static Vec3[] speeds(LivingEntity b, List<Body.Box> bx) {
        long now = b.level().getGameTime();
        Track t = T.computeIfAbsent(b, k -> new Track());
        if (t.at == now) return t.v;
        Vec3[] c = new Vec3[bx.size()];
        for (int i = 0; i < c.length; i++) c[i] = bx.get(i).c;
        Vec3[] v = null;
        if (t.c != null && t.at == now - 1 && t.c.length == c.length) {
            v = new Vec3[c.length];
            for (int i = 0; i < c.length; i++) v[i] = c[i].subtract(t.c[i]).scale(20);
        }
        t.at = now; t.c = c; t.v = v;
        return v;
    }

    /** the region of the body a part belongs to (cyclops: by bone; dragon: by part) */
    public static String region(String part) {
        if (part == null) return "tronco";
        String p = part.contains("#") ? part.substring(0, part.indexOf('#')) : part;
        if (p.startsWith("Head") || p.equals("Jaw") || p.startsWith("Eye") || p.startsWith("Horn") || p.endsWith("ear") || p.contains("Teeth") || p.equals("cabeca")) return "cabeca";
        if (p.equals("Belly")) return "barriga";
        if (p.equals("rightarm") || p.equals("leftarm")) return "bracos";
        if (p.equals("rightarm2") || p.equals("leftarm2")) return "maos";
        if (p.equals("rightleg") || p.equals("leftleg") || p.equals("perna")) return "pernas";
        if (p.equals("rightleg2") || p.equals("leftleg2")) return "pes";
        if (p.equals("Chest")) return "ombros";
        if (p.equals("asa")) return "asas";
        if (p.equals("cauda")) return "cauda";
        if (p.equals("pescoco")) return "pescoco";
        return "tronco";
    }
    /** how much bigger (or smaller) a region's blows are than the model's part */
    public static double size(String region) {
        return switch (region) {
            case "cabeca" -> Num.hitbox_cabeca; case "barriga" -> Num.hitbox_barriga; case "bracos" -> Num.hitbox_bracos;
            case "maos" -> Num.hitbox_maos; case "pernas" -> Num.hitbox_pernas; case "pes" -> Num.hitbox_pes;
            case "ombros" -> Num.hitbox_ombros; case "asas" -> Num.hitbox_asas; case "cauda" -> Num.hitbox_cauda;
            default -> Num.hitbox_tronco;
        };
    }
    /** a part grown (or shrunk) to its region's size for the blows it lands */
    public static Body.Box sized(Body.Box b) {
        double k = size(region(b.part));
        if (Math.abs(k - 1) < 1e-3) return b;
        return b.scaled(k);
    }

    /**
     * Whether part i of the boss lands a blow on t now: it touches them (at its region's size) and comes at them fast
     * enough, and they were not already touching it a moment ago. Touching slowly, they are only pushed out of its way.
     * Returns the blow's strength (1 at the threshold, more the faster it comes, at most 1.5), or 0 for no blow.
     */
    public static float lands(LivingEntity boss, List<Body.Box> bx, Vec3[] v, int i, LivingEntity t) { return lands(boss, bx, v, i, t, 1.0); }
    /** the same, the striking part made `more` times bigger (a blow that reaches further) */
    public static float lands(LivingEntity boss, List<Body.Box> bx, Vec3[] v, int i, LivingEntity t, double more) {
        Body.Box b = sized(bx.get(i));
        if (Math.abs(more - 1) > 1e-3) b = b.scaled(more);
        AABB ab = t.getBoundingBox().inflate(0.05);
        if (!b.touches(ab)) return 0f;
        long now = boss.level().getGameTime();
        Map<String, long[]> touch = TOUCH.computeIfAbsent(boss, k -> new HashMap<>());
        String key = t.getId() + ":" + region(b.part);
        long[] was = touch.get(key);
        boolean stillTouching = was != null && was[0] < now && now - was[0] <= Math.max(1, Num.impacto_separar);
        touch.put(key, new long[]{now});
        if (now % 100 == 0) touch.values().removeIf(x -> now - x[0] > 100);
        Vec3 to = ab.getCenter().subtract(b.c);
        Vec3 dir = to.lengthSqr() < 1e-6 ? new Vec3(0, -1, 0) : to.normalize();
        double speed;
        if (v == null || i >= v.length) speed = Num.impacto_vel_min;            // not measured yet: the clip says it is the blow
        else speed = v[i].subtract(t.getDeltaMovement().scale(20)).dot(dir);
        if (speed < Num.impacto_vel_min || stillTouching) {
            press(t, dir);
            return 0f;
        }
        return (float) Math.min(1.5, 0.75 + 0.25 * speed / Math.max(0.1, Num.impacto_vel_min));
    }

    /** pressed against it, not hit: eased out of the way */
    static void press(LivingEntity t, Vec3 dir) {
        Vec3 h = new Vec3(dir.x, 0, dir.z);
        if (h.lengthSqr() < 1e-4) return;
        h = h.normalize().scale(0.06);
        t.push(h.x, 0, h.z);
        t.hurtMarked = true;
    }
}
