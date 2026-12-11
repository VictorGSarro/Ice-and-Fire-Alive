package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.ai.DragonAIWander;
import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Where it goes on its own, in place of Ice and Fire's wandering: somewhere open and level, as far as its size takes it.
 * A hatchling pads about here and there; a huge one may walk or fly off a long way because it felt like it, and
 * later comes back toward its home. Far off, or through thick trees and tight places, it flies; near and open, it walks.
 */
final class Roam extends Goal {
    private static final Map<EntityDragonBase, Vec3> GOING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** flying in to land where it was going: nothing should push it on past */
    static boolean arriving(EntityDragonBase d) {
        Vec3 t = GOING.get(d);
        return t != null && (d.isFlying() || d.isHovering()) && flat(d, t) < 32 + d.getBbWidth();
    }

    /** Ice and Fire's own wandering taken out, this one put in its place */
    static void replace(EntityDragonBase d) {
        int prio = 7;
        for (WrappedGoal g : java.util.List.copyOf(d.goalSelector.getAvailableGoals()))
            if (g.getGoal() instanceof DragonAIWander) { prio = g.getPriority(); d.goalSelector.removeGoal(g.getGoal()); }
        d.goalSelector.addGoal(prio, Safe.wrap(new Roam(d)));
    }

    final EntityDragonBase d;
    Vec3 to; boolean fly, up; long until, since;
    Roam(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE)); }

    static double flat(EntityDragonBase d, Vec3 p) { double x = p.x - d.getX(), z = p.z - d.getZ(); return Math.sqrt(x * x + z * z); }

    boolean free() {
        return d.isAlive() && !d.isModelDead() && !d.isVehicle() && !d.isPassenger() && !d.isSleeping() && !d.isOrderedToSit()
                && (!d.isTame() || Pair.wandering(d)) && d.getTarget() == null && !Pair.bedded(d) && !Pair.walking(d)
                && !Dance.dancing(d) && !Grapple.locked(d) && !Acts.locked(d) && !Posture.changing(d) && !Goals.Flee.fleeing(d) && !Territory.busy(d)
                && !d.isInWater();
    }
    boolean mayFly() { return d.isAllowedToTriggerFlight() && !(d.isTame() && Orders.wander(d) == Orders.WANDER_WALK); }
    /** how far it goes, by its size */
    double reach() { return Num.vagar_raio_min + Stride.size(d) * Num.vagar_raio_por_tamanho; }

    @Override public boolean canUse() {
        if (!d.onGround() || !free() || d.getRandom().nextInt(Math.max(1, Num.vagar_pausa)) != 0) return false;
        double r = reach();
        // around home when it has one (gone far, it heads back that way); otherwise around where it is
        Vec3 c = d.position();
        if (d.hasHomePosition && d.homePos != null) {
            Vec3 h = Vec3.atBottomCenterOf(d.homePos.getPosition());
            if (h.distanceTo(c) > r * 0.6) c = h;
        }
        var rnd = d.getRandom();
        for (int i = 0; i < 16; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, k = r * (0.35 + 0.65 * rnd.nextDouble());
            int x = Mth.floor(c.x + Math.cos(a) * k), z = Mth.floor(c.z + Math.sin(a) * k);
            if (!d.level().hasChunkAt(new BlockPos(x, 0, z))) continue;
            int y = d.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            if (!Ground.fits(d, p)) continue;
            to = Vec3.atBottomCenterOf(p);
            double dist = flat(d, to);
            fly = mayFly() && (dist > Math.max(Num.vagar_andar_ate, r * 0.4) || Math.abs(y - d.getY()) > 8);
            if (!fly && Math.abs(y - d.getY()) > 8) continue;           // a cliff away on foot: somewhere else
            return true;
        }
        return false;
    }
    @Override public boolean canContinueToUse() {
        if (to == null || d.level().getGameTime() > until || d.isSleeping() || d.isVehicle() || d.getTarget() != null || Acts.locked(d)
                || Dance.dancing(d) || Grapple.locked(d) || Goals.Flee.fleeing(d)) return false;
        if (fly) return up ? Goals.air(d) : d.level().getGameTime() - since < 60;   // until it is down again
        return !d.getNavigation().isDone();
    }
    @Override public void start() {
        until = d.level().getGameTime() + (fly ? Num.vagar_tempo_voando : Num.vagar_tempo_andando);
        since = d.level().getGameTime(); up = false;
        GOING.put(d, to);
        if (fly && !steer()) fly = false;                              // can't take off just now: on foot
        if (!fly) d.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
    }
    @Override public void stop() { GOING.remove(d); to = null; }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    /** up over everything between, down onto the spot at the end */
    boolean steer() {
        double dist = flat(d, to);
        double high = to.y;
        for (int i = 1; i <= 6; i++) {                                    // the ground ahead on the way
            Vec3 p = d.position().lerp(to, i / 6.0);
            high = Math.max(high, d.level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(p.x), Mth.floor(p.z)));
        }
        // never flat for long: it rises and sinks in long, slow waves on the way
        double wave = 7 * Math.sin((d.level().getGameTime() + d.getId() * 37L) * 2 * Math.PI / 400.0);
        double cruise = high + 10 + Stride.size(d) * 2 + Math.max(-4, wave);
        double y = dist < 24 + d.getBbWidth() ? to.y + 1.5 : cruise;
        return Goals.flyTo(d, new Vec3(to.x, y, to.z));
    }

    @Override public void tick() {
        if (!fly) return;
        if (!Goals.air(d)) return;
        up = true;
        double dist = flat(d, to);
        if (dist < 3 + d.getBbWidth() * 0.5 && d.getY() - to.y < 3 + d.getBbHeight()) { Goals.land(d); return; }   // there: down
        if (d.tickCount % 20 == 0) steer();                               // Ice and Fire would pick its own way: kept on this one
    }
}
