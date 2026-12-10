package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * In the air, what is too small to wrestle (a much younger dragon, a beast) but too big to die of one blow is taken
 * in the hind talons: carried under the body, shaken and raked, then let go: it falls (a dragon tumbles all the way
 * down and lies stunned where it lands) and, if it can, runs from its attacker afterwards.
 */
public final class Talons {
    private Talons() {}

    static final class Held {
        final EntityDragonBase d; final LivingEntity t; final long start;
        Held(EntityDragonBase d, LivingEntity t, long start) { this.d = d; this.t = t; this.start = start; }
    }
    private static final List<Held> HELD = new ArrayList<>();
    static final int HOLD_TICKS = 55;

    public static boolean held(Entity e) { for (Held h : HELD) if (h.t == e) return true; return false; }
    static boolean holding(Entity d) { for (Held h : HELD) if (h.d == d) return true; return false; }

    /** too small to wrestle in the air, too big to die of one blow (never a player) */
    static boolean snatchable(EntityDragonBase d, LivingEntity t) {
        if (t instanceof Player || t.isPassenger() || held(t) || holding(t) || Combat.fatal(d, t)) return false;
        if (t instanceof EntityDragonBase o) return !Grapple.locked(o) && Stride.size(o) < Stride.size(d) * 0.6f;
        double mine = d.getBbWidth() * d.getBbWidth() * d.getBbHeight(), its = t.getBbWidth() * t.getBbWidth() * t.getBbHeight();
        return its * 2.5 < mine;
    }

    /** the talons strike: the nearest thing in reach that can be carried off is taken; false if there is none */
    static boolean grab(EntityDragonBase d) {
        if (holding(d) || !(d.isFlying() || d.isHovering())) return false;
        AABB box = Combat.front(d, 0.9f, 1.4f).move(0, -d.getBbHeight() * 0.4, 0).expandTowards(0, -d.getBbHeight() * 0.8, 0);
        LivingEntity best = null; double bd = Double.MAX_VALUE;
        for (LivingEntity t : Combat.foes(d, box)) {
            if (!snatchable(d, t)) continue;
            double dd = t.distanceToSqr(d);
            if (dd < bd) { bd = dd; best = t; }
        }
        if (best == null) return false;
        take(d, best);
        return true;
    }

    static void take(EntityDragonBase d, LivingEntity t) {
        HELD.add(new Held(d, t, d.level().getGameTime()));
        Combat.hit(d, t, 0.8f, 0, 0, Vec3.ZERO, true);
        if (!(t instanceof EntityDragonBase)) Ragdoll.send(t, HOLD_TICKS, true);
        d.level().playSound(null, t.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 2f, 0.6f);
        if (d.getPassengers().isEmpty() == false && d.getPassengers().get(0) instanceof Player p)
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.talons.taken", t.getDisplayName()), true);
    }

    static void tick() {
        for (int i = HELD.size() - 1; i >= 0; i--) {
            Held h = HELD.get(i);
            EntityDragonBase d = h.d;
            LivingEntity t = h.t;
            long k = d.level().getGameTime() - h.start;
            boolean air = d.isFlying() || d.isHovering();
            if (!d.isAlive() || d.isRemoved() || !t.isAlive() || t.isRemoved() || t.level() != d.level() || !air || k > HOLD_TICKS) {
                HELD.remove(i);
                if (t.isAlive() && !t.isRemoved()) drop(d, t);
                continue;
            }
            // under the body, in the hind talons, shaken side to side
            float b = Combat.bpu(d);
            Vec3 f = Combat.fwd(d), side = new Vec3(-f.z, 0, f.x);
            double swing = Math.sin(k * 0.7) * 3 * b;
            Vec3 at = d.position().add(f.scale(4 * b)).add(side.scale(swing)).add(0, -t.getBbHeight() * 0.85 + 2 * b, 0);
            if (t instanceof EntityDragonBase o) { o.setFlying(false); o.setHovering(false); o.getNavigation().stop(); }
            t.teleportTo(at.x, at.y, at.z);
            t.setDeltaMovement(d.getDeltaMovement());
            t.fallDistance = 0;
            if (k % 14 == 7) {                                   // a rake of the talons
                Acts.play(d, Acts.CLAWS, 0, 0);
                Combat.hit(d, t, 0.5f, 0, 0, Vec3.ZERO, true);
            }
        }
    }

    /** let go: it falls; a dragon tumbles all the way down (stunned where it lands) and runs once it is up */
    static void drop(EntityDragonBase d, LivingEntity t) {
        t.invulnerableTime = 0;
        Combat.hit(d, t, 0.6f, 0, 0, Vec3.ZERO);
        if (!t.isAlive()) return;
        Vec3 f = Combat.fwd(d);
        t.setDeltaMovement(d.getDeltaMovement().scale(0.6).add(f.scale(0.3)).add(0, -0.4, 0));
        t.hurtMarked = true;
        if (t instanceof EntityDragonBase o) {
            Grapple.knockDown(o);
            if (o.getPassengers().isEmpty()) Goals.Flee.from(o, d, 900);
        } else Ragdoll.send(t, 50, false);
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(ServerTickEvent.Post e) { dev.iafvivo.Safe.run("Talons.tick", () -> tick$(e)); }
        static void tick$(ServerTickEvent.Post e) { Talons.tick(); }
    }
}
