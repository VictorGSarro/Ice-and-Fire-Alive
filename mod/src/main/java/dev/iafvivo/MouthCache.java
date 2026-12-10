package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Where each dragon's mouth was last drawn (client), so the flame particles leave from the model's real mouth. */
public final class MouthCache {
    private MouthCache() {}
    private record Spot(Vec3 pos, long time) {}
    private static final Map<EntityDragonBase, Spot> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());

    public static void put(EntityDragonBase d, Vec3 pos) { SPOTS.put(d, new Spot(pos, d.level().getGameTime())); }

    /** the drawn mouth if it is fresh (drawn within the last 2 ticks), else null */
    public static Vec3 get(EntityDragonBase d) {
        Spot s = SPOTS.get(d);
        return s != null && d.level().getGameTime() - s.time() <= 2 ? s.pos() : null;
    }
}
