package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Ridden flight, Book of Dragons / Fauna Engine style (runs where the rider controls the dragon: the rider's client).
 * - flies where the crosshair points; W cruises, no W = glides on (wings still, slowly sinking)
 * - SPACE = boost (strong wing beats, costs stamina), SHIFT or S = brake to a hover
 * - steep descent = dive (wings folded); gliding = wings held open, no flapping; climbing/boosting = flapping
 * - right click: strafing run (altitude locked, glides on, turns with the camera; the head points at the ground)
 */
public final class Flight {
    private Flight() {}

    public static final class St {
        public float stamina = 1f; public boolean boosting, gliding, diving;
        /** take off / landing under way: where it is in its animation (s, the editor's time), -1 when not */
        public float takeoff = -1f, land = -1f;
        public long landedUntil;                                 // touched down: on its feet, finishing the landing
        float rate = 1f;
        boolean upPrev, landBySpace;
        public float rate() { return rate; }
        float speed = -1f; float heldPitch = Float.NaN; double holdY; float pitch = Float.NaN, lastYaw = Float.NaN; int airTicks;
        public float speed() { return speed; }
    }
    private static final Map<EntityDragonBase, St> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    public static St state(EntityDragonBase d) { return STATES.computeIfAbsent(d, k -> new St()); }

    /**
     * Speed is kept, like momentum: space builds it up (stamina), diving builds it up by itself, climbing and braking
     * bleed it; letting go of the keys keeps it. W only brings a slow dragon up to cruise speed.
     * Right click: the dragon holds its heading and altitude and glides on; only its head follows the crosshair.
     */
    public static void travel(EntityDragonBase d, Player rider) {
        if (Landed.relaunch(d)) return;            // a stale "back in the air" from the server right after landing
        travel0(d, rider);
        Landed.afterTravel(d);                     // tells the server when it has landed
    }

    private static void travel0(EntityDragonBase d, Player rider) {
        St st = state(d);
        float attr = (float) d.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double vmax = attr * (Num.voo_cruzeiro_base + Mth.clampedMap(attr, d.minimumSpeed, d.maximumSpeed, 0.0, Num.voo_cruzeiro_bonus));   // cruise
        Vec3 v = d.getDeltaMovement();
        float yaw = d.getYRot() * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw), lx = fz, lz = -fx;
        if (st.airTicks == 0) {
            // a flight begins: from standing it crouches and springs up; running it leaps straight off; in the air it
            // just opens up and beats
            double hv0 = Math.sqrt(v.x * v.x + v.z * v.z), below = groundBelow(d, 4);
            boolean fromGround = !d.isInWater() && (d.onGround() || below < 0.6);
            boolean running = fromGround && (Lock.clientRunDragon == d.getId() || hv0 > 0.35);
            st.rate = Mth.clamp(1.1f - 0.06f * Stride.size(d), 0.7f, 1.0f);   // the bigger, the slower it goes up
            st.takeoff = !fromGround ? TAKEOFF_LEAP + 0.15f : running ? TAKEOFF_LEAP : 0f;
            st.land = -1f; st.landBySpace = false; st.upPrev = true;   // the space that took it off isn't a new press
            st.speed = (float) hv0;
        }
        if (st.takeoff >= 0f) { takeOff(d, st, vmax, v, fx, fz); return; }
        if (st.speed < 0) st.speed = (float) v.length();
        double forward = rider.zza, side = rider.xxa;
        boolean aim = Lock.aiming(d);
        if (aim && Float.isNaN(st.heldPitch)) { st.heldPitch = 0f; st.holdY = d.getY(); }
        if (!aim) st.heldPitch = Float.NaN;
        boolean brake = forward < 0 || d.isDismounting();
        boolean up = d.isGoingUp(), pressed = up && !st.upPrev;
        st.upPrev = up;
        boolean boost = up && !brake && st.stamina > 0.03f;
        double nearGround = groundBelow(d, 24);
        // space close above the ground: it comes in to land instead of climbing
        if (pressed && st.airTicks > 20 && st.land < 0f && nearGround < 4.0 + 0.6 * Stride.size(d)) { st.land = 0f; st.landBySpace = true; }
        if (st.landBySpace) boost = false;
        // the nose follows the camera gradually (a dive tips over in a second, not at once)
        float wantPitch = aim || brake ? 0f : rider.getXRot();     // degrees, > 0 = nose down
        float[] lock = aim || brake ? null : Lock.lockSteer(d, rider.getYRot(), rider.getXRot());
        if (lock != null) wantPitch = lock[1];                     // locked on: up or down after the target
        if (Float.isNaN(st.pitch)) st.pitch = wantPitch;
        st.pitch += Mth.clamp(wantPitch - st.pitch, -Num.voo_giro_nariz, Num.voo_giro_nariz);
        float pitch = st.pitch;
        double sinP = Mth.sin(pitch * Mth.DEG_TO_RAD);
        double sp = st.speed;
        if (boost) sp += vmax * Num.voo_impulso;
        if (forward > 0 && sp < vmax) sp += vmax * Num.voo_acelerar_w;
        if (!brake) sp += vmax * (sinP > 0 ? Num.voo_ganho_mergulho : Num.voo_perda_subida) * sinP;  // diving speeds it up, climbing slows it a little
        // turning bleeds speed (a fast dragon slows down to make its turn)
        if (!Float.isNaN(st.lastYaw) && sp > vmax) sp -= vmax * Num.voo_perda_curva * Math.abs(Mth.wrapDegrees(d.getYRot() - st.lastYaw));
        st.lastYaw = d.getYRot();
        if (brake) sp -= vmax * Num.voo_freio;
        // coming down near the ground (20 blocks): wings open, it brakes and comes in to land
        double ground = groundBelow(d, 24);
        // close to the ground and coming down: the landing (its animation sets the pace: flare, touch down); space
        // breaks it off
        if (st.land < 0f && !boost && !aim && lock == null && st.airTicks > 20 && v.y < -0.05 && ground > 0.3 && ground < 3.0 + 0.4 * Stride.size(d)) st.land = 0f;
        if (st.land >= 0f && boost && !st.landBySpace) st.land = -1f;
        if (st.land >= 0f) { landing(d, st, vmax, v, ground); return; }
        boolean flare = !boost && v.y < -0.2 && ground < 20;
        if (flare) sp -= (sp - vmax * 0.3) * 0.08;
        sp = Mth.clamp(sp, brake ? 0 : vmax * Num.voo_velocidade_min, vmax * Num.voo_velocidade_max);
        st.speed = (float) sp;
        Vec3 target;
        if (aim) {
            double hold = Mth.clamp((st.holdY - d.getY()) * 0.2, -0.4, 0.4);
            target = new Vec3(fx * sp, hold, fz * sp);
        } else if (brake) {
            target = Vec3.ZERO;                                      // wings flared: stop in the air
        } else {
            target = Vec3.directionFromRotation(pitch, d.getYRot()).scale(sp);
            if (target.y > vmax * Num.voo_subida_max) target = new Vec3(target.x, vmax * Num.voo_subida_max, target.z);
            if (flare && target.y < -0.3) target = new Vec3(target.x, -0.3, target.z);
            if (d.isGoingDown()) target = target.add(0, -vmax * 0.5, 0);
        }
        if (!aim) target = target.add(lx * side * vmax * Num.voo_lateral, 0, lz * side * vmax * Num.voo_lateral);   // aiming: A/D turn instead
        st.airTicks++;
        boolean touch = st.airTicks > 20 && ground < 1.3 && v.y < -0.02;
        if (touch) {                                              // touched down (slowly, without a landing run): back on its feet
            d.setFlying(false); d.setHovering(false);
            st.land = LAND_TOUCH;
            st.landedUntil = d.level().getGameTime() + (long) Math.ceil((LAND_END - LAND_TOUCH) / (0.05f * st.rate));
            st.speed = -1f; st.pitch = Float.NaN; st.diving = false; st.airTicks = 0; st.landBySpace = false;
        } else if (brake && v.length() < 0.15) { d.setHovering(true); d.setFlying(false); }   // stopped: hovering
        else if (!brake) { d.setFlying(true); d.setHovering(false); }
        v = v.add(target.subtract(v).scale(Num.voo_resposta));
        d.move(MoverType.SELF, v);
        if (d.horizontalCollision) { v = new Vec3(v.x, 0.1, v.z); st.speed *= 0.6f; }
        d.setDeltaMovement(v);
        d.calculateEntityAnimation(false);
        double hv = Math.sqrt(v.x * v.x + v.z * v.z);
        st.boosting = boost;
        // a dive starts steep and fast and only ends once clearly levelled out (no flicking in and out of the tuck)
        st.diving = !boost && !aim && !flare && !touch && (st.diving ? pitch > 15f && v.y < -0.08 : pitch > 25f && v.y < -0.2);
        boolean glideNow = !boost && !brake && !flare && !st.diving && hv > vmax * 0.3;
        st.gliding = glideNow && (st.gliding ? v.y <= 0.15 : v.y <= 0.05);
        st.stamina = Mth.clamp(st.stamina + (boost ? -1f / Num.voo_estamina_impulso : st.gliding ? 1f / Num.voo_estamina_planando : 1f / Num.voo_estamina_outros), 0f, 1f);
        if (Ride.clientDragon == d.getId()) st.stamina = Ride.clientStamina / 100f;   // the dragon's own stamina (server)
    }

    // the editor's take off and landing (decolar / pousar): the spring and the touch down, in their time
    public static final float TAKEOFF_LEAP = 0.45f, TAKEOFF_END = 2.05f, LAND_TOUCH = 0.65f, LAND_END = 1.55f;

    /** taking off: crouched on the ground, then the spring up, then climbing on strong beats until it flies */
    static void takeOff(EntityDragonBase d, St st, double vmax, Vec3 v, double fx, double fz) {
        float t = st.takeoff;
        Vec3 target; double k;
        if (t < TAKEOFF_LEAP) { target = new Vec3(0, -0.08, 0); k = 0.5; }                       // crouching
        else if (t < TAKEOFF_LEAP + 0.45f) {                                                     // the spring
            double sp = Math.max(st.speed, vmax * 0.15);
            target = new Vec3(fx * sp, 0.55, fz * sp); k = 0.5;
        } else {                                                                                 // climbing on the beats
            st.speed = (float) Math.min(vmax * 0.7, Math.max(st.speed, vmax * 0.2) + vmax * 0.02);
            target = new Vec3(fx * st.speed, 0.32, fz * st.speed); k = 0.2;
        }
        d.setHovering(t < TAKEOFF_LEAP); d.setFlying(t >= TAKEOFF_LEAP);
        v = v.add(target.subtract(v).scale(k));
        d.move(MoverType.SELF, v);
        d.setDeltaMovement(v);
        d.calculateEntityAnimation(false);
        st.airTicks++;
        st.takeoff += 0.05f * st.rate;
        if (st.takeoff >= TAKEOFF_END) { st.takeoff = -1f; st.airTicks = Math.max(st.airTicks, 21); }
    }

    /** landing: it slows down, flares and comes down to touch the ground as its animation does; then it is on its feet */
    static void landing(EntityDragonBase d, St st, double vmax, Vec3 v, double ground) {
        float t = st.land;
        if (t < LAND_TOUCH - 0.05f) st.land += 0.05f * st.rate;                                // waits at the touch down for the ground
        double left = Math.max(1.0, (LAND_TOUCH - st.land) / (0.05f * st.rate));               // ticks to the touch down
        double down = Mth.clamp(ground / left, 0.08, 0.6);
        Vec3 h = new Vec3(v.x, 0, v.z).scale(0.85);                                              // braking with the wings
        Vec3 target = new Vec3(h.x, -down, h.z);
        v = v.add(target.subtract(v).scale(0.35));
        d.setFlying(true); d.setHovering(false);
        d.move(MoverType.SELF, v);
        d.setDeltaMovement(v);
        d.calculateEntityAnimation(false);
        if (d.onGround() || ground < 0.25) {                                                     // touched down
            d.setFlying(false); d.setHovering(false);
            d.setDeltaMovement(v.x * 0.3, 0, v.z * 0.3);
            st.land = Math.max(st.land, LAND_TOUCH);
            st.landedUntil = d.level().getGameTime() + (long) Math.ceil((LAND_END - st.land) / (0.05f * st.rate));
            st.speed = -1f; st.pitch = Float.NaN; st.diving = false; st.airTicks = 0; st.gliding = false; st.boosting = false; st.landBySpace = false;
        }
    }

    /** just landed: still finishing the landing on its feet (it doesn't walk off yet) */
    public static boolean settling(EntityDragonBase d) {
        return Landed.settling(d);                 // ends at once when the rider steers
    }

    /** client, after Ice and Fire's tick: steer the wing-beat cycle (faster when boosting, held open when gliding) */
    // ---- after touching down: it stays down until space is let go and pressed again (and a moment has passed);
    // on its own it doesn't take off again for a while
    private static final Map<EntityDragonBase, long[]> LANDED = Collections.synchronizedMap(new WeakHashMap<>());   // {landed at, needs release, was in the air}
    public static void trackLanding(EntityDragonBase d) {
        long now = d.level().getGameTime();
        long[] l = LANDED.computeIfAbsent(d, k -> new long[]{Long.MIN_VALUE / 2, 0, 0});
        boolean air = d.isFlying() || d.isHovering();
        if (l[2] == 1 && !air) { l[0] = now; l[1] = 1; }
        if (!d.isGoingUp()) l[1] = 0;
        l[2] = air ? 1 : 0;
        if (!air && takeoffHeld(d)) d.spacebarTicks = 0;          // held space after landing doesn't count up to a take off
    }
    /** ridden: no take off right after landing (space must be let go first, and 1 s passed) */
    public static boolean takeoffHeld(EntityDragonBase d) {
        long[] l = LANDED.get(d);
        return l != null && (l[1] == 1 || d.level().getGameTime() - l[0] < 20);
    }
    /** ticks since it last touched down */
    public static long sinceLanding(EntityDragonBase d) {
        long[] l = LANDED.get(d);
        return l == null ? Long.MAX_VALUE : d.level().getGameTime() - l[0];
    }

    public static void afterTick(EntityDragonBase d) {
        if (!d.level().isClientSide) return;
        // coming down without flying (e.g. told to land with the flute): wings open and beat like braking to land
        if (!d.onGround() && !d.isFlying() && !d.isHovering() && !d.isInWater() && !d.isModelDead() && !d.isPassenger()
                && d.getDeltaMovement().y < -0.05 && groundBelow(d, 32) > Stride.reachDown(d) + 1.5) {   // only real falls
            d.hoverProgress = Math.min(20f, d.hoverProgress + 4f);
        }
        if (!d.isControlledByLocalInstance() || !(d.isFlying() || d.isHovering())) return;
        St st = state(d);
        if (st.boosting) d.flightCycle = (d.flightCycle + 2) % 60;
        else if (st.gliding || st.diving) {                          // frame 2: wings level, held still
            if (d.flightCycle >= 15 && d.flightCycle <= 23) d.flightCycle = 19;
        }
    }

    /** blocks of air under the dragon (up to max) */
    static double groundBelow(EntityDragonBase d, int max) {
        var lvl = d.level();
        var p = new net.minecraft.core.BlockPos.MutableBlockPos(Mth.floor(d.getX()), Mth.floor(d.getY()), Mth.floor(d.getZ()));
        for (int i = 0; i <= max; i++) {
            var st = lvl.getBlockState(p);
            var sh = st.getCollisionShape(lvl, p);
            if (Stride.footing(lvl, p, st) || !st.getFluidState().isEmpty())
                return Math.max(0, d.getY() - (p.getY() + (sh.isEmpty() ? 1.0 : Stride.surface(lvl, p, st, d.getX(), d.getZ()))));
            p.move(0, -1, 0);
        }
        return max + 1;
    }

    /** it can't take (back) to the air: falling out of a hold or killed, lying stunned, or out of breath while falling */
    public static boolean grounded(EntityDragonBase d) {
        if (Grapple.tumbling(d) >= 0 || Acts.stunned(d) || d.isModelDead()) return true;
        return Ride.staminaAny(d) < 5f && !d.onGround() && !d.isInWater() && !(d.isFlying() || d.isHovering());
    }

    public static boolean diving(EntityDragonBase d) {
        if (!d.level().isClientSide) return false;
        St st = STATES.get(d);
        return st != null && st.diving && (d.isFlying() || d.isHovering());
    }
}
