package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;

/** Blinking: irregular and quick while awake, slow and heavy-lidded when tired (night or badly hurt).
 *  Stateless: each dragon has its own rhythm from its id. Replaces EntityDragonBase.isBlinking(). */
public final class Blink {
    private Blink() {}

    static int hash(int id, long k) {
        long h = id * 0x9E3779B97F4A7C15L ^ (k + 0x632BE59BD9B4E019L) * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (int) h;
    }

    public static boolean isTired(EntityDragonBase d) {
        if (d.level() == null) return false;
        long time = d.level().getDayTime() % 24000L;
        return (time > 13000 && time < 23000) || d.getHealth() < d.getMaxHealth() * 0.35f;
    }

    public static boolean isBlinking(EntityDragonBase d) {
        if (d.isSleeping() || d.isModelDead()) return false;
        boolean tired = isTired(d);
        int w = tired ? 70 : 120;                       // window: ~3.5 s tired, ~6 s awake
        long t = d.tickCount, k = t / w;
        int off = (int) (t % w), h = hash(d.getId(), k);
        int start = 5 + Math.floorMod(h, w - 30);
        int dur = tired ? 10 + Math.floorMod(h >> 8, 8) : 3 + Math.floorMod(h >> 8, 2);
        if (off >= start && off < start + dur) return true;
        // now and then a quick double blink while awake
        return !tired && (h & 0x300) == 0 && off >= start + dur + 3 && off < start + dur + 6;
    }
}
