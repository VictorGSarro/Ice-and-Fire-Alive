package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

/**
 * A dragon on its own feet, steered as a big animal instead of a Minecraft mob: it looks where it is going (the head
 * leads), turns at a pace its size allows (big ones slowly), turns round on the spot first when the way lies behind
 * it, then walks; it follows the path by a point some way ahead (further for bigger dragons) instead of block by
 * block, so it walks smooth curves and never stops every two steps to turn. Slower than Minecraft's walk. Where its
 * wandering ends it often puts its head down and sniffs about.
 */
public final class Steer {
    private Steer() {}

    /** 0: not ours (Ice and Fire's helper goes on); 1: steered; 2: arrived */
    public static int tick(EntityDragonBase d, double wx, double wy, double wz, double speedMod) {
        if (d.level().isClientSide || d.getControllingPassenger() != null || !Stride.onFeet(d) || d.isInWater() || Grapple.locked(d)) return 0;
        float w = d.getBbWidth(), size = Stride.size(d);
        double aimX = wx, aimZ = wz;
        Path p = d.getNavigation().getPath();
        boolean last = true;
        if (p != null && !p.isDone()) {
            // nodes it is already at (within its body) are done with
            int i = p.getNextNodeIndex();
            double reach = Math.max(1.0, w * 0.55);
            while (i < p.getNodeCount() - 1 && flat(d, p.getNode(i)) < reach) i++;
            if (i != p.getNextNodeIndex()) p.setNextNodeIndex(i);
            // the point it heads for: the first node at least a body's length on
            double look = Math.max(2.0, w * 0.9);
            Node aim = p.getNode(i);
            for (int j = i; j < p.getNodeCount(); j++) { aim = p.getNode(j); if (flat(d, aim) >= look) break; }
            aimX = aim.x + 0.5; aimZ = aim.z + 0.5;
            last = i >= p.getNodeCount() - 1;
        }
        double dx = aimX - d.getX(), dz = aimZ - d.getZ(), dist = Math.sqrt(dx * dx + dz * dz);
        if (last && dist < Math.max(0.6, w * 0.35)) { d.setSpeed(0f); d.setZza(0f); d.getNavigation().stop(); arrived(d); return 2; }
        float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        float diff = Mth.wrapDegrees(want - d.getYRot());
        boolean hunting = d.getTarget() != null && d.getTarget().isAlive();
        float maxTurn = Mth.clamp(9f / (0.6f + 0.35f * size), 2f, 9f) * (hunting ? 1.6f : 1f);   // deg per tick: big dragons turn slowly
        float yaw = d.getYRot() + Mth.clamp(diff, -maxTurn, maxTurn);
        d.setYRot(yaw); d.yBodyRot = yaw;
        d.yHeadRot = yaw + Mth.clamp(diff, -50f, 50f);                          // eyes on where it is going
        float a = Math.abs(diff);
        double k = a > (hunting ? 120 : 75) ? 0 : a > 35 ? (hunting ? 0.7 : 0.45) : 1.0;   // facing away: turn round first, then go
        if (last) k *= Mth.clamp(dist / (w * 1.5 + 1), 0.35, 1.0);              // easing off near the end
        double base = speedMod * d.getAttributeValue(Attributes.MOVEMENT_SPEED) * (hunting ? 1.6 : 0.75);   // after prey: fast enough to catch it
        d.setSpeed((float) (base * k));
        return 1;
    }

    static double flat(EntityDragonBase d, Node n) {
        double x = n.x + 0.5 - d.getX(), z = n.z + 0.5 - d.getZ();
        return Math.sqrt(x * x + z * z);
    }

    /** wandering about with nothing better to do: at the end of the way, nose down to the ground for a sniff */
    /** a kill on the ground: now and then it noses the prey before anything else */
    @net.neoforged.fml.common.EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @net.neoforged.bus.api.SubscribeEvent
        public static void kill(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
            if (e.getSource().getEntity() instanceof EntityDragonBase d && !d.level().isClientSide && d.onGround() && !d.isVehicle()
                    && !(e.getEntity() instanceof net.minecraft.world.entity.player.Player) && d.getRandom().nextFloat() < 0.5f)
                Acts.play(d, Acts.SNIFF, 2f, 200);
        }
    }

    static void arrived(EntityDragonBase d) {
        if (d.getCommand() == 0 && d.getTarget() == null && !Orders.toNest(d) && !Goals.Flee.fleeing(d) && !Acts.asking(d)
                && !Pair.FollowMate.following(d) && !Pair.nuzzling(d)                 // keeping with its partner, or going to bump heads: no stop to sniff
                && d.getRandom().nextFloat() < 0.6f) {
            // something close by worth a sniff (an animal, an item, a person): go over to it; else the ground
            net.minecraft.world.entity.Entity best = null; double bd = 12 * 12;
            for (var e : d.level().getEntities(d, d.getBoundingBox().inflate(12),
                    x -> (x instanceof net.minecraft.world.entity.animal.Animal || x instanceof net.minecraft.world.entity.item.ItemEntity
                          || x instanceof net.minecraft.world.entity.player.Player) && x.isAlive() && !(x instanceof EntityDragonBase))) {
                double dd = e.distanceToSqr(d);
                if (dd < bd && d.hasLineOfSight(e)) { bd = dd; best = e; }
            }
            if (best != null && d.getRandom().nextFloat() < 0.6f) Goals.Sniff.at(d, best);
            else Acts.play(d, Acts.SNIFF, 2.5f, 120);
        }
    }
}
