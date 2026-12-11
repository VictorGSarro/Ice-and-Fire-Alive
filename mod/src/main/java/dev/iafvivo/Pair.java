package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * A pair (made with the gentle roar, see Roars) between themselves:
 * - they breed only with each other, flowers or not (DragonMateMixin);
 * - apart, now and then one calls with the gentle roar and the other answers, ridden or not;
 * - when one asks its owner to be stroked, the other asks its own owner too (Goals.Ask);
 * - both left to wander: the younger keeps with the older, on foot or in the air (FollowMate);
 * - one fighting a dragon: the other always comes to help, however far, as long as it is loaded;
 * - both asleep near each other: the smaller one gets up and sleeps on the other's back, or against it when the
 *   other is much bigger (walk, from the tick).
 */
public final class Pair {
    private Pair() {}

    /** the partner's id, loaded or not */
    static UUID mateId(EntityDragonBase d) {
        var t = Orders.tag(d);
        return t.hasUUID("mate") ? t.getUUID("mate") : null;
    }

    /** canMate: a dragon with a partner only with that partner; one without, not with someone else's partner */
    public static boolean mayBreed(EntityDragonBase d, Animal other) {
        if (d.level().isClientSide || !(other instanceof EntityDragonBase o)) return true;
        UUID mine = mateId(d), theirs = mateId(o);
        if (mine != null && !mine.equals(o.getUUID())) return false;
        return theirs == null || theirs.equals(d.getUUID());
    }

    // ---------------------------------------------------------------- called along
    private static final java.util.Map<EntityDragonBase, Long> CALLED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    /** its rider rode past the partner and called with the gentle roar (2): the partner keeps with it for a while */
    static void callAlong(EntityDragonBase m) { CALLED.put(m, m.level().getGameTime() + Num.par_chamado_tempo); }
    static boolean called(EntityDragonBase d) { Long u = CALLED.get(d); return u != null && d.level().getGameTime() < u; }

    static boolean wandering(EntityDragonBase d) {
        return d.getCommand() == 0 && !d.isOrderedToSit() && !Orders.toNest(d);
    }

    // ---------------------------------------------------------------- calling each other
    private static final Map<EntityDragonBase, Long> NEXT_CALL = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /** one of the pair called with the gentle roar: the other answers (a moment later), wherever it is */
    static void answer(EntityDragonBase caller) {
        EntityDragonBase m = Roars.mate(caller);
        if (m == null || m.isSleeping() || m.isModelDead()) return;
        Combat.later(m, Num.par_resposta_atraso, x -> {
            Roars.play(x, Roars.GENTLE_ANSWER, 2f, Roars.pitchOf(x));
            Acts.play(x, Acts.ROAR_GENTLE, 0, 0, caller);
        });
    }

    static void call(EntityDragonBase d, EntityDragonBase m, long now) {
        Long next = NEXT_CALL.get(d);
        if (next == null) { NEXT_CALL.put(d, now + Num.par_chamado_primeiro_min + d.getRandom().nextInt(Math.max(1, Num.par_chamado_primeiro_variacao))); return; }
        if (now < next) return;
        NEXT_CALL.put(d, now + Num.par_chamado_intervalo_min + d.getRandom().nextInt(Math.max(1, Num.par_chamado_intervalo_variacao)));
        NEXT_CALL.put(m, now + Num.par_chamado_intervalo_min + m.getRandom().nextInt(Math.max(1, Num.par_chamado_intervalo_variacao)));          // one call each time, not both at once
        if (m.distanceToSqr(d) < Num.par_chamado_distancia_min * Num.par_chamado_distancia_min || Territory.busy(d) || Grapple.ridden(d)) return;
        Roars.play(d, Roars.GENTLE, 2f, Roars.pitchOf(d));
        Acts.play(d, Acts.ROAR_GENTLE, 0, 0, m);
        answer(d);
    }

    // ---------------------------------------------------------------- helping in a fight
    /** the dragon its partner is fighting (locked with, after, or hurt by a moment ago), if any */
    static EntityDragonBase foeOf(EntityDragonBase m) {
        if (Grapple.partner(m) instanceof EntityDragonBase f) return f;
        if (m.getTarget() instanceof EntityDragonBase f) return f;
        if (m.getLastHurtByMob() instanceof EntityDragonBase f && m.tickCount - m.getLastHurtByMobTimestamp() < Num.par_briga_lembra) return f;
        return null;
    }

    static void help(EntityDragonBase d, EntityDragonBase m) {
        if (Territory.busy(d) || Grapple.ridden(d) || d.isOrderedToSit() || Goals.Flee.fleeing(d) || !m.isAlive() || m.isModelDead()) return;
        EntityDragonBase f = foeOf(m);
        if (f == null || f == d || f == m || !f.isAlive() || f.isModelDead()) return;
        if (d.isTame() && Roars.yours(d, f)) return;                          // a quarrel at home: not its business
        if (d.getTarget() != f) d.setTarget(f);
        boolean air = Goals.air(d);
        // its partner locked with that dragon in the air: it clings on from the other side
        if (Grapple.partner(f) == m && !Grapple.locked(d)) {
            double dist = d.distanceTo(f);
            if (dist < Grapple.reach(d, f) * Num.par_briga_juntar_alcance && Grapple.join(d, f)) return;
            // straight in to the held one's far side (its own flight would circle and stop short): a fixed spot by
            // their sizes, flown to directly
            Vec3 c = f.position().add(0, f.getBbHeight() * 0.5, 0);
            Vec3 away = c.subtract(m.position().add(0, m.getBbHeight() * 0.5, 0));
            away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
            Vec3 slot = c.add(away.scale(Grapple.reach(d, f) * 0.8));
            if (!Goals.air(d)) { Goals.flyTo(d, slot); return; }
            d.flightManager.setFlightTarget(slot);
            Vec3 to = slot.subtract(d.position());
            double k = to.length();
            if (k > 1e-3) {
                d.move(net.minecraft.world.entity.MoverType.SELF, to.scale(Math.min(Num.par_briga_aproximar, 0.3 + 0.06 * k) / k));
                float yaw = (float) Math.toDegrees(Math.atan2(c.z - d.getZ(), c.x - d.getX())) - 90f;
                d.setYRot(yaw); d.yBodyRot = yaw; d.yHeadRot = yaw;
            }
            return;
        }
        // far off: it flies there
        if (d.distanceTo(f) > Num.par_briga_voar_distancia + d.getBbWidth()) Goals.flyTo(d, f.position().add(0, f.getBbHeight() + Num.par_briga_voar_altura, 0));
    }

    // ---------------------------------------------------------------- sleeping together
    /** where one of the pair sleeps with the other: on its back (top) or against it, on its left (side 1) or right (-1) */
    static final class Bed {
        final EntityDragonBase m; final boolean top; final int side; long resend;
        Bed(EntityDragonBase m, boolean top, int side) { this.m = m; this.top = top; this.side = side; }
        int act() { return top ? Acts.SLEEP_TOP : side > 0 ? Acts.SLEEP_SIDE : Acts.SLEEP_SIDE_R; }
    }
    private static final Map<EntityDragonBase, Bed> BEDS = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Long> NEXT_SLEEP = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Long> SWAP = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // its turn to get up and go to the other
    /** close enough in size that either could lie on the other: who goes and how they lie is chance */
    static boolean alike(EntityDragonBase d, EntityDragonBase m) { return topOf(d, m) && topOf(m, d); }

    static boolean bedded(EntityDragonBase d) { return BEDS.containsKey(d); }

    /** m's left, flat */
    static Vec3 left(EntityDragonBase m) {
        float f = m.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
        return new Vec3(net.minecraft.util.Mth.cos(f), 0, net.minecraft.util.Mth.sin(f));
    }
    /** which of m's sides d is on: 1 left, -1 right */
    static int sideOf(EntityDragonBase d, EntityDragonBase m) {
        return d.position().subtract(m.position()).dot(left(m)) >= 0 ? 1 : -1;
    }
    /** the smaller one goes to the other (the same size: one of them, always the same one) */
    static boolean mover(EntityDragonBase d, EntityDragonBase m) {
        float a = Stride.size(d), b = Stride.size(m);
        return a < b || a == b && d.getUUID().compareTo(m.getUUID()) < 0;
    }
    /** lying against it works at any size (only a hatchling against a giant looks silly: then on its back) */
    static boolean sideFits(EntityDragonBase d, EntityDragonBase m) { return Stride.size(m) <= Stride.size(d) * 3f; }
    static boolean topOf(EntityDragonBase d, EntityDragonBase m) {
        return Stride.size(m) <= Stride.size(d) * Num.sono_em_cima_max;
    }
    /** the same size, near enough: side by side only, neither on the other */
    static boolean sameSize(EntityDragonBase d, EntityDragonBase m) {
        float a = Stride.size(d), b = Stride.size(m);
        return Math.max(a, b) <= Math.min(a, b) * Num.sono_mesmo_tamanho;
    }
    /** on the other's back: only the smaller one, and only if the other can carry it */
    static boolean mayTop(EntityDragonBase d, EntityDragonBase m) {
        return !sameSize(d, m) && Stride.size(d) < Stride.size(m) && topOf(d, m);
    }
    /** beside m, on the ground, touching it */
    static Vec3 beside(EntityDragonBase d, EntityDragonBase m, int side, double gap) {
        Vec3 l = left(m).scale(side * ((d.getBbWidth() + m.getBbWidth()) * gap));
        return new Vec3(m.getX() + l.x, m.getY(), m.getZ() + l.z);
    }
    static Vec3 spot(EntityDragonBase d, Bed b) {
        return b.top ? b.m.position().add(0, b.m.getBbHeight() * Num.sono_altura_costas, 0) : beside(d, b.m, b.side, Num.sono_lado_encosto);
    }
    static boolean free(EntityDragonBase d) {
        return d.isAlive() && !d.isModelDead() && !d.isVehicle() && !d.isPassenger() && !d.isInWater() && (!d.isTame() || wandering(d));
    }

    /** lies down with m: held where it lies, its pose sent to everyone */
    static void settle(EntityDragonBase d, EntityDragonBase m, boolean top, int side) {
        Bed b = new Bed(m, top, side);
        BEDS.put(d, b);
        Orders.tag(d).putBoolean("pairSleep", true);
        d.getNavigation().stop();
        hold(d, b);
    }
    static void hold(EntityDragonBase d, Bed b) {
        Vec3 p = spot(d, b);
        d.setNoGravity(true);
        d.noPhysics = true;                     // no pushing each other apart
        d.setPos(p.x, p.y, p.z);
        d.setDeltaMovement(Vec3.ZERO);
        d.fallDistance = 0;
        d.setOnGround(true);
        d.setYRot(b.m.getYRot()); d.yBodyRot = b.m.yBodyRot; d.yHeadRot = b.m.yBodyRot;
        if (!d.isSleeping()) d.setInSittingPose(true);
        long now = d.level().getGameTime();
        if (now >= b.resend) {
            b.resend = now + 500;
            Acts.play(d, b.act(), 30f, 0, b.m);
            if (b.m.isSleeping()) Acts.play(b.m, b.top ? Acts.SLEEP_UNDER : Acts.SLEEP_TUCK, 30f, 0, d);   // the other makes room: flatter, or its wing tucked in
        }
    }
    /** up again: gravity back, off the other's back onto the ground beside it */
    static void release(EntityDragonBase d, boolean wake) {
        Bed b = BEDS.remove(d);
        Orders.tag(d).remove("pairSleep");
        d.setNoGravity(false);
        d.noPhysics = false;
        NEXT_SLEEP.put(d, d.level().getGameTime() + Num.sono_espera);
        if (b == null) return;
        if (b.top) { Vec3 g = beside(d, b.m, b.side, 0.55); d.setPos(g.x, g.y, g.z); }
        Acts.play(d, Acts.SLEEP_END, 0, 0);
        if (b.m.isAlive() && !b.m.isRemoved()) Acts.play(b.m, Acts.SLEEP_END, 0, 0);
        if (wake) d.setInSittingPose(false);
    }
    static void keep(EntityDragonBase d, Bed b) {
        EntityDragonBase m = b.m;
        boolean mateHere = m.isAlive() && !m.isRemoved() && m.level() == d.level() && !m.isVehicle();
        if (!mateHere || !m.isSleeping() || !free(d) || d.hurtTime > 0 || d.getTarget() != null) {
            release(d, !mateHere || !m.isSleeping() || d.hurtTime > 0 || d.getTarget() != null);
            return;
        }
        hold(d, b);
    }

    /**
     * Its partner asleep (and it asleep too): it gets up, walks to it and lies down on its back or against it.
     * Run from the tick (not a goal: Ice and Fire holds a sleeping dragon's goals and pathing), walking straight there.
     */
    static final class Walk { final EntityDragonBase m; final boolean top; final int side; final long until; Vec3 last; int stuck;
        Walk(EntityDragonBase m, boolean top, int side, long until) { this.m = m; this.top = top; this.side = side; this.until = until; } }
    private static final Map<EntityDragonBase, Walk> WALKS = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    static boolean walking(EntityDragonBase d) { return WALKS.containsKey(d); }

    static EntityDragonBase sleepPartner(EntityDragonBase d) {
        if (!d.isSleeping() || bedded(d) || walking(d) || !d.isAlive() || d.isModelDead() || d.isVehicle() || d.isPassenger() || d.isInWater()
                || Goals.air(d) || Rest.resting(d) || Grapple.locked(d) || d.isTame() && d.getCommand() == 2) return null;
        if (!free(d)) return null;                    // told to stay (sitting, following): keep would let it go again at once
        EntityDragonBase o = Roars.mate(d);
        if (o == null || !o.isSleeping() || bedded(o) || walking(o) || o.level() != d.level() || o.isVehicle() || o.isInWater() || o.isModelDead()) return null;
        // waiting before trying again, unless they ended up asleep right by each other: then they go on into a pose
        // with contact (never asleep side by side without touching)
        Long n = NEXT_SLEEP.get(d);
        boolean close = d.distanceTo(o) < (d.getBbWidth() + o.getBbWidth()) * 1.2 + 3;
        if (n != null && n > d.level().getGameTime() && !close) return null;
        long now = d.level().getGameTime();
        Long sw = SWAP.get(d), swo = SWAP.get(o);
        boolean go = sw != null && sw > now || !(swo != null && swo > now) && (alike(d, o)
                ? (d.getUUID().compareTo(o.getUUID()) < 0) == ((d.level().getDayTime() / 24000L) % 2 == 0)   // alike: one night one goes, the next the other
                : mover(d, o));
        if (!go || o.distanceTo(d) > Num.sono_juntar_distancia) return null;
        SWAP.remove(d);
        return o;
    }
    static void startWalk(EntityDragonBase d, EntityDragonBase m) {
        boolean top = mayTop(d, m) && (!sideFits(d, m) || d.getRandom().nextFloat() < Num.sono_em_cima_chance);   // the smaller on its back or against it: chance, when both can
        WALKS.put(d, new Walk(m, top, -1, d.level().getGameTime() + Num.sono_desistir));     // always on its right: where its head curls in its sleep
        d.setInSittingPose(false);
    }
    static void stopWalk(EntityDragonBase d, boolean sleepHere) {
        Walk w = WALKS.remove(d);
        NEXT_SLEEP.put(d, d.level().getGameTime() + Num.sono_espera);
        if (sleepHere && w != null && w.m.isAlive() && w.m.isSleeping()) d.setInSittingPose(true);
    }
    /**
     * couldn't walk the last of the way: near it, it lies down against it all the same; far off it stays up (asleep
     * beside the other without touching it is never how they sleep)
     */
    static void giveUp(EntityDragonBase d, Walk w) {
        WALKS.remove(d);
        if (d.distanceTo(w.m) < (d.getBbWidth() + w.m.getBbWidth()) * 1.5 + 4) { settle(d, w.m, w.top, w.side); return; }
        NEXT_SLEEP.put(d, d.level().getGameTime() + Num.sono_espera);
    }
    /** a step toward its place beside the sleeper, every tick, kept awake meanwhile */
    static void walk(EntityDragonBase d, Walk w) {
        EntityDragonBase m = w.m;
        long now = d.level().getGameTime();
        if (!m.isAlive() || m.isRemoved() || !m.isSleeping() || m.level() != d.level() || d.getTarget() != null || d.isVehicle() || d.hurtTime > 0) { stopWalk(d, false); return; }
        if (d.isSleeping()) d.setInSittingPose(false);
        if (Posture.changing(d)) { w.last = null; w.stuck = 0; return; }   // getting up first: only then it turns and walks (not counted as stuck)
        if (now > w.until) { giveUp(d, w); return; }
        Vec3 g = beside(d, m, w.side, w.top ? 0.5 : Num.sono_lado_encosto);
        Vec3 to = new Vec3(g.x - d.getX(), 0, g.z - d.getZ());
        double dist = to.length();
        double reach = w.top ? 1.0 + d.getBbWidth() * 0.3 : 1.0 + (d.getBbWidth() + m.getBbWidth()) * 0.2;
        boolean against = Math.sqrt(d.distanceToSqr(m.getX(), d.getY(), m.getZ())) < (d.getBbWidth() + m.getBbWidth()) * 0.5 + 1.0;
        if (dist < reach || against) {
            WALKS.remove(d);
            settle(d, m, w.top, w.side);
            return;
        }
        double sp = Math.min(dist, 0.12 + 0.02 * Stride.size(d));
        float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90f;
        yaw = d.getYRot() + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - d.getYRot()), -8f, 8f);
        d.setYRot(yaw); d.yBodyRot = yaw; d.yHeadRot = yaw;
        d.getNavigation().stop();
        d.move(net.minecraft.world.entity.MoverType.SELF, to.scale(sp / dist).add(0, d.onGround() ? 0 : -0.3, 0));
        if (w.last != null && d.position().distanceToSqr(w.last) < 0.0004) { if (++w.stuck > 40) { giveUp(d, w); return; } } else w.stuck = 0;
        w.last = d.position();
    }

    // ---------------------------------------------------------------- room between them
    /** never through each other: closer than their bodies allow, it moves itself off (each of the two does) */
    static void space(EntityDragonBase d) {
        if (bedded(d) || walking(d) || Dance.dancing(d) || Grapple.locked(d) || d.isSleeping() || d.isPassenger() || !d.isAlive() || NUZZLED.containsKey(d)) return;
        EntityDragonBase m = Roars.mate(d);
        if (m == null || m.level() != d.level() || m.isSleeping() || bedded(m) || walking(m) || Dance.dancing(m) || NUZZLED.containsKey(m) || m.isPassenger()) return;   // only both awake
        double need = (d.getBbWidth() + m.getBbWidth()) * 0.5 * Num.par_distancia_min;
        boolean air = Goals.air(d) && Goals.air(m);
        Vec3 away = d.position().subtract(m.position());
        if (!air) away = away.multiply(1, 0, 1);
        if (!air && Math.abs(d.getY() - m.getY()) > Math.max(d.getBbHeight(), m.getBbHeight())) return;    // one over the other on a slope: not touching
        double dist = away.length();
        if (dist >= need) return;
        if (dist < 1e-3) away = new Vec3(d.getUUID().getLeastSignificantBits() > m.getUUID().getLeastSignificantBits() ? 1 : -1, 0, 0); else away = away.scale(1 / dist);
        double k = Math.min(0.4, (need - dist) * 0.25 + 0.05);
        d.move(net.minecraft.world.entity.MoverType.SELF, away.scale(k));
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { Safe.run("Pair.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide) return;
            Bed b = BEDS.get(d);
            if (b != null) { keep(d, b); return; }
            if (Nuzzle.still(d)) return;                                          // face to face in a head bump: not a step
            Walk w = WALKS.get(d);
            if (w != null) { walk(d, w); return; }
            if (d.tickCount % 2 == 0) space(d);
            { EntityDragonBase mm = Roars.mate(d); if (mm != null && Grapple.partner(mm) != null) help(d, mm); }   // its partner in a hold: it comes in at once
            if (d.tickCount % 20 != 11) return;
            if (Orders.tag(d).getBoolean("pairSleep")) release(d, false);     // was lying with its partner when the world was saved
            EntityDragonBase sp = sleepPartner(d);
            if (sp != null) { startWalk(d, sp); return; }
            EntityDragonBase m = Roars.mate(d);
            if (m == null) return;
            help(d, m);
            if (Dance.dancing(d)) return;
            if (d.getTarget() == null && !Territory.busy(d)) call(d, m, d.level().getGameTime());
            Dance.maybeStart(d, m);
        }
    }

    // ---------------------------------------------------------------- the younger keeps with the older
    /** both left to wander: the younger stays near the older, walking or flying after it */
    static final class FollowMate extends Goal {
        final EntityDragonBase d;
        int repath;
        FollowMate(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE)); }
        private static final java.util.Set<EntityDragonBase> ON = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new WeakHashMap<>()));
        /** keeping with its partner just now (its speed and way are the partner's, not its own) */
        static boolean following(EntityDragonBase d) { return ON.contains(d); }

        EntityDragonBase leader() {
            EntityDragonBase m = Roars.mate(d);
            if (m == null || !m.isAlive() || m.isModelDead() || m.level() != d.level()) return null;
            if (called(d)) return d.isTame() && d.isOrderedToSit() ? null : m;    // called along with the gentle roar: it comes, whatever their ages
            if (m.getAgeInDays() <= d.getAgeInDays()) return null;                 // it is the older one (or the same age)
            if (d.isTame() && !wandering(d) || m.isTame() && !wandering(m)) return null;
            return m;
        }
        double keep(EntityDragonBase m) { return (d.getBbWidth() + m.getBbWidth()) * 0.6 + Num.segue_distancia_folga; }
        long from, until;                                              // its turn of keeping with the other (each goes its own way the rest of the time)
        boolean turn() {
            long now = d.level().getGameTime();
            if (now >= from && now > until) {                          // a new turn: when, and for how long
                if (until > 0) from = now + Num.segue_pausa_min + d.getRandom().nextInt(Math.max(1, Num.segue_pausa_variacao));
                else from = now + d.getRandom().nextInt(Math.max(1, Num.segue_pausa_min));
                until = from + Num.segue_vez_min + d.getRandom().nextInt(Math.max(1, Num.segue_vez_variacao));
            }
            return now >= from && now <= until;
        }

        @Override public boolean canUse() {
            if (!d.isAlive() || d.isVehicle() || d.isPassenger() || d.isSleeping() || Acts.locked(d) || Grapple.locked(d) || d.getTarget() != null
                    || Goals.Flee.fleeing(d) || Dance.dancing(d) || walking(d) || bedded(d) || d.tickCount % 10 != 0) return false;
            EntityDragonBase m = leader();
            if (m == null) return false;
            double dist = m.distanceTo(d);
            return dist > Num.segue_longe || (called(d) || turn()) && dist > keep(m);   // far off: it always comes back toward the other
        }
        @Override public boolean canContinueToUse() {
            EntityDragonBase m = leader();
            return m != null && d.getTarget() == null && !d.isVehicle() && !d.isSleeping() && !Acts.locked(d) && !Grapple.locked(d) && !walking(d) && !Dance.dancing(d)
                    && m.distanceTo(d) > keep(m) * 0.7 && (called(d) || turn() || m.distanceTo(d) > Num.segue_longe * 0.6);
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { repath = 0; ON.add(d); }
        @Override public void stop() { d.getNavigation().stop(); ON.remove(d); }

        @Override public void tick() {
            EntityDragonBase m = leader();
            if (m == null) return;
            double keep = keep(m);
            double dx = m.getX() - d.getX(), dz = m.getZ() - d.getZ(), flat = Math.sqrt(dx * dx + dz * dz);
            boolean leaderAir = Goals.air(m);
            if (leaderAir || flat > Num.segue_voar_distancia && d.isAllowedToTriggerFlight()) {
                // in the air after it: a little behind and to the side, at its height
                Vec3 back = flat > 1e-3 ? new Vec3(-dx / flat, 0, -dz / flat) : Vec3.ZERO;
                Vec3 at = m.position().add(back.scale(keep)).add(0, leaderAir ? 0 : 6, 0);
                Vec3 lv = m.getDeltaMovement();
                Goals.flyTo(d, at);
                // as fast as the leader, whatever their sizes: the gap closes with a push on top of its own flight
                Vec3 gap = at.subtract(d.position());
                double g = gap.length();
                if (Goals.air(d) && g > 2.0) d.move(net.minecraft.world.entity.MoverType.SELF, gap.scale(Math.min(Num.segue_alcance_extra, (g - 2.0) * 0.05 + lv.length() * 0.5) / g));
                return;
            }
            if (Goals.air(d)) {
                // the leader is on the ground: down beside it
                double k = flat > 1e-3 ? Math.max(0, flat - keep) / flat : 0;
                Vec3 spot = Orders.ground(d, d.getX() + dx * k, d.getZ() + dz * k);
                if (d.getY() - spot.y > 3) Goals.flyTo(d, spot.add(0, 1.5, 0)); else Goals.land(d);
                return;
            }
            if (d.getNavigation().isDone() || --repath <= 0) {
                // to a spot just behind it on its side, not into it
                double k = flat > 1e-3 ? Math.max(0, flat - keep) / flat : 0;
                d.getNavigation().moveTo(d.getX() + dx * k, m.getY(), d.getZ() + dz * k, flat > keep + Num.segue_correr_distancia ? 1.3 : 1.0);
                repath = 20;
            }
        }
    }

    // ---------------------------------------------------------------- a head bump between them
    private static final Map<EntityDragonBase, Long> NEXT_NUZZLE = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Long> NUZZLED = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // being bumped, until

    static boolean calm(EntityDragonBase x) {
        return x.isAlive() && !x.isModelDead() && !x.isVehicle() && !x.isPassenger() && !x.isSleeping() && !Goals.air(x) && x.onGround()
                && x.getTarget() == null && !x.isOrderedToSit() && !Territory.busy(x) && !Goals.Flee.fleeing(x) && !Orders.toNest(x);
    }

    /**
     * Now and then one walks up to its partner and bumps its forehead into the other's head, like a cat. Close in size,
     * both then walk on past each other rubbing their necks together; otherwise it is just the bump.
     */
    private static final java.util.Set<EntityDragonBase> NUZZLING = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new WeakHashMap<>()));
    /** on its way to (or in) a head bump with its partner */
    static boolean nuzzling(EntityDragonBase d) { return NUZZLING.contains(d) || NUZZLED.containsKey(d); }
    static final class Nuzzle extends Goal {
        /** the two of them, standing still face to face, until */
        private static final Map<EntityDragonBase, Object[]> STILL = java.util.Collections.synchronizedMap(new WeakHashMap<>());
        static void hold(EntityDragonBase x, EntityDragonBase other, long until) { STILL.put(x, new Object[]{other, until}); }
        /** held for the bump: no walking, no sliding, the face kept on the other's face */
        static boolean still(EntityDragonBase x) {
            Object[] h = STILL.get(x);
            if (h == null) return false;
            EntityDragonBase o = (EntityDragonBase) h[0];
            if (x.level().getGameTime() > (Long) h[1] || !o.isAlive() || !x.onGround() || x.getTarget() != null || x.isVehicle()) { STILL.remove(x); return false; }
            x.getNavigation().stop();
            Vec3 v = x.getDeltaMovement(); x.setDeltaMovement(0, v.y, 0);
            // a fixed meeting point, scaled to their sizes: each eases its half of the way to forehead-to-forehead
            Vec3 to = new Vec3(o.getX() - x.getX(), 0, o.getZ() - x.getZ());
            double dist = to.length(), want = gap(x, o);
            if (dist > 1e-3 && Math.abs(dist - want) > 0.05)
                x.move(net.minecraft.world.entity.MoverType.SELF, to.scale(Math.max(-0.15, Math.min(0.15, (dist - want) * 0.1)) / dist));
            face(x, o);
            x.getLookControl().setLookAt(o.getX(), o.getEyeY(), o.getZ(), 30, 30);
            return true;
        }
        final EntityDragonBase d;
        EntityDragonBase m;
        int phase, t; boolean rub; long until;
        Nuzzle(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            long now = d.level().getGameTime();
            Long next = NEXT_NUZZLE.get(d);
            if (next == null) { NEXT_NUZZLE.put(d, now + Num.cabecada_primeira + d.getRandom().nextInt(Math.max(1, Num.cabecada_intervalo_variacao))); return false; }
            if (now < next || d.tickCount % 10 != 3 || Dance.dancing(d) || walking(d) || bedded(d)) return false;
            Long bumped = NUZZLED.get(d);
            if (bumped != null && bumped > now) return false;
            EntityDragonBase o = Roars.mate(d);
            if (o == null || !calm(d) || !calm(o) || Acts.locked(d) || Acts.locked(o) || o.distanceTo(d) > Num.cabecada_distancia + d.getBbWidth()) return false;
            m = o;
            return true;
        }
        @Override public boolean canContinueToUse() {
            if (m == null || !m.isAlive() || d.level().getGameTime() > until) return false;
            return phase == 1 || calm(d) && calm(m);
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() {
            long now = d.level().getGameTime();
            phase = 0; t = 0; until = now + 300;
            long next = now + Num.cabecada_intervalo_min + d.getRandom().nextInt(Math.max(1, Num.cabecada_intervalo_variacao));
            NEXT_NUZZLE.put(d, next); NEXT_NUZZLE.put(m, next);      // one bump for the two of them
            NUZZLED.put(m, until);
            NUZZLING.add(d);
        }
        @Override public void stop() { NUZZLING.remove(d); stop$(); }
        void stop$() { d.getNavigation().stop(); if (m != null) { NUZZLED.remove(m); STILL.remove(m); } STILL.remove(d); m = null; }

        /** face to face, the foreheads meeting between them: each head sticks out this far ahead of its middle */
        static double gap(EntityDragonBase a, EntityDragonBase b) { return Math.max((a.getBbWidth() + b.getBbWidth()) * 0.5 + 0.5, (Combat.bpu(a) + Combat.bpu(b)) * 22 + 0.4); }
        double touch() { return gap(d, m); }

        /** which act, with the other on its left or right */
        static int act(EntityDragonBase x, EntityDragonBase other, boolean rub) {
            float f = x.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
            double lx = Math.cos(f), lz = Math.sin(f);                    // its left
            boolean left = (other.getX() - x.getX()) * lx + (other.getZ() - x.getZ()) * lz >= 0;
            return rub ? (left ? Acts.NUZZLE_RUB : Acts.NUZZLE_RUB_R) : (left ? Acts.NUZZLE : Acts.NUZZLE_R);
        }
        static void face(EntityDragonBase x, EntityDragonBase other) {
            float yaw = (float) (Math.atan2(other.getZ() - x.getZ(), other.getX() - x.getX()) * 180 / Math.PI) - 90f;
            x.setYRot(yaw); x.yBodyRot = yaw; x.yHeadRot = yaw;
        }
        /** after the bump: walking on ahead, past the other */
        static void walkOn(EntityDragonBase x, EntityDragonBase other) {
            Vec3 ahead = Vec3.directionFromRotation(0, x.yBodyRot).scale(x.getBbWidth() + other.getBbWidth() + 2);
            Vec3 at = x.position().add(ahead);
            x.getNavigation().moveTo(at.x, at.y, at.z, Num.cabecada_esfregar_velocidade);
        }

        @Override public void tick() {
            if (m == null) return;
            d.getLookControl().setLookAt(m, 30, 30);
            if (phase == 0) {
                double flat = Math.sqrt(d.distanceToSqr(m.getX(), d.getY(), m.getZ()));
                if (flat <= touch()) {
                    d.getNavigation().stop();
                    face(d, m);
                    rub = false;                                   // for now head with head only (Victor)
                    // head with head: both stop, turn their faces to each other and bump, and stay there a moment
                    until = d.level().getGameTime() + (long) (Acts.length(Acts.NUZZLE, 0) * 20) + Num.cabecada_parados;
                    Acts.play(d, act(d, m, false), 0, 0, m);
                    hold(d, m, until);
                    if (!Acts.locked(m) && calm(m)) { m.getNavigation().stop(); face(m, d); Acts.play(m, act(m, d, false), 0, 0, d); hold(m, d, until); }
                    phase = 1; t = 0;
                    NUZZLED.put(m, until);
                } else if (d.getNavigation().isDone() || d.tickCount % 20 == 0) {
                    Vec3 toD = d.position().subtract(m.position()).multiply(1, 0, 1);
                    Vec3 spot = m.position().add(toD.lengthSqr() > 1e-4 ? toD.normalize().scale(touch() - 0.5) : Vec3.ZERO);
                    d.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.8);
                }
                return;
            }
            still(d);                                              // the goal holds it too (its own tick may come first)
            // the bump done (about 0.9 s): close in size, both walk on past each other rubbing necks
            if (++t == 18 && rub) { STILL.remove(d); STILL.remove(m); walkOn(d, m); walkOn(m, d); }
        }
    }

    // ---------------------------------------------------------------- asking together
    /** one of the pair started asking its owner to be stroked: the partner asks its own owner too */
    static void asked(EntityDragonBase d) {
        EntityDragonBase m = Roars.mate(d);
        if (m != null && m.isTame() && !m.isSleeping()) Goals.Ask.nudge(m);
    }
}
