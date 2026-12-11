package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * The pair's dance in the air (both left to wander, one of them up already), as eagles court, fast, about 50 blocks
 * over the ground: a spiral to that height, a stretch flying as each other's mirror image, a dive together, now and
 * then gliding as one with their wingtips touching, then a pass close
 * over each other: the lower one rolls onto its back, both reach out and the talons lock; held together they turn
 * slowly in the air, one beating its wings while the other glides and then the other way round; they let go and fly
 * mirrored a little longer before each goes its own way.
 * The server holds both on the dance's path every tick (as a hold of Grapple does); the client is told the wings
 * (flap, glide, dive) and the partner, and plays the roll and the talons (Acts.DANCE_ROLL / DANCE_CLAWS).
 */
public final class Dance {
    private Dance() {}

    static final int SPIRAL = 0, MIRROR = 1, DIVE = 2, PASS = 3, LOCKED = 4, LET_GO = 5, MIRROR2 = 6, DONE = 7, TIPS = 8;
    static final int PASS_TICKS = 18, LET_GO_TICKS = 20;          // the roll in (0.9 s) and out (1.0 s) of the animations
    static final int FLAP = 0, GLIDE = 1, DIVING = 2;

    static final class D {
        final EntityDragonBase low, high;           // low: rolls onto its back in the pass; high: comes over it
        int phase, t; long tick = -1;
        Vec3 c;                                      // the spiral's middle, then the pair's middle as it flies on
        double ang, heading;                         // round the spiral; the way the pair flies (radians)
        int wingLow = -1, wingHigh = -1;
        float yawLow = Float.NaN, yawHigh = Float.NaN;
        double vy;                                   // the pair going up (+) or down (eased, so nothing changes at once)
        double spd = -1, turn;                       // how fast the pair flies on and turns (rad per tick), eased from part to part
        Vec3 u = new Vec3(1, 0, 0);                  // round the spiral: out from its middle toward the pair
        D(EntityDragonBase low, EntityDragonBase high) { this.low = low; this.high = high; }
    }
    private static final List<D> DANCES = new ArrayList<>();
    private static final Map<EntityDragonBase, Long> NEXT = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    static D of(Entity d) { for (D x : DANCES) if (x.low == d || x.high == d) return x; return null; }
    public static boolean dancing(Entity d) { return of(d) != null; }

    static boolean free(EntityDragonBase d) {
        return d.isAlive() && !d.isModelDead() && !d.isSleeping() && !d.isVehicle() && !d.isPassenger() && !d.isInWater()
                && d.getTarget() == null && !Grapple.locked(d) && Grapple.tumbling(d) < 0 && !Acts.locked(d) && !Acts.stunned(d)
                && (!d.isTame() || Pair.wandering(d)) && d.hurtTime == 0 && !Territory.busy(d) && !Goals.Flee.fleeing(d);
    }
    static boolean up(EntityDragonBase d) { return d.isFlying() || d.isHovering(); }
    static int ground(EntityDragonBase d, double x, double z) {
        return d.level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
    }

    /** now and then, both free and one of them in the air near the other: the dance starts */
    static void maybeStart(EntityDragonBase d, EntityDragonBase m) {
        if (dancing(d) || dancing(m) || !Pair.mover(d, m)) return;               // one of the two starts it, the smaller
        long now = d.level().getGameTime();
        Long next = NEXT.get(d);
        if (next == null) { long n = now + Num.danca_primeira + d.getRandom().nextInt(Math.max(1, Num.danca_primeira)); NEXT.put(d, n); NEXT.put(m, n); return; }
        if (now < next || !free(d) || !free(m) || !(up(d) && up(m)) ||   /* only when both are flying already (on the ground they bump heads instead) */ m.level() != d.level() || m.distanceTo(d) > Num.danca_distancia) return;
        Vec3 c = d.position().add(m.position()).scale(0.5);
        double y = Math.max(d.getY(), m.getY()) + 4;
        if (ground(d, c.x, c.z) > y + 2) return;                                    // under something: some other time
        D x = new D(d, m);
        // round the spiral side by side, both the same way (never on opposite sides, which left one flying backwards)
        Vec3 u = new Vec3(d.getX() - m.getX(), 0, d.getZ() - m.getZ());
        u = u.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : u.normalize();
        x.ang = Math.atan2(u.z, u.x);
        x.c = new Vec3(c.x, y, c.z).subtract(u.scale(radius(x)));
        Vec3 h = d.getDeltaMovement().add(m.getDeltaMovement());
        x.spd = Math.max(0.3, Math.sqrt(h.x * h.x + h.z * h.z) * 0.5);             // from how fast they were flying
        DANCES.add(x);
        for (EntityDragonBase e : new EntityDragonBase[]{d, m}) {
            e.getNavigation().stop();
            e.setTarget(null);
            if (!up(e)) { e.setFlying(true); e.setHovering(false); }
        }
    }

    static void end(D x) {
        DANCES.remove(x);
        long n = x.low.level().getGameTime() + Num.danca_intervalo_min + x.low.getRandom().nextInt(Math.max(1, Num.danca_intervalo_variacao));
        for (EntityDragonBase e : new EntityDragonBase[]{x.low, x.high}) {
            NEXT.put(e, n);
            if (e.isAlive()) Acts.play(e, Acts.DANCE_OFF, 0, 0);
        }
    }

    static double radius(D x) { return (x.low.getBbWidth() + x.high.getBbWidth()) * 0.75 + Num.danca_raio; }
    static double beside(D x) { return (x.low.getBbWidth() + x.high.getBbWidth()) * 0.55 + 1.0; }
    /** belly to belly, the talons meeting between them: how far apart their middles are */
    static double stack(D x) { return (x.low.getBbHeight() + x.high.getBbHeight()) * 0.5 * Num.danca_agarrado_folga; }
    /** wingtip to wingtip: their middles a wingspan apart (half of each) */
    static double tips(D x) { return Num.danca_envergadura * (Stride.size(x.low) + Stride.size(x.high)) / 16.0; }
    static Vec3 fwd(double h) { return new Vec3(Math.cos(h), 0, Math.sin(h)); }
    static Vec3 left(double h) { return new Vec3(Math.sin(h), 0, -Math.cos(h)); }

    /** the pair's state one step on (once a tick, whichever of them ticks first); speed, turn and climb are eased so no part of the dance starts with a jerk */
    static void step(D x) {
        x.t++;
        double v = Num.danca_velocidade, spdT = v, turnT = 0, vyT = 0;
        switch (x.phase) {
            case SPIRAL -> {
                double want = ground(x.low, x.c.x, x.c.z) + Num.danca_altura, left = Math.max(1, Num.danca_espiral - x.t);
                vyT = Mth.clamp((want - x.c.y) / left, -v * 0.6, v * 0.6);            // up (or down) to its height over the ground
            }
            case MIRROR, MIRROR2 -> {
                turnT = Math.toRadians(Num.danca_curva);
                // rising and sinking together in long waves: beating up, gliding down
                double p = 2 * Math.PI / Math.max(40, Num.danca_onda_ticks);
                vyT = Num.danca_onda_altura * p * Math.cos(x.t * p);
                if (x.c.y - ground(x.low, x.c.x, x.c.z) < Num.danca_altura_min + 4) vyT = Math.max(0.05, vyT);
                if (x.t >= (x.phase == MIRROR ? Num.danca_espelho : Num.danca_espelho_final)) next(x, x.phase == MIRROR ? DIVE : DONE);
            }
            case DIVE -> {
                spdT = v * 1.2; turnT = Math.toRadians(Num.danca_curva * 0.5); vyT = -v * 0.4;
                boolean low = x.c.y - ground(x.low, x.c.x, x.c.z) < Num.danca_altura_min + stack(x) * 2;
                if (x.t >= Num.danca_mergulho || low) next(x, x.low.getRandom().nextDouble() < Num.danca_pontas_chance ? TIPS : PASS);
            }
            case TIPS -> {
                spdT = v * 0.8; turnT = Math.toRadians(Num.danca_curva * 0.4); vyT = -0.04;
                if (x.t >= Num.danca_pontas) next(x, PASS);
            }
            case PASS -> {
                spdT = v * 0.7;
                if (x.t == 1) {
                    float hold = Num.danca_agarrado / 20f;
                    Acts.play(x.low, Acts.DANCE_ROLL, hold, 0, x.high);
                    Acts.play(x.high, Acts.DANCE_CLAWS, hold, 0, x.low);
                }
                if (x.t >= PASS_TICKS) next(x, LOCKED);
            }
            case LOCKED -> {
                spdT = Num.danca_agarrado_frente; turnT = 2 * Math.PI / Math.max(20, Num.danca_giro_volta); vyT = -Num.danca_agarrado_queda;
                if (x.c.y - ground(x.low, x.c.x, x.c.z) < Num.danca_altura_min) next(x, LET_GO);   // nearly down: let go now
                else if (x.t >= Num.danca_agarrado) next(x, LET_GO);
            }
            case LET_GO -> {
                spdT = v * 0.6;
                if (x.t == 1) { Acts.play(x.low, Acts.DANCE_LET_GO, 0, 0); Acts.play(x.high, Acts.DANCE_LET_GO, 0, 0); }   // both come out of the hold now, whenever it ends
                if (x.t >= LET_GO_TICKS) next(x, MIRROR2);
            }
            default -> {}
        }
        if (x.spd < 0) x.spd = spdT;
        x.spd += (spdT - x.spd) * 0.04;
        x.turn += (turnT - x.turn) * 0.04;
        x.vy += (vyT - x.vy) * 0.06;
        if (x.phase == SPIRAL) {
            double r = radius(x);
            x.ang += x.spd / r;
            x.u = new Vec3(Math.cos(x.ang), 0, Math.sin(x.ang));
            x.heading = x.ang + Math.PI / 2;
            x.c = x.c.add(0, x.vy, 0);
            if (x.t >= Num.danca_espiral) { x.c = x.c.add(x.u.scale(r)); next(x, MIRROR); }   // from the spiral's middle to the pair's: they fly on from where they are
        } else {
            x.heading += x.turn;
            x.c = x.c.add(fwd(x.heading).scale(x.spd)).add(0, x.vy, 0);
        }
        // the wings: flapping; held together they take turns, one beating, the other gliding; diving, folded
        int wl = FLAP, wh = FLAP;
        if (x.phase == DIVE) { wl = DIVING; wh = DIVING; }
        else if (x.phase == TIPS) { wl = GLIDE; wh = GLIDE; }                     // wingtip to wingtip, gliding as one
        else if (x.phase == LOCKED) {
            boolean lowBeats = (x.t / Math.max(10, Num.danca_bater_planar)) % 2 == 0;
            wl = lowBeats ? FLAP : GLIDE; wh = lowBeats ? GLIDE : FLAP;
        } else if (x.phase == MIRROR || x.phase == MIRROR2) {
            wl = x.vy > 0.02 ? FLAP : x.vy < -0.02 ? GLIDE : x.wingLow < 0 ? FLAP : x.wingLow; wh = wl;   // in between: as it was                            // beating going up, gliding coming down, as one
        }
        if (x.t % 40 == 0) { x.wingLow = -1; x.wingHigh = -1; }                    // told again now and then (someone may have just come near)
        if (wl != x.wingLow) { x.wingLow = wl; Acts.play(x.low, Acts.DANCE, wl, 0, x.high); }
        if (wh != x.wingHigh) { x.wingHigh = wh; Acts.play(x.high, Acts.DANCE, wh, 0, x.low); }
    }
    static void next(D x, int phase) { x.phase = phase; x.t = 0; }

    /** where each of them should be now (its middle) */
    static Vec3 spot(D x, boolean low) {
        double s = low ? 1 : -1;
        return switch (x.phase) {
            case SPIRAL -> x.c.add(x.u.scale(radius(x) + beside(x) * s));      // side by side round it, the lower one outside
            case MIRROR, MIRROR2, DIVE -> {
                double apart = beside(x) * (1.0 + 0.35 * Math.sin(x.t * 0.07));      // drifting apart and together, as a mirror image
                yield x.c.add(left(x.heading).scale(apart * s));
            }
            case PASS -> {
                double k = Mth.clamp(x.t / (double) PASS_TICKS, 0, 1), gap = stack(x) * 0.5 + 6 * (1 - k * k);
                yield x.c.add(0, low ? -gap : gap, 0);
            }
            case TIPS -> x.c.add(left(x.heading).scale(tips(x) * 0.5 * s));
            case LOCKED -> x.c.add(0, (low ? -0.5 : 0.5) * stack(x), 0);
            case LET_GO -> {
                double k = Mth.clamp(x.t / (double) LET_GO_TICKS, 0, 1), gap = stack(x) * 0.5 + 5 * k;
                yield x.c.add(left(x.heading).scale(beside(x) * k * s)).add(0, low ? -gap : gap, 0);
            }
            default -> x.c;
        };
    }

    static boolean open(EntityDragonBase d, Vec3 mid) {
        BlockPos p = BlockPos.containing(mid);
        return d.level().getBlockState(p).getCollisionShape(d.level(), p).isEmpty()
                && d.level().getBlockState(p.above()).getCollisionShape(d.level(), p.above()).isEmpty();
    }

    /** held on the path: drawn toward its spot (smoothly, so a new part of the dance never jumps), facing its way */
    static void hold(EntityDragonBase d, D x) {
        boolean low = d == x.low;
        Vec3 want = spot(x, low);
        Vec3 now = d.position().add(0, d.getBbHeight() * 0.5, 0);
        Vec3 to = want.subtract(now);
        double max = Num.danca_velocidade * 2.2;
        if (to.length() > max) to = to.normalize().scale(max);
        Vec3 at = now.add(to.scale(x.phase == LOCKED || x.phase == PASS ? 1.0 : 0.35));
        if (!open(d, at)) { end(x); return; }
        float yaw;
        yaw = (float) Math.toDegrees(x.heading) - 90f;                 // both face the way the pair flies (round the spiral too)
        float was = low ? x.yawLow : x.yawHigh;
        if (Float.isNaN(was)) was = d.getYRot();
        yaw = was + Mth.clamp(Mth.wrapDegrees(yaw - was), -4f, 4f);
        if (low) x.yawLow = yaw; else x.yawHigh = yaw;
        d.moveTo(at.x, at.y - d.getBbHeight() * 0.5, at.z, yaw, 0f);
        d.yBodyRot = yaw; d.yHeadRot = yaw;
        d.setDeltaMovement(to.scale(0.35));
        d.fallDistance = 0;
        d.setDragonPitch(0f);
        d.getNavigation().stop();
        Grapple.keepFlying(d);
    }

    static void tick(EntityDragonBase d) {
        D x = of(d);
        if (x == null) return;
        EntityDragonBase o = d == x.low ? x.high : x.low;
        if (!d.isAlive() || d.isModelDead() || !o.isAlive() || o.isRemoved() || o.level() != d.level() || d.hurtTime > 0 || d.getTarget() != null
                || d.isVehicle() || d.isPassenger() || d.isSleeping() || d.isInWater() || Grapple.locked(d) || d.isTame() && !Pair.wandering(d)) { end(x); return; }
        long now = d.level().getGameTime();
        if (x.tick != now) { x.tick = now; step(x); }
        if (x.phase == DONE) { end(x); return; }
        if (!DANCES.contains(x)) return;
        hold(d, x);
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (e.getEntity() instanceof EntityDragonBase d && !d.level().isClientSide && !DANCES.isEmpty())
                Safe.run("Dance.tick", () -> Dance.tick(d));
        }
    }
}
