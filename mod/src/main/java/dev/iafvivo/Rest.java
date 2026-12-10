package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Badly hurt (under a third of its health), left alone a while and on the ground, a dragon lies down and sleeps it
 * off: it heals in its sleep, hearts rising from it, and wakes once it is nearly whole (or when it is hurt, mounted
 * or has something to fight).
 */
public final class Rest {
    private Rest() {}

    private static final Map<EntityDragonBase, Boolean> RESTING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    public static boolean resting(EntityDragonBase d) { return RESTING.containsKey(d); }

    static boolean calmish(EntityDragonBase d) {
        return !d.isVehicle() && d.getTarget() == null && !Grapple.locked(d) && d.tickCount - d.getLastHurtByMobTimestamp() > 200 && !Goals.Flee.fleeing(d);
    }
    static net.minecraft.core.BlockPos home(EntityDragonBase d) {
        if (d.isTame()) return d.hasHomePosition && d.homePos != null && d.homePos.getDimension().equals(d.level().dimension().location().toString()) ? d.homePos.getPosition() : null;
        return d.hasRestriction() ? d.getRestrictCenter() : null;
    }
    static boolean nearHome(EntityDragonBase d) {
        var h = home(d);
        return h == null || d.blockPosition().closerThan(h, 12 + d.getBbWidth());
    }
    static void goHome(EntityDragonBase d) {
        var h = home(d);
        if (h == null) return;
        if (d.isTame()) { if (!Orders.toNest(d)) { d.setCommand(0); Orders.setToNest(d, true); } return; }   // the nest goal takes it there
        var c = net.minecraft.world.phys.Vec3.atBottomCenterOf(h);
        if (c.distanceTo(d.position()) > 40 && (Goals.air(d) || d.isAllowedToTriggerFlight())) Goals.flyTo(d, c.add(0, 12, 0));
        else if (Goals.air(d) && d.position().y - c.y > 4) Goals.flyTo(d, c.add(0, 1.5, 0));
        else { if (Goals.air(d)) Goals.land(d); if (d.getNavigation().isDone()) d.getNavigation().moveTo(c.x, c.y, c.z, 1.0); }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Rest.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || !(d.level() instanceof ServerLevel sl) || d.tickCount % 20 != 13) return;
            if (!d.isAlive() || d.isModelDead()) { RESTING.remove(d); return; }
            float hp = d.getHealth() / d.getMaxHealth();
            boolean calm = !d.isVehicle() && d.getTarget() == null && d.onGround() && !d.isInWater() && !d.isFlying() && !d.isHovering()
                    && !Grapple.locked(d) && d.tickCount - d.getLastHurtByMobTimestamp() > 200 && !Goals.Flee.fleeing(d);
            if (!resting(d)) {
                // hurt and left alone: home first (its nest, or its roost), then lie down there
                if (hp < 0.34f && calmish(d) && !Acts.locked(d) && !nearHome(d)) { goHome(d); return; }
                if (hp < 0.34f && calm && !Acts.locked(d)) {
                    RESTING.put(d, true);
                    d.getNavigation().stop();
                    d.setInSittingPose(true);        // Ice and Fire: its sleep
                }
                return;
            }
            if (!calm || hp >= 0.95f) {                // healed (or disturbed): up again
                RESTING.remove(d);
                if (d.isSleeping()) d.setInSittingPose(false);
                return;
            }
            if (!d.isSleeping()) d.setInSittingPose(true);
            d.heal(d.getMaxHealth() * 0.004f);
            if (d.tickCount % 40 == 13) {
                Vec3 at = d.position().add(Vec3.directionFromRotation(0, d.yBodyRot).scale(d.getBbWidth() * 0.3)).add(0, d.getBbHeight() * 0.6, 0);
                sl.sendParticles(ParticleTypes.HEART, at.x, at.y, at.z, 2, d.getBbWidth() * 0.25, 0.2, d.getBbWidth() * 0.25, 0.01);
            }
        }
    }
}
