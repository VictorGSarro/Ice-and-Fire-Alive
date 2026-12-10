package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * A hatchling riding on its owner (Ice and Fire seats it on the shoulder): it is carried, so as the owner walks it
 * must not turn its body toward where it is carried (it faces as the owner does) nor play a walk with its legs.
 */
@EventBusSubscriber(modid = IafVivo.MODID)
public final class Perch {
    private Perch() {}

    public static boolean perched(EntityDragonBase d) {
        Entity v = d.getVehicle();
        return v != null && !(v instanceof EntityDragonBase);
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Perch.tick", () -> tick$(e)); }
    static void tick$(EntityTickEvent.Post e) {
        if (!(e.getEntity() instanceof EntityDragonBase d) || !perched(d)) return;
        if (d.getVehicle() instanceof LivingEntity o) {
            d.yBodyRot = o.yBodyRot; d.yBodyRotO = o.yBodyRotO;
        }
        d.walkAnimation.setSpeed(0f);
    }
}
