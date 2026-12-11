package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Dragons never stand still in the air on their own: only the player makes them hover (riding, the flute).
 * One that holds still up high for a moment flies on instead, ahead of where it was facing.
 * Coming down (landing) and taking off are left alone.
 */
public final class NoHover {
    private NoHover() {}
    private static final Map<EntityDragonBase, Integer> STILL = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    static void check(EntityDragonBase d) {
        boolean still = d.isHovering() && !d.isFlying() && d.isAlive() && !d.isModelDead()
                && !(d.getControllingPassenger() instanceof Player) && !d.isVehicle() && !d.isPassenger()
                && !FluteDown.descending(d) && !Ground.flyingDown(d) && !Dance.dancing(d) && !Grapple.locked(d) && !d.isSleeping() && !d.isInWater();
        if (!still) { STILL.remove(d); return; }
        Vec3 v = d.getDeltaMovement();
        if (v.y < -0.04 || Flight.groundBelow(d, 16) < Num.pairar_altura) { STILL.remove(d); return; }   // coming down, or low: landing / taking off
        int n = STILL.merge(d, 5, Integer::sum);
        if (n < Num.pairar_maximo) return;
        STILL.remove(d);
        d.setHovering(false);
        d.setFlying(true);
        double yaw = Math.toRadians(d.getYRot());
        Vec3 ahead = d.position().add(-Math.sin(yaw) * 24, 0, Math.cos(yaw) * 24);
        d.flightManager.setFlightTarget(ahead);
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || d.tickCount % 5 != 0) return;
            Safe.run("NoHover.tick", () -> check(d));
        }
    }
}
