package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Step timing and the ground speed the legs can keep up with, both from the dragon's size (shared by client and server).
 * size = renderSize / 3; one model unit = size / 16 blocks.
 */
public final class Stride {
    private Stride() {}


    public static float size(EntityDragonBase d) { return d.getRenderSize() / 3f; }

    /**
     * Something a foot can stand on: a block with a collision shape that isn't grass, a flower, a bush, a sapling, a
     * crop or anything else replaceable (those are walked through, never stood on).
     */
    /**
     * Height of the top of a block's collision at the point (x,z) inside it: a stair's low step is its low step, not
     * the top of the stair.
     */
    public static double surface(net.minecraft.world.level.BlockGetter lvl, net.minecraft.core.BlockPos p, net.minecraft.world.level.block.state.BlockState st, double x, double z) {
        var shape = st.getCollisionShape(lvl, p);
        double lx = x - p.getX(), lz = z - p.getZ(), best = -1;
        for (var b : shape.toAabbs())
            if (lx >= b.minX - 1e-3 && lx <= b.maxX + 1e-3 && lz >= b.minZ - 1e-3 && lz <= b.maxZ + 1e-3) best = Math.max(best, b.maxY);
        return best < 0 ? shape.max(net.minecraft.core.Direction.Axis.Y) : best;
    }

    public static boolean footing(net.minecraft.world.level.BlockGetter lvl, net.minecraft.core.BlockPos p, net.minecraft.world.level.block.state.BlockState st) {
        if (st.isAir() || st.getCollisionShape(lvl, p).isEmpty()) return false;
        return !(st.canBeReplaced() || st.getBlock() instanceof net.minecraft.world.level.block.BushBlock
                || st.is(net.minecraft.tags.BlockTags.FLOWERS) || st.is(net.minecraft.tags.BlockTags.SAPLINGS)
                || st.is(net.minecraft.tags.BlockTags.CROPS) || st.is(net.minecraft.tags.BlockTags.REPLACEABLE));
    }

    /**
     * Fastest turn on the ground (deg/tick): BoD 3.5..9.5 by agility, here by size (bigger = slower). The limbs keep
     * up by stepping round (the gait clock runs with the turn too), so nothing holds the turn back.
     */
    public static float groundTurn(EntityDragonBase d) {
        return Mth.clamp(8f - 0.9f * size(d), 2.5f, 7f);
    }
    private static final java.util.Map<EntityDragonBase, Double> LAST = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * The limbs lead, the body follows: speed builds up over ~0.75 s (a step has to be taken first), and never faster
     * than the legs can step.
     */
    public static double allowedSpeed(EntityDragonBase d, double asked) {
        double max = groundSpeed(d);
        Double last = LAST.get(d);
        double v = Math.min(asked, Math.min(max, (last == null ? 0 : last) + max / 15.0));
        LAST.put(d, v);
        return v;
    }

    // ground speed (blocks/tick) by growth stage 1..5. Player: walks 0.216, sprints 0.28. Walking: from stage 3 on
    // a walking player falls behind, yet a sprinting player always catches up; the gallop is quick for a young dragon
    // and heavier for the biggest
    static final double[] WALK = {0.265, 0.25, 0.235, 0.20, 0.17}, RUN_AI = {0.24, 0.30, 0.34, 0.36, 0.34};   // a hatchling runs like a dog, a grown one like a horse
    static final double AI_WALK = 0.55;               // on its own it ambles: a little over half its ridden walk

    /** the speed the dragon walks (or gallops, ridden with shift) on the ground */
    public static double groundSpeed(EntityDragonBase d) {
        int st = Mth.clamp(d.getDragonStage(), 1, 5) - 1;
        boolean ridden = d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player;
        if (!running(d)) return ridden ? WALK[st] : WALK[st] * AI_WALK;
        // ridden, the gallop is three times the walk; on its own (hunting, catching up) a little less
        // ridden gallop: three times what it was; on its own, chasing a target it runs it down, then back to normal
        if (ridden) return WALK[st] * 12;
        // chasing: as fast as it takes to run its quarry down (a bit faster than it flees), never more
        LivingEntity t = d.getTarget();
        if (t == null || !t.isAlive()) return RUN_AI[st];
        double ts = Math.hypot(t.getX() - t.xo, t.getZ() - t.zo);
        return Mth.clamp(ts * 1.3 + 0.06, RUN_AI[st] * 0.8, RUN_AI[st] * 1.4);
    }

    private static final java.util.Map<EntityDragonBase, float[]> TURN = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** a dragon on its own turns gradually (a big one slower), instead of snapping round like a small mob */
    public static void smoothTurn(EntityDragonBase d) {
        if (d.level().isClientSide || d.isVehicle() || d.isFlying() || d.isHovering() || d.isInWater() || d.isModelDead()) {
            TURN.remove(d); return;
        }
        float[] st = TURN.get(d);
        float yaw = d.getYRot();
        if (st != null) {
            // a heavy body: the turn speeds up and slows down smoothly (no instant start, no snap at the end)
            float max = groundTurn(d), err = Mth.wrapDegrees(yaw - st[0]);
            float want = Mth.clamp(err * 0.2f, -max, max);
            st[1] += Mth.clamp(want - st[1], -max * 0.2f, max * 0.2f);
            yaw = st[0] + st[1];
            d.setYRot(yaw); d.yBodyRot = yaw; d.setYHeadRot(yaw);
            st[0] = yaw;
        } else TURN.put(d, new float[]{yaw, 0f});
    }

    /** ridden and asked to run: shift held while moving forward */
    public static boolean running(EntityDragonBase d) {
        boolean ridden = d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player;
        if (d.level().isClientSide) {
            if (ridden) return Lock.clientRunDragon == d.getId();
            // on its own the client only sees how fast it goes: clearly faster than its walk is a gallop
            int st = Mth.clamp(d.getDragonStage(), 1, 5) - 1;
            return d.getDeltaMovement().horizontalDistance() > WALK[st] * 1.25;
        }
        if (ridden) return d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player p && p.isShiftKeyDown() && p.zza > 0;
        return aiRun(d);
    }

    /**
     * On its own a dragon only walks, unless it has a reason to hurry: going for a target (attacking, or defending its
     * owner) or catching up with the owner it escorts when they are far ahead.
     */
    public static boolean aiRun(EntityDragonBase d) {
        if (d.isVehicle() || (!d.level().isClientSide && Ride.stamina(d) < 10f)) return false;   // worn out: no gallop
        var t = d.getTarget();
        if (t != null && t.isAlive()) return true;
        var owner = d.getOwner();
        return d.getCommand() == 2 && owner != null && owner.level() == d.level() && owner.distanceToSqr(d) > 10 * 10;
    }

    /** how far down (blocks) the dragon can still reach with stretched legs and wings: more for bigger/older dragons */
    public static double reachDown(EntityDragonBase d) { return 1.0 + 22.0 * size(d) / 16.0; }   // as far as the wing-arms reach down, body tipped forward

    private static final class Edge {
        boolean blocked, released, backing, toSafe; long allowUntil, warned, backUntil; double backX, backZ;
        /** a short, bounded back-off: never more than 1.5 s or 1.5 blocks, so it can't wander off by itself */
        void back(EntityDragonBase d, long now, boolean safe) { backing = true; toSafe = safe; backUntil = now + 30; backX = d.getX(); backZ = d.getZ(); }
        boolean backDone(EntityDragonBase d, long now) {
            double dx = d.getX() - backX, dz = d.getZ() - backZ;
            return now > backUntil || dx * dx + dz * dz > 1.5 * 1.5;
        }
    }
    private static final java.util.Map<EntityDragonBase, Edge> EDGES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** ground a front limb can reach at (x,z): within reachDown below the feet */
    static boolean reachable(EntityDragonBase d, double x, double z) { return reachable(d, x, z, reachDown(d)); }

    /** how far down the hind feet reach */
    static double reachLeg(EntityDragonBase d) { return 0.5 + 6.0 * size(d) / 16.0; }

    static boolean reachable(EntityDragonBase d, double x, double z, double limit) {
        var lvl = d.level();
        var p = new net.minecraft.core.BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(d.getY() + 0.99), Mth.floor(z));
        for (int i = 0; i <= Math.ceil(limit) + 2; i++) {
            var st = lvl.getBlockState(p);
            if (footing(lvl, p, st) || !st.getFluidState().isEmpty()) return d.getY() - (p.getY() + 1) <= limit;
            p.move(0, -1, 0);
        }
        return false;
    }

    /** both wing-hands have somewhere to stand if the body goes (dx,dz) on: probed at either side of the chest */
    static boolean frontSupported(EntityDragonBase d, double dx, double dz) {
        double h = Math.sqrt(dx * dx + dz * dz);
        if (h < 1e-4) return true;
        dx /= h; dz /= h;
        double ahead = d.getBbWidth() * 0.6 + 0.5, side = d.getBbWidth() * 0.35;
        double cx = d.getX() + dx * ahead, cz = d.getZ() + dz * ahead;
        return reachable(d, cx - dz * side, cz + dx * side) && reachable(d, cx + dz * side, cz - dx * side);
    }

    /** when (game time) each dragon last refused to step onto nothing: it opens its mouth and shakes its head */
    public static final java.util.Map<Integer, Long> COMPLAINED = java.util.Collections.synchronizedMap(new java.util.HashMap<>());

    /**
     * Where it stands now: both wing-hands and both hind feet find ground within reach. If not, the way to step to
     * get all four down again (away from what hangs over nothing); null when all four are fine.
     */
    static net.minecraft.world.phys.Vec3 retreat(EntityDragonBase d) {
        net.minecraft.world.phys.Vec3 f = net.minecraft.world.phys.Vec3.directionFromRotation(0, d.yBodyRot);
        double w = d.getBbWidth(), rx = -f.z, rz = f.x;
        double[][] pts = {{w * 0.45, w * 0.35}, {w * 0.45, -w * 0.35}, {-w * 0.3, w * 0.2}, {-w * 0.3, -w * 0.2}};
        double ax = 0, az = 0; boolean bad = false;
        for (int k = 0; k < 4; k++) {
            double px = d.getX() + f.x * pts[k][0] + rx * pts[k][1], pz = d.getZ() + f.z * pts[k][0] + rz * pts[k][1];
            if (!reachable(d, px, pz, k < 2 ? reachDown(d) : reachLeg(d))) { bad = true; ax += d.getX() - px; az += d.getZ() - pz; }
        }
        if (!bad) return null;
        double h = Math.sqrt(ax * ax + az * az);
        return h < 1e-4 ? f.scale(-1) : new net.minecraft.world.phys.Vec3(ax / h, 0, az / h);
    }

    /** client gait (rider's side): a wing-hand has nothing it can reach under it; where it last stood with both on ground */
    public static final java.util.Map<EntityDragonBase, Boolean> WING_VOID = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    public static final java.util.Map<EntityDragonBase, double[]> SAFE = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** the cry and the angry puff of a dragon that won't step onto nothing */
    public static void complain(EntityDragonBase d) {
        COMPLAINED.put(d.getId(), d.level().getGameTime());
        var lvl = d.level();
        var snd = ((dev.iafvivo.mixin.LivingSoundAccess) d).iafvivo$hurtSound(d.damageSources().generic());
        net.minecraft.world.phys.Vec3 head = d.level().isClientSide ? MouthCache.get(d) : null;
        if (head == null) head = d.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, d.yBodyRot).scale(d.getBbWidth() * 0.7)).add(0, d.getBbHeight() * 0.8, 0);
        if (lvl.isClientSide) {
            // played where the rider sits (or the dragon), loud: it has to be heard from a third-person camera
            Entity ear = d.getControllingPassenger() != null ? d.getControllingPassenger() : d;
            if (snd != null) lvl.playLocalSound(ear.getX(), ear.getY(), ear.getZ(), snd, net.minecraft.sounds.SoundSource.NEUTRAL, 4f, d.getVoicePitch(), false);
            for (int k = 0; k < 4; k++)
                lvl.addParticle(net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER, head.x + (d.getRandom().nextDouble() - 0.5) * 0.8,
                        head.y + d.getRandom().nextDouble() * 0.5, head.z + (d.getRandom().nextDouble() - 0.5) * 0.8, 0, 0, 0);
        } else {
            if (snd != null) d.playSound(snd, 4f, d.getVoicePitch());
            ((net.minecraft.server.level.ServerLevel) lvl).sendParticles(net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER,
                    head.x, head.y, head.z, 4, 0.4, 0.25, 0.4, 0);
        }
    }

    /**
     * On the ground toward a drop its wing-hands can't reach: it stops, cries out with an angry puff and backs up by
     * itself until both have ground again. Ridden: let go of forward and press it again to go over anyway.
     * Returns the motion to use instead, or null to keep the asked one.
     */
    public static net.minecraft.world.phys.Vec3 edge(EntityDragonBase d, net.minecraft.world.entity.player.Player rider, net.minecraft.world.phys.Vec3 m) {
        Edge e = EDGES.computeIfAbsent(d, k -> new Edge());
        long now = d.level().getGameTime();
        if (rider != null) {
            if (e.blocked && rider.zza <= 0) e.released = true;
            if (e.blocked && e.released && rider.zza > 0) { e.blocked = false; e.backing = false; e.released = false; e.allowUntil = now + 60; }
            if (now < e.allowUntil) return null;
        }
        boolean pushing = rider != null ? rider.zza > 0 : m.horizontalDistanceSqr() > 1e-4;
        // backing off after a refusal (bounded: it never walks away by itself)
        if (e.backing) {
            net.minecraft.world.phys.Vec3 back = null;
            if (e.toSafe) {
                double[] safe = SAFE.get(d);
                if (safe != null && Boolean.TRUE.equals(WING_VOID.get(d))) {
                    double bx = safe[0] - d.getX(), bz = safe[1] - d.getZ(), bl = Math.sqrt(bx * bx + bz * bz);
                    if (bl > 0.05) back = new net.minecraft.world.phys.Vec3(bx / bl, 0, bz / bl);
                }
            } else back = retreat(d);
            if (back == null || e.backDone(d, now)) e.backing = false;
            else { e.blocked = true; return new net.minecraft.world.phys.Vec3(back.x * 0.05, m.y, back.z * 0.05); }
        }
        // only when it tries to go on: a wing-hand would have to stand on nothing (the feet know best, on the
        // rider's side): refuse and step back toward where both wing-hands last had ground
        if (pushing && d.level().isClientSide && Boolean.TRUE.equals(WING_VOID.get(d))) {
            if (!e.blocked && now - e.warned > 50) { e.warned = now; complain(d); }
            e.blocked = true; e.released = false;
            e.back(d, now, true);
            return new net.minecraft.world.phys.Vec3(0, m.y, 0);
        }
        if (!pushing) return null;
        if (frontSupported(d, m.x, m.z)) { e.blocked = false; return null; }
        // one refusal (cry, puff, shaking head) plays out before the next one can start
        if (!e.blocked && now - e.warned > 50) { e.warned = now; complain(d); }
        e.blocked = true; e.released = false;
        if (retreat(d) != null) e.back(d, now, false);
        if (rider == null && !d.level().isClientSide) { avoidAhead(d, m); d.getNavigation().stop(); }
        return new net.minecraft.world.phys.Vec3(0, m.y, 0);
    }

    // ---- edges it refused on its own: the path's next steps there (and the ground just ahead) are left out of the
    // paths it plans for a while, so the next path goes round instead of back to the same edge
    private static final java.util.Map<EntityDragonBase, java.util.Map<Long, Long>> AVOID =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static boolean avoided(EntityDragonBase d, net.minecraft.core.BlockPos pos) {
        java.util.Map<Long, Long> m = AVOID.get(d);
        if (m == null || m.isEmpty()) return false;
        Long until = m.get(net.minecraft.core.BlockPos.asLong(pos.getX(), 0, pos.getZ()));
        return until != null && until > d.level().getGameTime();
    }

    static void avoidAhead(EntityDragonBase d, net.minecraft.world.phys.Vec3 m) {
        java.util.Map<Long, Long> cols = AVOID.computeIfAbsent(d, k -> new java.util.concurrent.ConcurrentHashMap<>());
        long now = d.level().getGameTime(), until = now + 600;
        cols.values().removeIf(t -> t < now);
        // the columns just past the edge, across the width of the chest
        double h = Math.sqrt(m.x * m.x + m.z * m.z);
        if (h > 1e-4) {
            double dx = m.x / h, dz = m.z / h;
            double ahead = d.getBbWidth() * 0.6 + 0.5, side = d.getBbWidth() * 0.35;
            for (double a = ahead; a <= ahead + 2.01; a += 1.0)
                for (double s = -side; s <= side + 0.01; s += Math.max(0.5, side)) {
                    double x = d.getX() + dx * a - dz * s, z = d.getZ() + dz * a + dx * s;
                    if (!reachable(d, x, z)) cols.put(net.minecraft.core.BlockPos.asLong(Mth.floor(x), 0, Mth.floor(z)), until);
                }
        }
        // and the steps the path was about to take down there
        var path = d.getNavigation().getPath();
        if (path != null) {
            int y0 = d.getBlockY();
            for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 4); i++) {
                var n = path.getNode(i);
                if (n.y < y0) cols.put(net.minecraft.core.BlockPos.asLong(n.x, 0, n.z), until);
            }
        }
    }

    public static boolean onFeet(EntityDragonBase d) {
        return !d.isFlying() && !d.isHovering() && !d.isInWater() && !d.isSleeping() && !d.isModelDead();
    }
}
