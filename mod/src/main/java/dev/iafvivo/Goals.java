package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;

/** The staff's orders carried out: going to the nest, following at a chosen distance, fleeing. */
final class Goals {
    private Goals() {}

    static boolean free(EntityDragonBase d) {
        return d.isTame() && d.isAlive() && !d.isVehicle() && !d.isPassenger() && !d.isSleeping() && !Acts.locked(d) && !d.isModelDead();
    }
    static boolean air(EntityDragonBase d) { return d.isFlying() || d.isHovering(); }

    /** flying toward a point: up into the air if it can, Ice and Fire's flight steering it there */
    static boolean flyTo(EntityDragonBase d, Vec3 p) {
        if (!air(d)) {
            if (!d.isAllowedToTriggerFlight()) return false;
            d.setHovering(true);
        }
        d.flightManager.setFlightTarget(p);
        d.getNavigation().stop();
        return true;
    }
    /** down from the air onto the ground right under it */
    static void land(EntityDragonBase d) { d.setFlying(false); d.setHovering(false); }

    // ---------------------------------------------------------------- the nest
    /**
     * To the nest: flies (or walks) there; when the nest lies in chunks nobody has loaded and no one sees the dragon,
     * it leaves and is there already. Once there it sits and waits.
     */
    static final class Nest extends Goal {
        final EntityDragonBase d;
        int stuck; double best;
        Nest(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP)); }

        BlockPos home() { return d.hasHomePosition && d.homePos != null ? d.homePos.getPosition() : null; }

        @Override public boolean canUse() {
            if (!Orders.toNest(d)) return false;
            if (home() == null || !free(d)) { if (home() == null) Orders.setToNest(d, false); return false; }
            return d.getTarget() == null && d.homePos.getDimension().equals(d.level().dimension().location().toString());
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { stuck = 0; best = Double.MAX_VALUE; }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void tick() {
            BlockPos h = home();
            if (h == null || d.homePos == null) { Orders.setToNest(d, false); d.getNavigation().stop(); return; }   // the nest is gone: it gives up
            Vec3 c = Vec3.atBottomCenterOf(h);
            double hx = c.x - d.getX(), hz = c.z - d.getZ(), flat = Math.sqrt(hx * hx + hz * hz), dy = d.getY() - c.y;
            double arrive = Math.max(3, d.getBbWidth() * 0.6);
            if (flat < arrive && Math.abs(dy) < 3 && d.onGround()) {              // there: it sits and waits
                Orders.setToNest(d, false);
                d.getNavigation().stop();
                d.setCommand(1);
                return;
            }
            // progress: stuck for 30 s (or the nest out where nothing is loaded) and nobody watching: it is just there
            double dist = flat + Math.abs(dy);
            if (dist < best - 1) { best = dist; stuck = 0; } else stuck++;
            ServerLevel lvl = (ServerLevel) d.level();
            boolean unloaded = !lvl.isPositionEntityTicking(h);
            if ((unloaded || stuck > 600) && d.tickCount % 20 == 0 && !Orders.seenByAnyone(d)) { arriveUnseen(lvl, c); return; }
            if (unloaded && !air(d) && flat > 48) flyTo(d, new Vec3(c.x, Math.max(d.getY(), c.y) + 24, c.z));
            if (air(d)) {
                if (flat > 10) flyTo(d, new Vec3(c.x, Math.max(c.y + 10, Math.min(d.getY(), c.y + 30)), c.z));
                else if (dy > 3) flyTo(d, new Vec3(c.x, c.y + 1.5, c.z));
                else land(d);
            } else if (flat > 40 && d.isAllowedToTriggerFlight()) {
                flyTo(d, new Vec3(c.x, Math.max(d.getY(), c.y) + 20, c.z));
            } else if (d.getNavigation().isDone() || d.tickCount % 40 == 0) {
                d.getNavigation().moveTo(c.x, c.y, c.z, flat > 16 ? 1.3 : 1.0);
            }
        }

        void arriveUnseen(ServerLevel lvl, Vec3 c) {
            lvl.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, new ChunkPos(BlockPos.containing(c)), 1, d.getId());
            land(d);
            d.getNavigation().stop();
            d.teleportTo(c.x, c.y + 0.5, c.z);
            d.setCommand(1);
            Orders.setToNest(d, false);
        }
    }

    // ---------------------------------------------------------------- following
    /**
     * Follow (command 2) at the chosen distance: near (~6), middle (~15) on foot or in the air; patrol (~30): it flies
     * circles over its owner.
     */
    static final class Follow extends Goal {
        final EntityDragonBase d;
        float angle; int repath; boolean far;
        Follow(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE)); }

        LivingEntity owner() {
            LivingEntity o = d.getOwner();
            return o != null && o.isAlive() && o.level() == d.level() && o.distanceToSqr(d) < 2000 * 2000 ? o : null;
        }
        @Override public boolean canUse() {
            return d.getCommand() == 2 && !Orders.toNest(d) && free(d) && d.getTarget() == null && !d.isOrderedToSit() && owner() != null;
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { LivingEntity o = owner(); angle = o == null ? 0f : (float) Math.atan2(d.getZ() - o.getZ(), d.getX() - o.getX()); repath = 0; }
        @Override public void stop() { d.getNavigation().stop(); }

        @Override public void tick() {
            LivingEntity o = owner();
            if (o == null) return;
            int mode = Orders.follow(d);
            double keep = Orders.FOLLOW[mode] + d.getBbWidth() * 0.5;
            double dx = o.getX() - d.getX(), dz = o.getZ() - d.getZ(), flat = Math.sqrt(dx * dx + dz * dz), up = o.getY() - d.getY();
            boolean ownerAir = !o.onGround() && !o.isInWater() && (o.isFallFlying() || o.getVehicle() != null || up > 6);
            if (mode == Orders.PATROL && (air(d) || d.isAllowedToTriggerFlight())) {
                // circling: a point on the ring ahead of where it is, high over the owner
                Vec3 g = Orders.ground(d, o.getX(), o.getZ());
                double h = Math.max(o.getY() + 14, g.y + 12) + d.getBbHeight() * 0.3;
                double r = keep;
                double cur = Math.atan2(d.getZ() - o.getZ(), d.getX() - o.getX());
                angle = (float) (cur + 0.45);
                flyTo(d, new Vec3(o.getX() + Math.cos(angle) * r, h, o.getZ() + Math.sin(angle) * r));
                return;
            }
            if (air(d)) {
                if (ownerAir || flat > keep + 18) { flyTo(d, new Vec3(o.getX(), Math.max(o.getY() + 4, d.getY() - 2), o.getZ())); return; }
                // close enough: down beside the owner, a little short of them
                double k = flat > 1e-3 ? Math.max(0, flat - keep * 0.8) / flat : 0;
                Vec3 spot = Orders.ground(d, d.getX() + dx * k, d.getZ() + dz * k);
                if (d.getY() - spot.y > 3) flyTo(d, spot.add(0, 1.5, 0)); else land(d);
                return;
            }
            if ((flat > 30 || up > 8 || ownerAir) && d.isAllowedToTriggerFlight()) { flyTo(d, o.position().add(0, 6, 0)); return; }
            if (flat > keep) far = true;
            else if (far) {        // just caught up with its owner: now and then a sniff at their feet
                far = false;
                if (d.getRandom().nextFloat() < 0.3f) Sniff.at(d, o);
            }
            if (flat > keep) {
                if (d.getNavigation().isDone() || --repath <= 0) { d.getNavigation().moveTo(o, flat > keep + 10 ? 1.4 : 1.0); repath = 20; }
            } else if (flat < keep * 0.6) d.getNavigation().stop();
            else if (!d.getNavigation().isDone() && flat < keep * 0.85) d.getNavigation().stop();
        }
    }

    // ---------------------------------------------------------------- asking to be stroked
    /**
     * Fond of its owner (affection or love), now and then it comes over, stops with its head held low in front of
     * them, still, at the height they can reach, and waits to be stroked (any click with an empty hand).
     */
    static final class Ask extends Goal {
        final EntityDragonBase d;
        long next, until, nextCall; int phase, repath;
        Ask(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); next = d.level().getGameTime() + Num.carinho_pedir_primeiro + d.getRandom().nextInt(Math.max(1, Num.carinho_pedir_primeiro)); }

        /** its partner just asked its owner: it asks too, if it can (until the given tick) */
        private static final Map<EntityDragonBase, Long> NUDGE = java.util.Collections.synchronizedMap(new WeakHashMap<>());
        static void nudge(EntityDragonBase d) { NUDGE.put(d, d.level().getGameTime() + Num.carinho_par_janela); }
        boolean nudged(long now) { Long n = NUDGE.get(d); return n != null && n > now; }

        net.minecraft.world.entity.player.Player owner() {
            return d.getOwner() instanceof net.minecraft.world.entity.player.Player p && p.isAlive() && !p.isSpectator() && p.level() == d.level()
                    && p.getVehicle() == null && p.distanceToSqr(d) < 24 * 24 ? p : null;
        }
        @Override public boolean canUse() {
            long now = d.level().getGameTime();
            boolean nudged = nudged(now);
            if (now < next && !nudged || !free(d) || air(d) || !d.onGround() || d.getCommand() == 1 || d.getTarget() != null || Orders.toNest(d)
                    || Flee.fleeing(d) || d.getHunger() < 20 || Bond.tier(d) < (nudged ? Bond.NEUTRAL : Bond.AFFECTION)) return false;
            if (owner() == null) { next = now + 200; return false; }
            return true;
        }
        @Override public boolean canContinueToUse() {
            // told to sit, mounted, hunting, flying off: it gives up asking at once
            return free(d) && owner() != null && d.level().getGameTime() < until && (phase == 0 || Acts.asking(d))
                    && d.getCommand() != 1 && !d.isOrderedToSit() && d.getTarget() == null && !air(d) && !Flee.fleeing(d);
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { phase = 0; repath = 0; until = d.level().getGameTime() + 400; NUDGE.remove(d); }
        @Override public void stop() {
            // asked (stroked or not): a good while before the next time; never got there: it tries again soon
            next = d.level().getGameTime() + (phase == 1 ? Num.carinho_pedir_intervalo + d.getRandom().nextInt(Math.max(1, Num.carinho_pedir_intervalo)) : 2400 + d.getRandom().nextInt(2400));
            if (Acts.asking(d)) Acts.play(d, Acts.ASK, 0, 0);
            d.getNavigation().stop();
        }
        float faceYaw(net.minecraft.world.entity.player.Player o) {
            return (float) (Math.atan2(o.getZ() - d.getZ(), o.getX() - d.getX()) * 180 / Math.PI) - 90f;
        }
        @Override public void tick() {
            var o = owner();
            if (o == null) return;          // mounted (or gone) this very tick: the goal ends at the next check
            float yaw = faceYaw(o);
            Vec3 head = Hitbox.askHeadAt(d, d.getX(), d.getY(), d.getZ(), yaw);
            Vec3 hand = o.getEyePosition().add(0, -0.4, 0);
            double reach = head.distanceTo(hand), flat = head.multiply(1, 0, 1).distanceTo(hand.multiply(1, 0, 1));
            if (phase == 0) {
                // close enough that the lowered head is right before them (a big body never parks to the inch)
                boolean there = flat < 2.0 + d.getBbWidth() * 0.08 || (d.getNavigation().isDone() && reach < 4.0);
                if (there) {
                    phase = 1;
                    d.getNavigation().stop();
                    until = d.level().getGameTime() + 320;
                    nextCall = d.level().getGameTime();
                    Acts.play(d, Acts.ASK, 15f, 0);
                    Pair.asked(d);                       // its partner asks its own owner too
                } else if (--repath <= 0) {
                    // to where its head would be just in front of them
                    Vec3 back = d.position().subtract(o.position()).multiply(1, 0, 1).normalize();
                    float bpu = d.getRenderSize() / 3f / 16f;
                    Vec3 at = o.position().add(back.scale(-Hitbox.ASK_Z * bpu + 1.2));
                    d.getNavigation().moveTo(at.x, at.y, at.z, 0.9);
                    repath = 20;
                }
                return;
            }
            d.getNavigation().stop();
            d.setYRot(yaw); d.yBodyRot = yaw; d.yHeadRot = yaw;
            // it calls for you: a purring, chirping plea, again and again while it waits (its head pushes at you with each)
            long now = d.level().getGameTime();
            if (now >= nextCall) { Roars.play(d, Roars.ASK, 1.6f, Roars.pitchOf(d)); nextCall = now + 90; }
        }
    }

    // ---------------------------------------------------------------- going over to sniff something
    /**
     * Something caught its interest (a creature, an item, its owner): it walks up to it and stops a head's length off,
     * the muzzle close but never into it (it doesn't climb onto it, nor sniff the wall behind), faces it and sniffs.
     */
    static final class Sniff extends Goal {
        private static final Map<EntityDragonBase, net.minecraft.world.entity.Entity> WANT = java.util.Collections.synchronizedMap(new WeakHashMap<>());
        final EntityDragonBase d;
        int ticks;
        Sniff(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        static void at(EntityDragonBase d, net.minecraft.world.entity.Entity e) { if (e != null) WANT.put(d, e); }

        net.minecraft.world.entity.Entity it() {
            var e = WANT.get(d);
            return e != null && e.isAlive() && e.level() == d.level() && e.distanceToSqr(d) < 24 * 24 ? e : null;
        }
        @Override public boolean canUse() {
            if (it() == null) { WANT.remove(d); return false; }
            return d.isAlive() && !d.isVehicle() && !air(d) && d.onGround() && !Acts.locked(d) && d.getTarget() == null && !Flee.fleeing(d);
        }
        @Override public boolean canContinueToUse() { return ticks < 160 && canUse(); }
        @Override public void start() { ticks = 0; }
        @Override public void stop() { WANT.remove(d); d.getNavigation().stop(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        /** how far the muzzle reaches in front of its centre (blocks) */
        double muzzle() { return 27 * (d.getRenderSize() / 3f / 16f); }
        @Override public void tick() {
            ticks++;
            var e = it();
            if (e == null) return;
            var box = e.getBoundingBox();
            // the nearest point of it, on the ground plane
            double cx = Mth.clamp(d.getX(), box.minX, box.maxX), cz = Mth.clamp(d.getZ(), box.minZ, box.maxZ);
            double dx = cx - d.getX(), dz = cz - d.getZ(), gap = Math.sqrt(dx * dx + dz * dz);
            float yaw = (float) (Mth.atan2(e.getZ() - d.getZ(), e.getX() - d.getX()) * Mth.RAD_TO_DEG) - 90f;
            if (gap > muzzle() + 0.4) {
                if (d.getNavigation().isDone() || ticks % 20 == 0) {
                    double k = Math.max(0, gap - muzzle()) / Math.max(1e-3, gap);
                    d.getNavigation().moveTo(d.getX() + dx * k, d.getY(), d.getZ() + dz * k, 0.8);
                }
                return;
            }
            // there: nose just short of it, face to it, a sniff
            d.getNavigation().stop();
            d.setYRot(yaw); d.yBodyRot = yaw; d.yHeadRot = yaw;
            Acts.play(d, Acts.SNIFF, 2.5f, 0, e);
            WANT.remove(d);
            ticks = 1000;
        }
    }

    // ---------------------------------------------------------------- fleeing
    static final class Flee extends Goal {
        private static final Map<EntityDragonBase, Object[]> FROM = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // {threat, until}
        final EntityDragonBase d;
        Flee(EntityDragonBase d) { this.d = d; setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP)); }

        static void from(EntityDragonBase d, LivingEntity threat) { from(d, threat, 600); }
        /**
         * run (or fly) from it for so many ticks, far off, attacking nothing meanwhile; and afterwards it stays cowed: it
         * never goes after that one (nor its rider) again, and runs again if it comes close, until it has healed and a
         * good while has passed
         */
        public static void from(EntityDragonBase d, LivingEntity threat, int ticks) {
            long now = d.level().getGameTime();
            FROM.put(d, new Object[]{threat, now + ticks});
            COWED.put(d, new Object[]{threat, now, now + Math.max(6000, ticks * 6L)});
            d.setTarget(null);
        }
        private static final Map<EntityDragonBase, Object[]> COWED = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // {threat, since, until}
        /** what it ran from (or that one's rider or owner): it won't go after it */
        static boolean cowedBy(EntityDragonBase d, net.minecraft.world.entity.Entity e) {
            Object[] c = COWED.get(d);
            if (c == null || e == null) return false;
            LivingEntity t = (LivingEntity) c[0];
            long now = d.level().getGameTime();
            boolean healed = d.getHealth() >= d.getMaxHealth() * 0.9f && now - (long) c[1] > 2400;
            if ((long) c[2] < now || !t.isAlive() || t.isRemoved() || healed) { COWED.remove(d); return false; }
            if (e == t || t.hasPassenger(e)) return true;
            return t instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwner() == e;
        }
        // a hunter after a dragon that runs from it: if it can't catch it in a while, it gives up and leaves it be
        private static final Map<EntityDragonBase, Object[]> CHASE = java.util.Collections.synchronizedMap(new WeakHashMap<>());     // {quarry, since}
        private static final Map<EntityDragonBase, Object[]> GAVE_UP = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // {quarry, until}
        static boolean gaveUp(EntityDragonBase d, net.minecraft.world.entity.Entity e) {
            Object[] g = GAVE_UP.get(d);
            if (g == null) return false;
            if ((long) g[1] < d.level().getGameTime()) { GAVE_UP.remove(d); return false; }
            return g[0] == e;
        }
        /** server, now and then: is it chasing something that runs from it, and getting nowhere? */
        static void chase(EntityDragonBase d) {
            if (d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player) { CHASE.remove(d); return; }
            LivingEntity t = d.getTarget();
            Object[] f = t instanceof EntityDragonBase o ? FROM.get(o) : null;
            if (f == null || f[0] != d || !fleeing((EntityDragonBase) t)) { CHASE.remove(d); return; }
            long now = d.level().getGameTime();
            Object[] c = CHASE.get(d);
            if (c == null || c[0] != t) { CHASE.put(d, new Object[]{t, now}); return; }
            double reach = (d.getBbWidth() + t.getBbWidth()) * 0.7 + 3;
            if (now - (long) c[1] > 200 && t.distanceTo(d) > reach) {
                d.setTarget(null);
                GAVE_UP.put(d, new Object[]{t, now + 2400});
                CHASE.remove(d);
            }
        }
        static LivingEntity cowedFrom(EntityDragonBase d) {
            Object[] c = COWED.get(d);
            return c != null && cowedBy(d, (LivingEntity) c[0]) ? (LivingEntity) c[0] : null;
        }
        static boolean fleeing(EntityDragonBase d) {
            Object[] f = FROM.get(d);
            if (f == null) {
                // cowed: if what it ran from comes near again, it runs again
                LivingEntity t = cowedFrom(d);
                if (t == null || d.tickCount % 10 != 0 || t.distanceToSqr(d) > 40 * 40) return false;
                f = new Object[]{t, d.level().getGameTime() + 300};
                FROM.put(d, f);
            }
            LivingEntity t = (LivingEntity) f[0];
            if ((long) f[1] < d.level().getGameTime() || !t.isAlive() || t.distanceToSqr(d) > 96 * 96) { FROM.remove(d); return false; }
            return true;
        }
        @Override public boolean canUse() {      // wild ones too
            return d.isAlive() && !d.isVehicle() && !d.isSleeping() && !Acts.locked(d) && !Grapple.locked(d) && fleeing(d);
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            Object[] f = FROM.get(d);
            if (f == null) return;
            LivingEntity t = (LivingEntity) f[0];
            if (d.getTarget() != null) d.setTarget(null);
            Vec3 away = d.position().subtract(t.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
            away = away.normalize();
            Vec3 to = d.position().add(away.scale(48));
            if (air(d) || d.isAllowedToTriggerFlight()) flyTo(d, new Vec3(to.x, Math.max(d.getY(), t.getY()) + 16, to.z));
            else if (d.getNavigation().isDone() || d.tickCount % 20 == 0) d.getNavigation().moveTo(to.x, d.getY(), to.z, 1.5);
        }
    }
}
