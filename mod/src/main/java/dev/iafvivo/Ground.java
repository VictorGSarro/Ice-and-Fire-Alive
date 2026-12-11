package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Where it walks on its own: flat, open ground. A path through somewhere it doesn't fit (it would have to break its
 * way through) or up and down steep ground is given up for an open, level spot near where it was going. Stuck, or
 * walking off a drop, it opens its wings and flies down instead of falling.
 */
public final class Ground {
    private Ground() {}
    private static final Map<EntityDragonBase, BlockPos> CHECKED = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Long> DOWN = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // flying down off a drop, until
    static boolean flyingDown(EntityDragonBase d) { Long t = DOWN.get(d); return t != null && t > d.level().getGameTime(); }
    private static final Map<EntityDragonBase, double[]> STILL = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // x, z, ticks not getting anywhere

    static boolean onItsOwn(EntityDragonBase d) {
        return d.isAlive() && !d.isModelDead() && !d.isVehicle() && !d.isPassenger() && !(d.getControllingPassenger() instanceof Player)
                && !d.isSleeping() && !d.isInWater() && !Grapple.locked(d) && !Dance.dancing(d) && !Pair.walking(d) && !Pair.bedded(d)
                && !(d.isTame() && d.getCommand() == 1) && !Posture.changing(d);
    }

    /** room for its body standing at p, on ground no steeper than allowed, and not shut in (thick trees, bushes, a narrow gap) */
    static boolean fits(EntityDragonBase d, BlockPos p) {
        var lvl = d.level();
        double r = Math.max(0.5, d.getBbWidth() * 0.4);
        int h = Mth.ceil(Math.min(d.getBbHeight(), 12));
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        int[][] at = {{0, 0}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int[] a : at) {
            int x = Mth.floor(p.getX() + 0.5 + a[0] * r), z = Mth.floor(p.getZ() + 0.5 + a[1] * r);
            int g = lvl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            lo = Math.min(lo, g); hi = Math.max(hi, g);
            if (!Water.ok(d) && Water.wet(d, x, z)) return false;   // fire and lightning dragons keep out of water
            for (int y = 0; y < h; y++) {                       // nothing over its back there (a cave roof, branches, a wall)
                BlockPos q = new BlockPos(x, p.getY() + y, z);
                if (!lvl.getBlockState(q).getCollisionShape(lvl, q).isEmpty()) return false;
            }
        }
        if (hi - lo > Num.caminho_desnivel) return false;
        // around it, a ring a little wider than its body: trunks, leaves and thick bushes there make it a tight place
        double ring = r + Num.caminho_folga;
        int mid = Math.max(1, h / 2), shut = 0;
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            int x = Mth.floor(p.getX() + 0.5 + Math.cos(a) * ring), z = Mth.floor(p.getZ() + 0.5 + Math.sin(a) * ring);
            for (int y : new int[]{1, mid}) {
                BlockPos q = new BlockPos(x, p.getY() + y, z);
                var st = lvl.getBlockState(q);
                if (!st.getCollisionShape(lvl, q).isEmpty() || st.is(net.minecraft.tags.BlockTags.LEAVES)
                        || st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.REPLACEABLE_BY_TREES) && y > 1) { shut++; break; }
            }
        }
        return shut <= Num.caminho_fechado;
    }

    /** a level, open spot near p (or null) */
    static BlockPos better(EntityDragonBase d, BlockPos p) {
        var rnd = d.getRandom();
        for (int i = 0; i < 16; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 4 + rnd.nextDouble() * (8 + d.getBbWidth());
            int x = Mth.floor(p.getX() + Math.cos(a) * r), z = Mth.floor(p.getZ() + Math.sin(a) * r);
            BlockPos q = new BlockPos(x, d.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(q.getY() - d.getY()) < 12 && fits(d, q)) return q;
        }
        return null;
    }

    /** the path it is on: its end and the points along it have to fit it; a tight place on the way is flown over */
    static void checkPath(EntityDragonBase d) {
        Path path = d.getNavigation().getPath();
        if (path == null || path.isDone() || d.getTarget() != null) return;
        BlockPos end = path.getTarget();
        if (end == null || end.equals(CHECKED.get(d))) return;
        CHECKED.put(d, end);
        boolean endOk = fits(d, end), ok = endOk;
        int n = path.getNodeCount(), top = end.getY();
        for (int i = path.getNextNodeIndex(); i < n; i += Math.max(1, n / 24)) {
            BlockPos q = path.getNodePos(i);
            top = Math.max(top, d.level().getHeight(Heightmap.Types.MOTION_BLOCKING, q.getX(), q.getZ()));
            if (ok && !fits(d, q)) ok = false;
        }
        if (ok) return;
        BlockPos q = endOk ? end : better(d, end);
        d.getNavigation().stop();
        if (q == null) return;
        CHECKED.put(d, q);
        // up over the trees and down on the other side, where it was going (on foot only if it can't take off)
        if (Num.caminho_voar_por_cima && d.isAllowedToTriggerFlight()
                && Goals.flyTo(d, new Vec3(q.getX() + 0.5, Math.max(q.getY(), top) + 4 + d.getBbHeight() * 0.5, q.getZ() + 0.5))) {
            DOWN.put(d, d.level().getGameTime() + 400);
            return;
        }
        if (fits(d, q)) d.getNavigation().moveTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5, 1.0);
    }

    /** walking off a drop, or not getting anywhere: wings open, it flies down / out */
    static void unstick(EntityDragonBase d) {
        boolean air = d.isFlying() || d.isHovering();
        if (air) { STILL.remove(d); return; }
        if (!d.onGround() && d.getDeltaMovement().y < -0.25 && d.isAllowedToTriggerFlight() && Flight.groundBelow(d, 32) > Num.caminho_queda) {
            Vec3 down = Orders.ground(d, d.getX() + d.getDeltaMovement().x * 6, d.getZ() + d.getDeltaMovement().z * 6);
            d.setHovering(true);
            d.flightManager.setFlightTarget(down.add(0, 1.5, 0));    // gliding down onto the ground below (no stopping in the air)
            d.fallDistance = 0;
            DOWN.put(d, d.level().getGameTime() + 200);
            STILL.remove(d);
            return;
        }
        if (!d.onGround() || d.getNavigation().isDone()) { STILL.remove(d); return; }
        double[] s = STILL.computeIfAbsent(d, k -> new double[]{d.getX(), d.getZ(), 0});
        if (Math.abs(d.getX() - s[0]) + Math.abs(d.getZ() - s[1]) > 0.6) { s[0] = d.getX(); s[1] = d.getZ(); s[2] = 0; return; }
        s[2] += 10;
        if (s[2] < Num.caminho_preso || !d.isAllowedToTriggerFlight()) return;
        STILL.remove(d);
        BlockPos t = d.getNavigation().getTargetPos();
        Vec3 to = t != null ? Vec3.atBottomCenterOf(t) : d.position().add(Vec3.directionFromRotation(0, d.yBodyRot).scale(12));
        d.getNavigation().stop();
        Goals.flyTo(d, new Vec3(to.x, Math.max(to.y, d.getY()) + 4, to.z));   // up and over, then down where it was going
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || d.tickCount % 10 != 4) return;
            Safe.run("Ground.tick", () -> {
                if (!onItsOwn(d)) { STILL.remove(d); return; }
                unstick(d);
                if (d.onGround() && (!d.isTame() || Pair.wandering(d)) && !Pair.FollowMate.following(d)) checkPath(d);
            });
        }
    }
}
