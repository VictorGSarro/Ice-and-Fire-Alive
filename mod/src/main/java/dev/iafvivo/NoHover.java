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
    private static final Map<EntityDragonBase, Integer> SLOW = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /** coming in to its partner's hold: it steers itself there */
    static boolean mateInHold(EntityDragonBase d) { EntityDragonBase m = Roars.mate(d); return m != null && Grapple.partner(m) != null; }
    static boolean own(EntityDragonBase d) {
        return d.isAlive() && !d.isModelDead() && !(d.getControllingPassenger() instanceof Player) && !d.isVehicle() && !d.isPassenger()
                && !FluteDown.descending(d) && !Ground.flyingDown(d) && !Roam.arriving(d) && !mateInHold(d) && !Dance.dancing(d) && !Grapple.locked(d) && !d.isSleeping() && !d.isInWater();
    }

    /** flying along on its own it never slows to a standstill: nearly stopped, it flies on ahead (a gentle turn) */
    static void keepGoing(EntityDragonBase d) {
        Vec3 v = d.getDeltaMovement();
        double flat = Math.sqrt(v.x * v.x + v.z * v.z);
        if (!d.isFlying() || d.isHovering() || !own(d) || d.getTarget() != null || Orders.toNest(d) || Pair.FollowMate.following(d) || flat >= Num.pairar_velocidade_min || v.y < -0.05
                || Flight.groundBelow(d, 16) < Num.pairar_altura) { SLOW.remove(d); return; }
        int n = SLOW.merge(d, 5, Integer::sum);
        if (n < Num.pairar_lento_ticks) return;
        SLOW.remove(d);
        double yaw = Math.toRadians(d.getYRot() + (d.getRandom().nextFloat() - 0.5f) * 50f);
        Vec3 dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        d.flightManager.setFlightTarget(d.position().add(dir.scale(32)).add(0, (d.getRandom().nextFloat() - 0.4f) * 6, 0));
        d.setDeltaMovement(v.add(dir.scale(Num.pairar_velocidade_min)));          // already on its way: no stop at all
    }

    static void check(EntityDragonBase d) {
        keepGoing(d);
        boolean still = d.isHovering() && !d.isFlying() && own(d);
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
