package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** client: how far the drawn saddle has moved from where Ice and Fire seats the rider (world blocks), per dragon */
public final class SeatCache {
    private SeatCache() {}
    private static final Map<EntityDragonBase, Vec3> SEATS = Collections.synchronizedMap(new WeakHashMap<>());
    public static void put(EntityDragonBase d, Vec3 v) { SEATS.put(d, v); }
    public static void clear(EntityDragonBase d) { SEATS.remove(d); }
    public static Vec3 get(EntityDragonBase d) { return SEATS.get(d); }
}
