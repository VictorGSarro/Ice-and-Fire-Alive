package dev.iafvivo.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** players found by a far roar: outlined on this screen only, for a while */
public final class Outline {
    private Outline() {}
    static final Map<Integer, Long> UNTIL = new ConcurrentHashMap<>();

    public static void show(List<Integer> ids, int ticks) {
        var lvl = Minecraft.getInstance().level;
        if (lvl == null) return;
        long until = lvl.getGameTime() + ticks;
        for (int id : ids) UNTIL.put(id, until);
    }
    public static boolean glows(Entity e) {
        Long t = UNTIL.get(e.getId());
        if (t == null) return false;
        if (t < e.level().getGameTime()) { UNTIL.remove(e.getId()); return false; }
        return true;
    }
}
