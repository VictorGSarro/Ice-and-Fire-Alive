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

    private static final Map<EntityDragonBase, Long> AIMED = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /** the slowest it may fly on its own (blocks per tick): bigger ones cruise faster */
    static double minSpeed(EntityDragonBase d) { return Num.pairar_velocidade_min + Num.pairar_velocidade_por_tamanho * Stride.size(d); }

    /**
     * Flying along on its own it never slows to a crawl (Ice and Fire slows right down as it nears where it flies to,
     * and drifts there for a long time). Measured from how far it really moved: slower than its cruise for a moment,
     * it is given somewhere far on ahead (round its quarry, in a fight), a little higher or lower, and eased back up
     * to speed. Taking off, coming down, the dance, a hold and following its partner steer themselves.
     */
    static void keepGoing(EntityDragonBase d) {
        if (!(d.isFlying() || d.isHovering()) || !own(d) || Orders.toNest(d) || Pair.FollowMate.following(d)) { SLOW.remove(d); return; }
        double dx = d.getX() - d.xo, dz = d.getZ() - d.zo, vy = d.getY() - d.yo, sp = Math.sqrt(dx * dx + dz * dz), min = minSpeed(d);
        if (sp >= min || vy < -0.15 || vy > 0.3 || Flight.groundBelow(d, 16) < Num.pairar_altura) { SLOW.remove(d); return; }
        int n = SLOW.merge(d, 1, Integer::sum);
        if (n < Num.pairar_lento_ticks) return;
        long now = d.level().getGameTime();
        Long last = AIMED.get(d);
        Vec3 dir;
        var t = d.getTarget();
        if (last == null || now - last > 30) {
            AIMED.put(d, now);
            var rnd = d.getRandom();
            Vec3 to;
            if (t != null) {                                                    // in a fight: on round it, never hanging in front of it
                Vec3 rel = new Vec3(d.getX() - t.getX(), 0, d.getZ() - t.getZ());
                double r = Math.max(12 + d.getBbWidth(), rel.length());
                double a = Math.atan2(rel.z, rel.x) + Math.toRadians(40) * (d.getId() % 2 == 0 ? 1 : -1);
                to = new Vec3(t.getX() + Math.cos(a) * r, Math.max(d.getY(), t.getY() + 6), t.getZ() + Math.sin(a) * r);
            } else {
                double yaw = sp > 0.05 ? Math.atan2(-dx, dz) : Math.toRadians(d.getYRot());
                yaw += Math.toRadians((rnd.nextFloat() - 0.5f) * 50f);
                double far = 64 + 8 * Stride.size(d);
                to = d.position().add(-Math.sin(yaw) * far, 0, Math.cos(yaw) * far);
                double y = d.getY() + (rnd.nextFloat() - 0.45f) * 14;            // a little higher or lower: never flat for long
                int ground = d.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, net.minecraft.util.Mth.floor(to.x), net.minecraft.util.Mth.floor(to.z));
                to = new Vec3(to.x, Math.max(y, ground + Num.pairar_altura + 10), to.z);
            }
            if (d.isHovering() && !d.isFlying()) { d.setHovering(false); d.setFlying(true); }
            d.flightManager.setFlightTarget(to);
        }
        // eased back up to its cruise along where it is going (no jolt)
        Vec3 v = d.getDeltaMovement();
        double fy = Math.toRadians(d.getYRot());
        dir = sp > 0.05 ? new Vec3(dx / sp, 0, dz / sp) : new Vec3(-Math.sin(fy), 0, Math.cos(fy));
        d.setDeltaMovement(v.add(dir.scale((min - sp) * 0.25)));
    }

    static void check(EntityDragonBase d) {
        keepGoing(d);
        boolean still = d.isHovering() && own(d);                       // hanging in the air (with or without the flying flag)
        if (!still) { STILL.remove(d); return; }
        Vec3 v = d.getDeltaMovement();
        if (v.y < -0.04 || v.y > 0.3 || Flight.groundBelow(d, 16) < Num.pairar_altura) { STILL.remove(d); return; }   // coming down, going up, or low: landing / taking off
        int n = STILL.merge(d, 1, Integer::sum);
        if (n < Num.pairar_maximo) return;
        STILL.remove(d);
        d.setHovering(false);
        d.setFlying(true);
        double yaw = Math.toRadians(d.getYRot());
        double far = 64 + 8 * Stride.size(d);
        Vec3 ahead = d.position().add(-Math.sin(yaw) * far, (d.getRandom().nextFloat() - 0.4f) * 8, Math.cos(yaw) * far);
        d.flightManager.setFlightTarget(ahead);
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide) return;
            Safe.run("NoHover.tick", () -> check(d));
        }
    }
}
