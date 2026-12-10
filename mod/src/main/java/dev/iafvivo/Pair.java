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
 * - one fighting a dragon: the other always comes to help, however far, as long as it is loaded.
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
            if (air && d.distanceTo(f) < Grapple.reach(d, f) * 1.5) { Grapple.join(d, f); return; }
            Goals.flyTo(d, f.position().add(0, f.getBbHeight() + 4, 0));
            return;
        }
        // far off: it flies there
        if (d.distanceTo(f) > Num.par_briga_voar_distancia + d.getBbWidth()) Goals.flyTo(d, f.position().add(0, f.getBbHeight() + Num.par_briga_voar_altura, 0));
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { Safe.run("Pair.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || d.tickCount % 20 != 11) return;
            EntityDragonBase m = Roars.mate(d);
            if (m == null) return;
            help(d, m);
            if (d.getTarget() == null && !Territory.busy(d)) call(d, m, d.level().getGameTime());
        }
    }

    // ---------------------------------------------------------------- the younger keeps with the older
    /** both left to wander: the younger stays near the older, walking or flying after it */
    static final class FollowMate extends Goal {
        final EntityDragonBase d;
        int repath;
        FollowMate(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE)); }

        EntityDragonBase leader() {
            EntityDragonBase m = Roars.mate(d);
            if (m == null || !m.isAlive() || m.isModelDead() || m.level() != d.level()) return null;
            if (m.getAgeInDays() <= d.getAgeInDays()) return null;                 // it is the older one (or the same age)
            if (d.isTame() && !wandering(d) || m.isTame() && !wandering(m)) return null;
            return m;
        }
        double keep(EntityDragonBase m) { return (d.getBbWidth() + m.getBbWidth()) * 0.6 + Num.segue_folga; }

        @Override public boolean canUse() {
            if (!d.isAlive() || d.isVehicle() || d.isPassenger() || d.isSleeping() || Acts.locked(d) || Grapple.locked(d) || d.getTarget() != null
                    || Goals.Flee.fleeing(d)) return false;
            EntityDragonBase m = leader();
            return m != null && m.distanceTo(d) > keep(m);
        }
        @Override public boolean canContinueToUse() {
            EntityDragonBase m = leader();
            return m != null && d.getTarget() == null && !d.isVehicle() && !d.isSleeping() && !Acts.locked(d) && !Grapple.locked(d)
                    && m.distanceTo(d) > keep(m) * 0.7;
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { repath = 0; }
        @Override public void stop() { d.getNavigation().stop(); }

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
                Goals.flyTo(d, at);
                return;
            }
            if (Goals.air(d)) {
                // the leader is on the ground: down beside it
                double k = flat > 1e-3 ? Math.max(0, flat - keep) / flat : 0;
                Vec3 spot = Orders.ground(d, d.getX() + dx * k, d.getZ() + dz * k);
                if (d.getY() - spot.y > 3) Goals.flyTo(d, spot.add(0, 1.5, 0)); else Goals.land(d);
                return;
            }
            if (d.getNavigation().isDone() || --repath <= 0) { d.getNavigation().moveTo(m, flat > keep + Num.segue_correr_distancia ? 1.3 : 1.0); repath = 20; }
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
    static final class Nuzzle extends Goal {
        final EntityDragonBase d;
        EntityDragonBase m;
        int phase, t; boolean rub; long until;
        Nuzzle(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() {
            long now = d.level().getGameTime();
            Long next = NEXT_NUZZLE.get(d);
            if (next == null) { NEXT_NUZZLE.put(d, now + Num.cabecada_primeira + d.getRandom().nextInt(Math.max(1, Num.cabecada_intervalo_variacao))); return false; }
            if (now < next || d.tickCount % 10 != 3) return false;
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
        }
        @Override public void stop() { d.getNavigation().stop(); if (m != null) NUZZLED.remove(m); m = null; }

        double touch() { return (d.getBbWidth() + m.getBbWidth()) * 0.5 + d.getBbWidth() * 0.35 + 1.0; }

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
                    float big = Math.max(Stride.size(d), Stride.size(m)), small = Math.max(0.3f, Math.min(Stride.size(d), Stride.size(m)));
                    rub = big / small <= Num.cabecada_esfregar_razao;
                    // a little off the other's head, so the bump lands on its cheek and they can slide past
                    d.setYRot(d.getYRot() + (d.getRandom().nextBoolean() ? 22f : -22f)); d.yBodyRot = d.getYRot();
                    Acts.play(d, act(d, m, rub), 0, 0, m);
                    if (rub && !Acts.locked(m)) { m.getNavigation().stop(); face(m, d); Acts.play(m, act(m, d, true), 0, 0, d); }
                    phase = 1; t = 0;
                    until = d.level().getGameTime() + (long) (Acts.length(rub ? Acts.NUZZLE_RUB : Acts.NUZZLE, 0) * 20) + 5;
                    NUZZLED.put(m, until);
                } else if (d.getNavigation().isDone() || d.tickCount % 20 == 0) {
                    Vec3 toD = d.position().subtract(m.position()).multiply(1, 0, 1);
                    Vec3 spot = m.position().add(toD.lengthSqr() > 1e-4 ? toD.normalize().scale(touch() - 0.5) : Vec3.ZERO);
                    d.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.8);
                }
                return;
            }
            // the bump done (about 0.9 s): close in size, both walk on past each other rubbing necks
            if (++t == 18 && rub) { walkOn(d, m); walkOn(m, d); }
        }
    }

    // ---------------------------------------------------------------- asking together
    /** one of the pair started asking its owner to be stroked: the partner asks its own owner too */
    static void asked(EntityDragonBase d) {
        EntityDragonBase m = Roars.mate(d);
        if (m != null && m.isTame() && !m.isSleeping()) Goals.Ask.nudge(m);
    }
}
