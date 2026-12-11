package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Blink;
import dev.iafvivo.Stride;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The living dragon (client side), called at the end of DragonTabulaModelAnimator.setRotationAngles.
 * On its feet the whole dragon is procedural: steps (Gait), body, neck and tail; Ice and Fire's poses are only blended
 * in for attacks, roars and fire, and are used as they are for sitting, sleeping and flying.
 * Every change goes through a spring or an easing; every angle is clamped; the world is sampled once per tick.
 * Model space: y points down, the head points to -z, model +x is the dragon's left.
 * rotateAngleX > 0: forward parts tip down, backward parts (tail) tip up. rotateAngleY > 0: turn right.
 */
public final class Alive {
    private Alive() {}

    static final String[] TAIL = {"Tail1", "Tail2", "Tail3", "Tail4", "Tail5", "Club"};
    static final String[] NECK = {"Neck1", "Neck2", "Neck3", "Head"};
    static final float[] NECK_YAW_W = {0.15f, 0.25f, 0.30f, 0.30f};   // how a look is shared along the neck
    static final float[] NECK_PITCH_W = {0.10f, 0.25f, 0.30f, 0.35f};
    static final float LOOK_YAW = 1.2f, LOOK_UP = 0.55f, LOOK_DOWN = 0.45f;   // neck reach (rad)
    static final float AIM_YAW = 1.6f, AIM_UP = 0.8f, AIM_DOWN = 0.95f;        // neck reach while the rider aims

    // Drives (BoD): per bone strength, decay and limit (deg), from the chest to the head / from the hips to the tip.
    // The tail uses BoD's own strength and memory (a soft, heavy tail that swings out in a turn and is slow to come
    // back), with a little more room toward the tip.
    static final float[] NECK_STR = {0.32f, 0.48f, 0.64f, 0.80f}, NECK_DEC = {0.53f, 0.47f, 0.41f, 0.35f}, NECK_MAX = {6f, 10f, 15f, 20f};
    static final float[] TAIL_STR = {0.38f, 0.40f, 0.42f, 0.44f, 0.46f, 0.48f}, TAIL_DEC = {0.80f, 0.84f, 0.88f, 0.91f, 0.94f, 0.96f},
                         TAIL_MAX = {6f, 8f, 11f, 14f, 16f, 18f};

    static final float HIP_FOLLOW = 0.6f;   // how much of the chest's rear the hips follow (the legs keep them on the ground)

    static final class State {
        boolean wasSitting, wasAsleep, postureInit;            // for the moves between standing, sitting and lying down
        float lastAge = -1; long sampledTick = Long.MIN_VALUE; float lastYaw = Float.NaN;
        float tPitch, tLift, pitch, lift, yawVel, lean, fpitch, stepDy, tRoll, roll;
        final Moves.St mv = new Moves.St();      // the editor's animations mixed in
        Object lastAnim;                         // Ice and Fire's last animation (its eating and roaring are played as ours)
        boolean fireOn;
        long breathTick;                         // the hold's harmless breath at the other: once a tick
        boolean diedFalling;                     // dead: it came down out of the sky (lies as it fell, our pose)
        float askW, askT, freeT, hurtW;          // hurtW: under half its health, worn out (head low, tail dragging)                 // freeT: ticks falling free out of the sky                        // asking to be stroked: the head held out low; how long it has been asking
        float grabW;                             // in a hold in the air
        float danceW;                            // dancing in the air with its partner
        final float[] wingZ = {Float.NaN, Float.NaN}, arch = new float[2];   // the wings' last stroke angle; the air bending the fingers
        final Blend.St blend = new Blend.St();
        final float[] smX = new float[TAIL.length], smY = new float[TAIL.length];   // the tail's pose eased (never a jump)
        float headNext, headSide, headSideT;                                     // asleep: when it next turns its head; which way it lies
        float tailNext, tailThump = -1000f, tailShift, tailShiftT;                // asleep: when it next stirs; its last thump; where it lies     // easing from one way of holding itself to the next
        float danceP, danceB;                    // its nose up / down and its bank in the dance, eased (raw they shook)
        float sniffW;                            // nose to the ground
        float eatAt;                             // eating after a sniff (age)
        float faceW; Entity faceAt;               // facing what it roars at / sniffs
        float glance = 1f, fTurn;                // how much our own glances count; a turn in the air (share of a hard one)
        // the body moving with its steps, with speed changes and turns: damped springs (BoD numbers, hips calmer)
        final Spring sRollC = new Spring(), sYawC = new Spring(), sYawH = new Spring(), sBob = new Spring(), sNod = new Spring();
        final Spring sLean = new Spring(), sAcc = new Spring();
        float tLeanG, tAcc; double lastFwd = Double.NaN;
        final float[] neckDrv = new float[NECK.length], neckDrvO = new float[NECK.length];
        final float[] tailDrv = new float[TAIL.length], tailDrvO = new float[TAIL.length];
        float hipNow;                            // the hips' own sway (rad), handed to the tail each tick
        double lastY = Double.NaN;
        final Gait.Feet feet = new Gait.Feet();
        final Tail.Chain tail = new Tail.Chain();   // on its feet the tail is a physical chain in the world
        final float[] avgX = new float[TAIL.length], avgY = new float[TAIL.length];          // slow average of the tail pose
        boolean avgInit;
        float own, act, glide;
        // in the air or not, as the body shows it: the flags only count once they hold for a few ticks (the server's
        // copy of them can flick for a tick against ours while ridden, which made the flight poses jump and come back)
        boolean airS, airInit; int airFlip; long airTick = Long.MIN_VALUE;
        float tRear, rear;                        // the chest reared up from the waist (rad), hips staying on the legs                    // how much of neck and tail is ours (on its feet) / Ice and Fire's (attacks)
        // the head never touches a block: lowest point of the head last frame (world), and how far the neck lifts it
        double hx = Double.NaN, hy, hz;
        float tHeadUp, headUp;
        // looking around
        float lookYaw, lookPitch, tLookYaw, tLookPitch;
        long nextIdleLook, sniffUntil, nextSniff, nextScan;
        Entity focus;
        boolean aiming;
        java.util.Random rnd;
    }

    static final Map<EntityDragonBase, State> STATES = new WeakHashMap<>();

    /** damped spring (frequency in Hz, damping ratio, limit), stepped in small pieces so it never blows up */
    static final class Spring {
        float x, v;
        float step(float target, float hz, float zeta, float limit, float dt) {
            float w = Mth.TWO_PI * hz;
            int n = Math.max(1, (int) Math.ceil(dt * 60f));
            float h = dt / n;
            for (int k = 0; k < n; k++) {
                v += (w * w * (target - x) - 2f * zeta * w * v) * h;
                x += v * h;
                if (x > limit) { x = limit; if (v > 0) v = 0; } else if (x < -limit) { x = -limit; if (v < 0) v = 0; }
            }
            return x;
        }
    }

    static boolean steadyAir(EntityDragonBase d, State s) {
        boolean raw = d.isFlying() || d.isHovering();
        long tick = d.level().getGameTime();
        if (!s.airInit) { s.airInit = true; s.airS = raw; s.airTick = tick; return raw; }
        if (tick != s.airTick) {
            s.airTick = tick;
            s.airFlip = raw == s.airS ? 0 : s.airFlip + 1;
            if (s.airFlip >= 3 || (!raw && d.isInWater())) { s.airS = raw; s.airFlip = 0; }
        }
        return s.airS;
    }

    static float approach(float v, float target, float rate, float dt) {
        return v + (target - v) * (1f - (float) Math.exp(-rate * dt));
    }
    static float ease(float v, float target, float rate, float maxStep, float dt) {
        float n = approach(v, target, rate, dt);
        return v + Mth.clamp(n - v, -maxStep, maxStep);
    }
    static void add(TabulaModel m, String n, float x, float y, float z) {
        AdvancedModelBox b = m.getCube(n);
        if (b != null) { b.rotateAngleX += x; b.rotateAngleY += y; b.rotateAngleZ += z; }
    }

    public static void apply(TabulaModel model, EntityDragonBase d, float age) {
        if (d == null || d.level() == null) return;
        applyAlive(model, d, age);
        if (dev.iafvivo.Boss.shaking(d)) {          // someone climbing it: it shakes them off, the whole body heaving
            add(model, "BodyUpper", 0.08f * Mth.sin(age * 1.4f), 0.14f * Mth.sin(age * 1.9f), 0.26f * Mth.sin(age * 1.3f));
            add(model, "Neck1", 0.15f * Mth.sin(age * 1.6f + 1f), 0.3f * Mth.sin(age * 1.1f), 0f);
            add(model, "Tail1", 0f, 0.35f * Mth.sin(age * 1.2f + 2f), 0f);
            add(model, "Tail2", 0f, 0.3f * Mth.sin(age * 1.2f + 2.6f), 0f);
        }
        Mouth.update(model, d, age - (float) Math.floor(age));   // flames leave from the drawn mouth
        seat(model, d, age - (float) Math.floor(age));
        holdBreath(d);
        Folded.apply(model, d, wingsOut(d));
    }

    /** wings open on purpose: flying (not diving, not perched) or an act that spreads them */
    static boolean wingsOut(EntityDragonBase d) {
        State s = STATES.get(d);
        if (s == null) return false;
        int[] dance = ActClient.dance(d);
        boolean flying = s.airS && !dev.iafvivo.Flight.diving(d) && !dev.iafvivo.Perch.perched(d) && !(dance != null && dance[1] == 2);
        Clip act = Moves.acting(s.mv) ? Moves.actClip(s.mv) : null;
        return flying || act == Clip.WING_BUFFET || act == Clip.TAKE_OFF || act == Clip.LAND || act == Clip.IMPACT
            || act == Clip.DOWN || act == Clip.GET_UP || act == Clip.ROAR_FAR && s.mv.mode == 3;
    }

    /** locked in a hold: now and then a gout of its breath (fire, frost, sparks) at the other: only to be seen, it hurts nothing */
    static void holdBreath(EntityDragonBase d) {
        State s = STATES.get(d);
        Entity o = dev.iafvivo.Grapple.partner(d);
        if (o == null) o = dev.iafvivo.Grapple.helping(d);
        if (s == null || o == null || dev.iafvivo.Grapple.climbing(d)) return;
        long tick = d.level().getGameTime();
        if (s.breathTick == tick) return;
        s.breathTick = tick;
        // in bursts: a second or so on, a couple off (each dragon on its own beat)
        if (((tick + d.getId() * 17L) % 60) > 22) return;
        Vec3 mouth = dev.iafvivo.MouthCache.get(d);
        if (mouth == null) return;
        Vec3 to = o.getBoundingBox().getCenter().subtract(mouth);
        if (to.lengthSqr() < 1e-3) return;
        Vec3 dir = to.normalize();
        double speed = 0.25 + 0.03 * dev.iafvivo.Stride.size(d);
        var rnd = d.getRandom();
        for (int i = 0; i < 4; i++) {
            double vx = (dir.x + (rnd.nextDouble() - 0.5) * 0.3) * speed, vy = (dir.y + (rnd.nextDouble() - 0.5) * 0.3) * speed, vz = (dir.z + (rnd.nextDouble() - 0.5) * 0.3) * speed;
            var type = d.dragonType;
            if (type == com.github.alexthe666.iceandfire.entity.DragonType.LIGHTNING)
                d.level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, mouth.x, mouth.y, mouth.z, vx * 2, vy * 2, vz * 2);
            else com.github.alexthe666.iceandfire.IceAndFire.PROXY.spawnDragonParticle(
                    type == com.github.alexthe666.iceandfire.entity.DragonType.ICE ? com.github.alexthe666.iceandfire.enums.EnumParticles.DragonIce
                            : com.github.alexthe666.iceandfire.enums.EnumParticles.DragonFire,
                    mouth.x, mouth.y, mouth.z, vx, vy, vz, d);
        }
    }

    /**
     * The rider stays down on the dragon's back: how far our pose (lifted, pitched, rolled, reared) has moved the
     * saddle from where Ice and Fire seats the rider (it knows nothing of our pose), handed to the seating (world).
     */
    static void seat(TabulaModel model, EntityDragonBase d, float partial) {
        AdvancedModelBox bu = model.getCube("BodyUpper");
        if (bu == null || !d.isVehicle()) { dev.iafvivo.SeatCache.clear(d); return; }
        Vector3f spot = new Vector3f(0f, -6f, 2f);                       // on the back, over the shoulders
        Vector3f now = Gait.world(bu, false).transformPosition(new Vector3f(spot));
        Vector3f rest = Gait.world(bu, true).transformPosition(new Vector3f(spot));
        Vec3 w = Mouth.toWorld(d, now.sub(rest), partial, true);
        double max = 1.5 * dev.iafvivo.Stride.size(d);
        if (w.length() > max) w = w.normalize().scale(max);
        dev.iafvivo.SeatCache.put(d, w);
    }

    /**
     * A dead dragon: falling it spins down like one beaten in a hold; on the ground it lies limp where it fell, its
     * body, neck and tail along the ground under it (looked at again only now and then: a body lying still)
     */
    static final float[] TAIL_APART = {0.2f, 0.15f, 0.1f};
    static final float[] HEAD_TURN = {0.06f, 0.08f, 0.1f, 0.12f};
    /** asleep: the head lies turned to one side or the other, shifting slowly now and then */
    static void sleepHead(TabulaModel model, State s, float k) {
        for (int i = 0; i < NECK.length; i++) add(model, NECK[i], 0f, s.headSide * HEAD_TURN[i] * k, 0f);
    }
    static final String[][] FINGER_TIPS = {{"fingerR.2", "fingerR2.2", "fingerR3.2", "fingerR4.2"}, {"fingerL1.2", "fingerL2.2", "fingerL3.2", "fingerL4.2"}};
    static final String[][] FINGER_ROOTS = {{"fingerR1.1", "fingerR2.1", "fingerR3.1", "fingerR4.1"}, {"fingerL1.1", "fingerL2.1", "fingerL3.1", "fingerL4.1"}};
    static void fingers(TabulaModel model, State s, boolean air, float walkW, float speed, float age, float dt) {
        for (int w = 0; w < 2; w++) {
            float side = w == 0 ? 1f : -1f;
            AdvancedModelBox arm = model.getCube(w == 0 ? "armR1" : "armL1");
            if (arm == null) continue;
            float z = arm.rotateAngleZ, was = Float.isNaN(s.wingZ[w]) ? z : s.wingZ[w];
            s.wingZ[w] = z;
            if (air) {
                // the stroke's speed bends the fingers back against the air, a little and firmly, easing in and out
                float omega = dt > 1e-4f ? (z - was) / dt : 0f;
                s.arch[w] = approach(s.arch[w], Mth.clamp(-omega * 0.025f, -0.12f, 0.12f), 6f, dt);
                for (int f = 0; f < 4; f++) {
                    float k = 0.6f + 0.15f * f;                                       // the long outer fingers give the most
                    add(model, FINGER_TIPS[w][f], 0f, 0f, side * s.arch[w] * k);
                    add(model, FINGER_ROOTS[w][f], 0f, 0f, side * s.arch[w] * k * 0.4f);
                }
            } else {
                s.arch[w] = approach(s.arch[w], 0f, 3f, dt);
                // relaxed: a slow sway at the tips, more while walking (each step shakes them), each finger a little late
                float amp = 0.025f + 0.07f * walkW + 0.04f * Mth.clamp(speed * 4f, 0f, 1f) * (1f - walkW);
                for (int f = 0; f < 4; f++) {
                    float ph = age * (0.11f + 0.25f * walkW) - f * 0.55f + w * 1.3f;
                    add(model, FINGER_TIPS[w][f], amp * 0.6f * Mth.sin(ph), 0f, side * amp * Mth.sin(ph * 0.9f + 0.7f));
                }
            }
        }
    }

    static void corpse(TabulaModel model, EntityDragonBase d, float age) {
        State s = STATES.computeIfAbsent(d, k -> { State n = new State(); n.rnd = new java.util.Random(d.getId() * 31L + 7); return n; });
        float dt = s.lastAge < 0 ? 0.05f : Mth.clamp((age - s.lastAge) / 20f, 0f, 0.1f);
        s.lastAge = age;
        float bpu = d.getRenderSize() / 3f / 16f;
        boolean falling = !d.onGround() && !d.isInWater() && !groundNear(d);
        if (falling) {
            s.diedFalling = true;
            s.freeT += dt * 20f;
            float k = s.freeT;
            add(model, "BodyUpper", 0.3f * Mth.sin(k * 0.15f), 0f, k * 0.22f);
            add(model, "armR1", 0f, 0f, 0.5f * Mth.sin(k * 0.7f)); add(model, "armL1", 0f, 0f, -0.5f * Mth.sin(k * 0.6f + 1f));
            return;
        }
        s.freeT = 0f;
        if (!s.diedFalling || Clip.DOWN == null) return;      // died on its feet: Ice and Fire's own death pose
        Clip.DOWN.sample(model, Clip.DOWN.length * 0.5f, s.mv.a, false);
        Clip.set(model, s.mv.a, 1f, n -> true);
        AdvancedModelBox body = model.getCube("BodyUpper");
        if (body != null) body.rotationPointY = body.defaultPositionY - s.mv.a.lift;
        s.mv.lieCache.every = 40;
        Lie.bend(model, d, bpu, 1f, s.mv.lieCache);
        Gait.sitOnGround(model, d, bpu, 0f, true);
    }

    static void applyAlive(TabulaModel model, EntityDragonBase d, float age) {
        if (d.isModelDead()) { corpse(model, d, age); return; }
        State s = STATES.computeIfAbsent(d, k -> { State n = new State(); n.rnd = new java.util.Random(d.getId() * 31L + 7); return n; });
        float dt = s.lastAge < 0 ? 0.05f : Mth.clamp((age - s.lastAge) / 20f, 0f, 0.1f);
        s.lastAge = age;
        float partial = age - (float) Math.floor(age);
        // a hatchling on its owner's shoulder: none of the ground or the air (no steps, no feet on the ground below, no
        // flight), Ice and Fire's perched pose with our head and neck on top
        boolean perched = dev.iafvivo.Perch.perched(d);
        boolean air = steadyAir(d, s) && !perched;
        boolean asleep = d.isSleeping();
        boolean tired = Blink.isTired(d);
        float bpu = d.getRenderSize() / 3f / 16f;     // blocks per model unit

        float yaw = d.yBodyRot * Mth.DEG_TO_RAD;
        if (!Float.isNaN(s.lastYaw) && dt > 0) {
            float dy = Mth.wrapDegrees((yaw - s.lastYaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            s.yawVel = approach(s.yawVel, dy / dt, 8f, dt);
        }
        s.lastYaw = yaw;
        double speed = d.getDeltaMovement().horizontalDistance();

        if (s.eatAt > 0 && age >= s.eatAt) { s.eatAt = 0; if (!Moves.acting(s.mv)) Moves.start(s.mv, new Clip[]{Clip.EAT}, null, 0.2f, 0); }
        // acts: what the server sent (eating, stroked, refusing, the fall), and Ice and Fire's eating and roaring as ours
        ActClient.take(d, s.mv);
        // lying with its partner it is asleep, whatever the flag says this tick: held in place off its own feet, Ice and
        // Fire keeps waking it and the hold puts it back to sleep, and every flip would swap the whole body between
        // the sleeping and the awake layers (the shaking in the hug)
        if (s.mv.mode == 7 && Moves.acting(s.mv)) asleep = true;
        // taken to the air again: whatever was left of a fall (lying, getting up) is dropped at once (no flying lying down)
        if ((d.isFlying() || d.isHovering()) && Moves.acting(s.mv) && s.mv.mode == 2) {
            Clip c = Moves.actClip(s.mv);
            if (c == Clip.IMPACT || c == Clip.DOWN || c == Clip.GET_UP) s.mv.seq = null;
        }
        if ((d.onGround() || d.isInWater()) && dev.iafvivo.Grapple.tumbling(d) >= 0) dev.iafvivo.Grapple.untumble(d);   // down: no more spinning
        Object an = d.getAnimation();
        if (an != s.lastAnim) {
            s.lastAnim = an;
            if (!Moves.acting(s.mv) && !asleep) {
                // Ice and Fire's own (its AI: eating, roaring, its attacks) played as ours
                if (an == EntityDragonBase.ANIMATION_EAT) {
                    // something found on the ground: now and then a sniff at it first
                    if (s.rnd.nextFloat() < 0.4f) { dev.iafvivo.Acts.sniff(d, 1.1f); s.eatAt = age + 22f; }
                    else Moves.start(s.mv, new Clip[]{Clip.EAT}, null, 0.2f, 0);
                }
                else if (an == EntityDragonBase.ANIMATION_ROAR || an == EntityDragonBase.ANIMATION_EPIC_ROAR) Moves.start(s.mv, new Clip[]{Clip.ROAR}, null, 0.2f, 0);
                else if (an == EntityDragonBase.ANIMATION_BITE) Moves.start(s.mv, new Clip[]{air ? Clip.AIR_CLAWS : Clip.BITE}, null, 0.1f, air ? 2 : 0);
                else if (an == EntityDragonBase.ANIMATION_SHAKEPREY) Moves.start(s.mv, new Clip[]{Clip.SHAKE_PREY}, null, 0.1f, 0);
                else if (an == EntityDragonBase.ANIMATION_TAILWHACK) Moves.start(s.mv, new Clip[]{Clip.TAIL_WHIP}, null, 0.1f, 0);
                else if (an == EntityDragonBase.ANIMATION_WINGBLAST) Moves.start(s.mv, new Clip[]{Clip.WING_BUFFET}, null, 0.1f, 0);
                else if (an == EntityDragonBase.ANIMATION_FIRECHARGE) Moves.start(s.mv, new Clip[]{Clip.FIRE_BLAST}, null, 0.1f, 1);
            }
        }
        boolean planted = !air && !asleep && !d.isInWater() && !perched;
        // a standing turn (Lock): its clip moves the neck, leans and lifts the body (the 180 is a hop); the feet are
        // still ours (Gait carries them through the hop)
        dev.iafvivo.Lock.Turn sturn = planted ? dev.iafvivo.Lock.standingTurn(d) : null;
        float tw = sturn != null ? sturn.weight(partial) : 0f, tt = sturn != null ? sturn.time(partial) : 0f, side = sturn != null ? sturn.side() : 1f;
        float hopLift = sturn != null ? sturn.clip.lift(tt) : 0f;                                      // units
        float hopPitch = sturn != null ? sturn.clip.pitch(tt) * Mth.DEG_TO_RAD * tw : 0f;
        boolean sitting = planted && d.isInSittingPose();
        // attacks, roars and fire: Ice and Fire's neck and tail are blended in (smoothly, no jump in or out)
        boolean acting = d.getAnimation() != dev.vladeezyy.rampart.animation.IAnimatedEntity.NO_ANIMATION || d.isBreathingFire();
        // waking up: Ice and Fire's get-up (2 s) plays out before our own steps take over
        boolean waking = !asleep && d.sleepProgress > 0f;
        boolean onFeet = d.onGround() || groundNear(d);
        boolean walking = planted && !sitting && !waking && onFeet;
        if (Moves.tick(d, s.mv, air && !asleep, d.level().getGameTime())) walking = false;   // landing: the animation's feet
        // an act on its feet takes the whole body (it stands still meanwhile); sitting, flying or moving only the neck and tail
        // breathing fire: drawing breath, the stream (as long as it lasts), letting it die (neck and body only: the aim stays)
        boolean fire = d.isBreathingFire();
        if (fire != s.fireOn) {
            s.fireOn = fire;
            if (fire) d.level().playLocalSound(d.getX(), d.getY(), d.getZ(), dev.iafvivo.Roars.FIRE.get(), net.minecraft.sounds.SoundSource.HOSTILE,
                    2.5f, Math.max(0.7f, 1.2f - 0.05f * dev.iafvivo.Stride.size(d)), false);
            if (fire && (!Moves.acting(s.mv) || s.mv.mode == 1)) Moves.start(s.mv, new Clip[]{Clip.FIRE_IN, Clip.FIRE}, new float[]{0.6f, 600f}, 0.15f, 1);
            else if (!fire && (Moves.actClip(s.mv) == Clip.FIRE || Moves.actClip(s.mv) == Clip.FIRE_IN)) Moves.start(s.mv, new Clip[]{Clip.FIRE_OUT}, null, 0.05f, 1);
        }
        // ---- sitting down, standing up, lying down to sleep, getting up: played as an animal does them ----
        {
            boolean ground = !air && !perched && !d.isInWater() && !d.isVehicle() && !d.isPassenger();
            Clip move = null;
            if (s.postureInit && ground && !Moves.acting(s.mv)) {
                if (asleep && !s.wasAsleep) move = Clip.LIE_DOWN;
                else if (!asleep && s.wasAsleep) move = Clip.WAKE_UP;
                else if (!asleep && sitting && !s.wasSitting) move = Clip.SIT_IN;
                else if (!asleep && !sitting && s.wasSitting && !waking) move = Clip.SIT_OUT;
            }
            if (move != null) { Moves.start(s.mv, new Clip[]{move}, null, 0.2f, 2); s.blend.quick = true; }
            // it starts to move off (or takes off) in the middle: the move ends there, eased
            Clip now = Moves.actClip(s.mv);
            if (Clip.posture(now) && (!ground || speed > 0.08 || now == Clip.SIT_IN && !sitting || now == Clip.SIT_OUT && sitting
                    || now == Clip.LIE_DOWN && !asleep || now == Clip.WAKE_UP && asleep))
                s.mv.segLen[s.mv.segI] = Math.min(s.mv.segLen[s.mv.segI], s.mv.segT + 0.01f);
            s.wasAsleep = asleep; s.wasSitting = sitting; s.postureInit = true;
        }
        int mode = s.mv.mode;
        boolean actUpper = mode == 1 || mode >= 3 && mode <= 5 || (mode == 0 && (air || sitting || asleep || d.isInWater() || speed > 0.03));
        // on its feet an act is hybrid: its motion on top of the living pose (steps, the body on the terrain, the tail),
        // the legs fitted to the ground after; only a fall (lying flat) takes the whole body
        int actHow = actUpper || perched ? 1 : mode == 2 || mode == 7 ? 2 : 0;
        if (Moves.acting(s.mv) && actHow == 2) walking = false;
        Gait.Rest rest = walking ? Gait.rest(model) : null;
        if (rest == null) walking = false;
        long tick = d.level().getGameTime();
        if (tick != s.sampledTick) {
            s.sampledTick = tick;
            double dyStep = Double.isNaN(s.lastY) ? 0 : d.getY() - s.lastY;
            s.lastY = d.getY();
            s.stepDy = 0;
            if (walking && Math.abs(dyStep) > 0.25 && Math.abs(dyStep) < 6 * bpu + 0.5) {   // stepped up/down a block: keep the body where it was
                s.lift -= (float) dyStep; s.stepDy = (float) dyStep;
            }
            if (walking) {
                s.feet.rest = rest;
                Gait.tick(d, s.feet, bpu, d.getY());
                bodyFromFeet(d, s, bpu);
            } else {
                s.feet.init = false; s.tRear = 0f;
                if (planted && (sitting || asleep)) restOnSlope(d, s, bpu);   // resting: flat = Ice and Fire's pose; on a slope it lies along it
                else { s.tPitch = 0; s.tLift = 0; s.tRoll = 0; }
            }
            if (walking) Tail.tick(d, s.tail, rest, bpu, s.pitch + s.sAcc.x + hopPitch, s.lift + hopLift * bpu, s.hipNow, acting);
            else s.tail.init = false;
            if (planted && !asleep) headGuard(d, s, bpu); else { s.tHeadUp = 0; s.hx = Double.NaN; }
            if (!asleep) chooseLook(d, s, tick, tired, air);
            // ---- drives: what the body turned this tick bends the neck into the turn and drags the tail out of it ----
            float turn = asleep ? 0f : Mth.wrapDegrees(d.yBodyRot - d.yBodyRotO);   // deg/tick, > 0 turning right
            for (int i = 0; i < NECK.length; i++) {
                s.neckDrvO[i] = s.neckDrv[i];
                s.neckDrv[i] = Mth.clamp(s.neckDrv[i] * NECK_DEC[i] + turn * NECK_STR[i], -NECK_MAX[i], NECK_MAX[i]);
            }
            for (int i = 0; i < TAIL.length; i++) {
                s.tailDrvO[i] = s.tailDrv[i];
                s.tailDrv[i] = Mth.clamp(s.tailDrv[i] * TAIL_DEC[i] + turn * TAIL_STR[i], -TAIL_MAX[i], TAIL_MAX[i]);
            }
            // ---- leaning into turns and pitching with speed changes (ground) ----
            double yawR = d.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 mv = d.getDeltaMovement();
            double fwd = planted ? -mv.x * Math.sin(yawR) + mv.z * Math.cos(yawR) : 0;
            double acc = Double.isNaN(s.lastFwd) ? 0 : fwd - s.lastFwd;
            s.lastFwd = fwd;
            s.tLeanG = planted && !sitting ? (float) -Math.atan(Math.abs(fwd) * turn * Mth.DEG_TO_RAD / 0.08) * 0.5f : 0f;
            s.tAcc = planted && !sitting ? (float) Mth.clamp(acc * 5.0, -0.105, 0.105) : 0f;
        }

        // ---- off the ground (taking off, flying): whatever the ground had tilted is let go of at once ----
        if (air) {
            s.pitch = approach(s.pitch, 0f, 10f, dt); s.lift = approach(s.lift, 0f, 10f, dt);
            s.roll = approach(s.roll, 0f, 10f, dt); s.rear = approach(s.rear, 0f, 10f, dt); s.tRear = 0f;
        }
        // ---- body: steady; it only follows where the feet stand (small corrections slowly, big ones fast) ----
        float ep = Math.min(1f, Math.abs(s.tPitch - s.pitch) / 0.5f), el = Math.min(1f, Math.abs(s.tLift - s.lift));
        s.pitch = ease(s.pitch, s.tPitch, 1.5f + 6f * ep, (0.3f + 2.2f * ep) * dt, dt);
        s.lift = ease(s.lift, s.tLift, 1.5f + 6f * el, (0.4f + 3f * el) * dt, dt);
        s.roll = ease(s.roll, planted ? s.tRoll : 0f, 3f, 0.6f * dt, dt);
        float yawRateTick = s.yawVel / 20f;
        boolean dancing = ActClient.dance(d) != null;
        float leanT = air && !dancing ? Mth.clamp((float) -Math.atan(speed * yawRateTick / 0.06) * 0.7f, -0.6f, 0.6f) : 0f;   // banks into the turn
        s.lean = ease(s.lean, leanT, air ? 2.2f : 6f, (air ? 0.9f : 2f) * dt, dt);   // in the air the bank rolls in and out slowly
        // ridden flight: nose up when climbing, nose down when descending (a steep descent is a dive, wings folded)
        float fp = 0f;
        if (air && d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player) {
            Vec3 mv = d.getDeltaMovement();
            fp = Mth.clamp((float) -Math.atan2(mv.y, Math.max(0.2, mv.horizontalDistance())), -1.1f, 1.0f);
        }
        s.fpitch = ease(s.fpitch, fp, 1.8f, 0.8f * dt, dt);

        // ---- neck and tail: ours on its feet; Ice and Fire's in the air, sitting and asleep. In attacks and roars
        // the neck is blended into Ice and Fire's, the tail stays ours (it keeps the body's inertia, only swings harder) ----
        s.own = approach(s.own, walking ? 1f : 0f, 4f, dt);
        s.act = approach(s.act, acting ? 1f : 0f, 6f, dt);
        float mine = s.own * (1f - s.act), tailOwn = s.own;
        if (mine > 0.001f) for (String n : NECK) toRest(model.getCube(n), mine);
        if (tailOwn > 0.001f) for (String n : TAIL) toRest(model.getCube(n), tailOwn);

        AdvancedModelBox body = model.getCube("BodyUpper");
        if (walking && body != null) {
            // the feet carry the body now: drop Ice and Fire's walk-cycle bob and roll of the body
            body.rotationPointY = body.defaultPositionY;
            body.rotateAngleX = body.defaultRotationX; body.rotateAngleZ = body.defaultRotationZ;
            AdvancedModelBox lower = model.getCube("BodyLower");
            if (lower != null) { lower.rotateAngleX = lower.defaultRotationX; lower.rotateAngleZ = lower.defaultRotationZ; }
        }
        // ---- in the air (and landing): the editor's wing beat, hover, glide, dive, take off, landing ----
        Moves.air(model, d, s.mv, air && !asleep, dt);
        // ---- two dragons in the air, as eagles fight. Circling up they fly round each other, eyes on each other. The
        // charge: one stoops from above, the other rolls onto its back, talons up. Locked: the talons gripping each
        // other's between them, bellies turned to each other, spinning and tumbling down; the jaws snap only with a bite ----
        Entity partner = dev.iafvivo.Grapple.partner(d);
        if (partner == null) partner = dev.iafvivo.Grapple.helping(d);      // a third clinging on: held to that one as in a hold
        s.grabW = approach(s.grabW, partner != null ? 1f : 0f, 5f, dt);
        if (s.grabW > 0.01f && partner instanceof EntityDragonBase o) {
            float g = s.grabW;
            boolean climb = dev.iafvivo.Grapple.climbing(d);
            float gSide = dev.iafvivo.Grapple.first(d) ? 1f : -1f;
            float obpu = o.getRenderSize() / 3f / 16f;
            float chestY = dev.iafvivo.Hitbox.GROUND - 12f;
            Vec3 myC = d.getPosition(partial).add(0, chestY * bpu, 0);
            Vec3 oC = o.getPosition(partial).add(0, chestY * obpu, 0);
            Vector3f to = toModel(d, oC, bpu, partial);
            float elev = (float) Math.atan2(-(to.y - chestY), Math.max(0.5f, -to.z));   // > 0: the other is above
            if (climb && dev.iafvivo.Grapple.charging(d)) {
                if (dev.iafvivo.Grapple.stooping(d)) {
                    // the stoop: nose down at the other, wings half folded back, both feet thrown forward at it
                    add(model, "BodyUpper", Mth.clamp(-elev * 0.8f, 0f, 0.9f) * g, 0f, 0f);
                    add(model, "armR1", 0f, -0.35f * g, 0.25f * g); add(model, "armL1", 0f, 0.35f * g, -0.25f * g);
                } else {
                    // rolling onto its back, belly and talons up at the one coming down
                    add(model, "BodyUpper", -Mth.clamp(0.6f + elev * 0.5f, 0.3f, 1.2f) * g, 0f, 2.3f * g * gSide);
                }
                Lie.reachPath(model, new String[]{"BodyUpper", "BodyLower", "ThighR", "LegR"}, 2, new Vector3f(0, 6.5f, 1f), new Vector3f(to).add(-3f, 0, 0), g * 0.9f);
                Lie.reachPath(model, new String[]{"BodyUpper", "BodyLower", "ThighL", "LegL"}, 2, new Vector3f(0, 6.5f, 1f), new Vector3f(to).add(3f, 0, 0), g * 0.9f);
                add(model, "Jaw", 0.35f * g, 0f, 0f);
            } else if (climb) {
                // circling: flying along, banked into the circle, nose up as it climbs; the eyes on the other
                double vy = d.getY() - d.yo, vh = Math.sqrt((d.getX() - d.xo) * (d.getX() - d.xo) + (d.getZ() - d.zo) * (d.getZ() - d.zo));
                float climbPitch = (float) -Math.atan2(vy, Math.max(0.2, vh)) * 0.7f;
                add(model, "BodyUpper", climbPitch * g, 0f, Mth.clamp(-s.yawVel * 0.35f, -0.6f, 0.6f) * g);
                Lie.face(model, toModel(d, o.getEyePosition(partial), bpu, partial), 0.8f * g, 0f);
            } else {
                // locked: the belly turned to the other (on its back when the other is over it, as the pair tumbles)
                float back = Mth.clamp(Mth.HALF_PI + elev, 0.3f, 2.4f);
                add(model, "BodyUpper", -back * g, 0f, 0.15f * g * gSide * Mth.sin(age * 0.09f));
                // the talons: both feet to the middle of the pair, a little apart, gripping the other's
                Vec3 mid = myC.add(oC).scale(0.5);
                Vector3f m = toModel(d, mid, bpu, partial);
                float grip = 0.5f * Mth.sin(age * 0.5f);                             // the grip shifts and tugs
                Lie.reachPath(model, new String[]{"BodyUpper", "BodyLower", "ThighR", "LegR"}, 2, new Vector3f(0, 6.5f, 1f), new Vector3f(m).add(-2.5f, grip, 0), g * 0.85f);
                Lie.reachPath(model, new String[]{"BodyUpper", "BodyLower", "ThighL", "LegL"}, 2, new Vector3f(0, 6.5f, 1f), new Vector3f(m).add(2.5f, -grip, 0), g * 0.85f);
                // the neck curls toward the other's neck, jaws ready (they close only when it bites)
                Vec3 of = Vec3.directionFromRotation(0, o.yBodyRot);
                Vec3 neck = o.getPosition(partial).add(of.scale(15 * obpu)).add(0, (dev.iafvivo.Hitbox.GROUND - 11.5f) * obpu, 0);
                Lie.reachPath(model, new String[]{"BodyUpper", "Neck1", "Neck2", "Neck3", "Head"}, 1, new Vector3f(0, 1.4f, -7.8f), toModel(d, neck, bpu, partial), g * 0.5f);
                add(model, "Jaw", 0.12f * g, 0f, 0f);
                // wings flailing: hard, uneven beats
                add(model, "armR1", 0f, 0f, 0.35f * g * Mth.sin(age * 0.41f)); add(model, "armL1", 0f, 0f, -0.35f * g * Mth.sin(age * 0.47f + 1f));
            }
        }
        // ---- the pair's dance in the air: banked round the spiral, nose up climbing and down diving, eyes on the other ----
        int[] dance = ActClient.dance(d);
        s.danceW = approach(s.danceW, dance != null && air ? 1f : 0f, 3f, dt);
        if (s.danceW > 0.01f) {
            float g = s.danceW;
            double vy = d.getY() - d.yo, vh = Math.sqrt((d.getX() - d.xo) * (d.getX() - d.xo) + (d.getZ() - d.zo) * (d.getZ() - d.zo));
            s.danceP = approach(s.danceP, (float) -Math.atan2(vy, Math.max(0.4, vh)) * 0.5f, 1.2f, dt);
            boolean held = Moves.acting(s.mv) && s.mv.mode == 6;             // talons locked (one on its back): no bank or bend of its own, the hold turns them
            s.danceB = approach(s.danceB, held ? 0f : Mth.clamp(-s.yawVel * 0.2f, -0.3f, 0.3f), 1.0f, dt);   // a gentle bank only: never onto its side or back
            add(model, "BodyUpper", s.danceP * g, 0f, s.danceB * g);
            Entity o = dance != null ? d.level().getEntity(dance[0]) : null;
            if (o != null && !Moves.acting(s.mv)) Lie.face(model, toModel(d, o.getEyePosition(partial), bpu, partial), 0.15f * g, 0f);   // a glance, not the neck bent round
        }
        // ---- falling out of the sky (knocked out of a hold, dropped, or just falling): spinning, wings flailing,
        // until it catches itself or hits the ground ----
        long fell = dev.iafvivo.Grapple.tumbling(d);
        boolean freeFall = !air && !d.onGround() && !d.isInWater() && !d.isPassenger() && !asleep
                && d.yo - d.getY() > 0.3 && !groundNear(d) && dev.iafvivo.Grapple.partner(d) == null;
        s.freeT = freeFall ? s.freeT + dt * 20f : 0f;
        if ((fell >= 0 || s.freeT > 4f) && !air && !d.onGround() && !d.isInWater()) {
            float k = fell >= 0 ? (d.level().getGameTime() - fell) + partial : s.freeT;
            add(model, "BodyUpper", 0.3f * Mth.sin(k * 0.15f), 0f, k * 0.22f);
            add(model, "armR1", 0f, 0f, 0.5f * Mth.sin(k * 0.7f)); add(model, "armL1", 0f, 0f, -0.5f * Mth.sin(k * 0.6f + 1f));
        }
        // ---- turning in the air: the whole body curves into the turn: the chest leads, the hips and tail swing out
        // behind, the neck looks into it (the bank is added with the lean below) ----
        s.fTurn = approach(s.fTurn, air ? Mth.clamp(s.yawVel / 1.6f, -1f, 1f) * (1f - 0.7f * s.danceW) * (s.danceW > 0.01f && Moves.acting(s.mv) && s.mv.mode == 6 ? 0f : 1f) : 0f, 2.2f, dt);   // dancing: hardly bent; locked: not at all
        if (Math.abs(s.fTurn) > 0.002f) {
            add(model, "BodyLower", 0f, -0.3f * s.fTurn, 0.08f * s.fTurn);
            for (int i = 0; i < NECK.length; i++) add(model, NECK[i], 0f, 0.35f * s.fTurn * NECK_YAW_W[i], 0f);
            for (int i = 0; i < TAIL.length; i++) add(model, TAIL[i], 0f, -0.06f * s.fTurn * (i + 1) * 0.5f, 0f);
        }
        if (!walking) { s.mv.walkW = 0f; s.mv.runW = 0f; s.mv.idleW = 0f; }
        if (!(sitting && !waking)) s.mv.sitW = 0f;
        // leaning into turns, nose down when speeding up and up when slowing (BoD lean 1.4 Hz / pitch 1.6 Hz)
        s.sLean.step(planted ? s.tLeanG : 0f, 1.4f, 0.6f, 8f * Mth.DEG_TO_RAD, dt);
        s.sAcc.step(planted ? s.tAcc : 0f, 1.6f, 0.6f, 6f * Mth.DEG_TO_RAD, dt);
        float liftNow = s.lift + (1f - partial) * s.stepDy;
        if (body != null) {
            body.rotateAngleX += s.pitch + s.fpitch + s.sAcc.x;
            body.rotateAngleZ += s.roll + s.lean + s.sLean.x;
            body.rotationPointY -= liftNow / bpu;
            // the body's pivot sits at the chest: tilt on the ground about the hips instead (rearing up lifts the
            // chest and the hips stay where the hind legs hold them)
            body.rotationPointY += -body.defaultPositionZ * Mth.sin(s.pitch);
            if (sturn != null) {
                body.rotateAngleX += hopPitch;
                body.rotateAngleZ += sturn.clip.roll(tt) * Mth.DEG_TO_RAD * tw * side;
                body.rotationPointY += -hopLift - body.defaultPositionZ * Mth.sin(hopPitch);
            }
        }
        // the head holds steady: the neck takes back most of what the body tilts on the ground
        if (planted && !asleep) {
            float tp = s.pitch + s.sAcc.x, tr = s.roll + s.sLean.x;
            add(model, "Neck1", -tp * 0.3f, 0f, -tr * 0.3f);
            add(model, "Head", -tp * 0.45f, 0f, -tr * 0.5f);
        }
        // ---- gliding: open wings balance gently instead of shuddering ----
        s.glide = approach(s.glide, air && dev.iafvivo.Flight.state(d).gliding ? 1f : 0f, 3f, dt);   // eased in and out
        if (s.glide > 0.01f) {
            // carried on the wind: slow, uneven swells, each wing on its own
            float g = s.glide;
            float r1 = 0.06f * Mth.sin(age * 0.045f) + 0.03f * Mth.sin(age * 0.11f + 0.7f);
            float l1 = 0.06f * Mth.sin(age * 0.045f + 0.9f) + 0.03f * Mth.sin(age * 0.097f + 2.1f);
            float p1 = 0.025f * Mth.sin(age * 0.06f + 1.3f);
            add(model, "armR1", p1 * g, 0f, r1 * g); add(model, "armL1", p1 * g, 0f, -l1 * g);
        }

        // ---- limbs: own steps on the ground (rest pose + IK), or Ice and Fire's sitting pose put onto the ground ----
        if (walking && s.feet.init) {
            Gait.resetLimbs(model);
            // the body moves with its steps: the chest drops and rolls onto the planted wing, shoulders and hips twist
            // against each other (the hips calmly), the neck steadies the head, the tail counter-swings
            float wl = Gait.lifted(s.feet, 3, partial), wr = Gait.lifted(s.feet, 2, partial);
            float ll = Gait.lifted(s.feet, 1, partial), lr = Gait.lifted(s.feet, 0, partial);
            // each side of the body follows the limb attached to it, all the time
            double[] oFR = Gait.offset(d, s.feet, 2, bpu, partial), oFL = Gait.offset(d, s.feet, 3, bpu, partial);
            double[] oRR = Gait.offset(d, s.feet, 0, bpu, partial), oRL = Gait.offset(d, s.feet, 1, bpu, partial);
            float zw = 14f * bpu, zr = 7f * bpu, hu = 6f * bpu;
            float yawC = (float) ((oFL[0] - oFR[0]) / zw * 0.16);   // > 0 turns right
            float rollC = (float) ((oFR[1] - oFL[1]) / hu * 0.12) + (wr - wl) * 0.08f;
            float yawH = (float) Mth.clamp((oRL[0] - oRR[0]) / zr * 0.10, -0.2, 0.2);
            float gRollC = s.sRollC.step(rollC, 2.6f, 0.45f, 16f * Mth.DEG_TO_RAD, dt);   // > 0 raises the right side
            float gYawC = s.sYawC.step(yawC, 2.6f, 0.45f, 20f * Mth.DEG_TO_RAD, dt);
            // the hips go with the hind legs, step for step: they turn toward the leg that is ahead and drop on the
            // side whose leg is up (a fast, well-damped spring, so they keep time with the walk instead of lagging)
            float gYawH = s.sYawH.step(yawH, 3.2f, 0.8f, 12f * Mth.DEG_TO_RAD, dt);
            s.hipNow = gYawH;
            // a foot set down gives the body a small knock (wing-hands heavier than the hind feet)
            for (int i = 0; i < 4; i++) if (s.feet.landed[i]) { s.sBob.v += i >= 2 ? 6f : 3f; s.feet.landed[i] = false; }
            float gBob = s.sBob.step((wl + wr) * 0.8f + (ll + lr) * 0.3f, 3f, 0.6f, 3f, dt);       // units, dips on a swing
            float gNod = s.sNod.step(((wl + wr) - (ll + lr)) * 0.04f, 2.5f, 0.55f, 6f * Mth.DEG_TO_RAD, dt);
            if (body != null) {
                body.rotateAngleZ += gRollC;
                body.rotateAngleY += gYawC;
                body.rotateAngleX += gNod;
                body.rotationPointY += gBob;
            }
            AdvancedModelBox lower = model.getCube("BodyLower");
            if (lower != null) { lower.rotateAngleY += gYawH - gYawC; lower.rotateAngleZ += -gRollC * 0.3f - (lr - ll) * 0.07f; }
            add(model, "Neck1", -gNod * 0.5f, -gYawC * 0.5f, -gRollC * 0.6f);
            add(model, "Neck2", 0f, -gYawC * 0.3f, -gRollC * 0.3f);
            add(model, "Head", gNod * 0.5f, -gYawC * 0.2f, -gRollC * 0.1f);
            // the chest rears up from the waist: the chest pitches up, the hips stay level and in place on the legs
            s.rear = ease(s.rear, s.tRear, 3f, 1.5f * dt, dt);
            if (s.rear > 0.002f && body != null && lower != null) {
                Vector3f waist = new Vector3f(lower.rotationPointX, lower.rotationPointY, lower.rotationPointZ);
                Vector3f w1 = new org.joml.Matrix3f().rotationZYX(body.rotateAngleZ, body.rotateAngleY, body.rotateAngleX).transform(new Vector3f(waist));
                body.rotateAngleX -= s.rear;
                Vector3f w2 = new org.joml.Matrix3f().rotationZYX(body.rotateAngleZ, body.rotateAngleY, body.rotateAngleX).transform(new Vector3f(waist));
                body.rotationPointX += w1.x - w2.x; body.rotationPointY += w1.y - w2.y; body.rotationPointZ += w1.z - w2.z;
                lower.rotateAngleX += s.rear * (1f - HIP_FOLLOW);   // the hips tip up with the chest too (no raised rump)
                add(model, "Neck1", s.rear * 0.35f, 0f, 0f);          // the neck takes some of it back: the head looks ahead
                add(model, "Head", s.rear * 0.25f, 0f, 0f);
            }
            // the walk's nod and bob, the flap-run's raised chest, standing about (before the legs are fitted)
            Moves.feet(model, d, s.mv, s.feet, s.feet.still > 60 && !d.isVehicle() && !acting && sturn == null, partial, dt);
            Gait.pose(model, d, s.feet, bpu, partial, s.lift);
            Moves.runWings(model, s.mv);
            // the wing's finger tips stand up as it swings forward (as the reference walk)
            for (int w = 2; w < 4; w++) {
                float up = -0.24f * Gait.lifted(s.feet, w, partial) * s.mv.walkW;
                String ws = w == 2 ? "R" : "L";
                for (int f = 1; f <= 4; f++) add(model, "finger" + ws + f + ".1", up, 0f, 0f);
            }
        } else if (perched) {
            s.feet.init = false;   // nothing put onto the ground: it holds on where Ice and Fire seats it
        } else if (sitting || waking || (asleep && !air && !d.isInWater())) {
            if (sitting && !waking) Moves.sit(model, d, s.mv, true, tired, tick, s.rnd, dt);   // breathing, looking about, the tail; a yawn or a shake
            if (asleep && !air && !d.isInWater()) Lie.sleepBody(model, d, bpu, s.mv.lieCache);   // asleep: the body along the ground under it
            Gait.sitOnGround(model, d, bpu, partial, !asleep, true, !asleep);   // Ice and Fire's pose, each limb end put onto the ground (asleep the wings stay wrapped as they are)
        }

        // ---- tail: asleep it lies where it fell (Ice and Fire's swaying averaged out), now and then it shifts over to
        // another spot or gives a slow, gentle thump; awake it never jumps from one pose to the next, and a slow wave
        // always runs down it ----
        float avgK = 1f - (float) Math.exp(-0.4f * dt), smK = 1f - (float) Math.exp(-3f * dt);
        if (asleep) {
            if (age >= s.tailNext) {
                s.tailNext = age + 400 + s.rnd.nextInt(700);
                if (s.rnd.nextInt(3) == 0) s.tailThump = age;                        // a slow thump
                else s.tailShiftT = (s.rnd.nextFloat() - 0.5f) * 0.5f;              // over to another spot
            }
            if (age >= s.headNext) {                                                 // now and then it turns its head the other way
                s.headNext = age + 500 + s.rnd.nextInt(900);
                s.headSideT = (s.rnd.nextFloat() * 2f - 1f);
            }
        } else { s.tailShiftT = 0f; s.tailNext = Math.max(s.tailNext, age + 200); s.headSideT = 0f; s.headNext = Math.max(s.headNext, age + 300); }
        s.tailShift = approach(s.tailShift, s.tailShiftT, 0.5f, dt);
        s.headSide = approach(s.headSide, s.headSideT, 0.35f, dt);
        float thump = age - s.tailThump < 40f ? Mth.sin((age - s.tailThump) / 40f * Mth.PI) : 0f;
        float wave = asleep ? 0f : air ? 0.035f : 0.05f;
        for (int i = 0; i < TAIL.length; i++) {
            AdvancedModelBox tb = model.getCube(TAIL[i]);
            if (tb == null) continue;
            if (!s.avgInit) { s.avgX[i] = tb.rotateAngleX; s.avgY[i] = tb.rotateAngleY; s.smX[i] = tb.rotateAngleX; s.smY[i] = tb.rotateAngleY; }
            s.avgX[i] += (tb.rotateAngleX - s.avgX[i]) * avgK;
            s.avgY[i] += (tb.rotateAngleY - s.avgY[i]) * avgK;
            s.smX[i] += Clip.wrap(tb.rotateAngleX - s.smX[i]) * smK;
            s.smY[i] += Clip.wrap(tb.rotateAngleY - s.smY[i]) * smK;
            float along = (i + 1f) / TAIL.length;
            if (asleep) {
                tb.rotateAngleX = s.avgX[i] - 0.05f * thump * along;
                tb.rotateAngleY = s.avgY[i] + s.tailShift * along + 0.006f * Mth.sin(age * 0.05f - i * 0.5f);
            } else {
                tb.rotateAngleX = s.smX[i] + wave * 0.4f * Mth.sin(age * 0.037f - i * 0.6f + 1.3f);
                tb.rotateAngleY = s.smY[i] + wave * along * Mth.sin(age * 0.045f - i * 0.55f);
            }
        }
        s.avgInit = true;
        // ---- tail: on its feet, the physical chain (Tail); in the air and sitting Ice and Fire's pose, which drags
        // out in turns ----
        for (int i = 0; i < TAIL.length; i++) {
            float y = Mth.lerp(partial, s.tail.yawO[i], s.tail.yaw[i]), x = Mth.lerp(partial, s.tail.pitchO[i], s.tail.pitch[i]);
            float drag = -Mth.lerp(partial, s.tailDrvO[i], s.tailDrv[i]) * Mth.DEG_TO_RAD * (1f - tailOwn);   // turning right: it stays out to the right
            float sag = -s.hurtW * (i < 2 ? 0.12f : 0.05f);                  // worn out: the tail hangs down to the ground (and drags)
            add(model, TAIL[i], (s.tail.init ? x * tailOwn : 0f) + sag, (s.tail.init ? y * tailOwn : 0f) + drag, 0f);
        }

        // ---- asleep: neck, tail and the folded wings lie on the ground as it is (never in it, never over nothing) ----
        if (asleep && !air && !d.isInWater()) {
            if (!Moves.acting(s.mv)) { add(model, "Head", 0.27f, 0f, 0f); sleepHead(model, s, 1f); }   // the chin down onto the ground; turned now one way, now the other
            Lie.sleepChains(model, d, bpu, s.mv.lieCache);
        }

        // ---- neck and head: look around, follow things, sniff the air; lifted clear of the ground ----
        s.headUp = approach(s.headUp, s.tHeadUp, 8f, dt);
        if (!asleep) {
            float rate = s.aiming ? 9f : (tired ? 1.6f : 3.2f);
            s.lookYaw = approach(s.lookYaw, s.tLookYaw, rate, dt);
            s.lookPitch = approach(s.lookPitch, s.tLookPitch, rate, dt);
            float hp = d.getMaxHealth() > 0 ? d.getHealth() / d.getMaxHealth() : 1f;
            s.hurtW = approach(s.hurtW, planted && !s.aiming ? Mth.clamp((0.5f - hp) / 0.3f, 0f, 1f) : 0f, 1.5f, dt);
            float droop = (tired && !s.aiming ? 0.12f : 0f) + 0.35f * s.hurtW;
            float sniff = tick < s.sniffUntil ? 0.035f * Mth.sin(age * 2.6f) : 0f;   // quick little head bobs
            float alive = s.aiming ? 0f : 1f;                                       // a slow, breathing sway of the neck
            // standing about or sitting the animation looks around: our own glances step back (not a followed creature)
            s.glance = approach(s.glance, s.focus == null && !s.aiming ? 1f - 0.8f * Math.max(s.mv.idleW, s.mv.sitW) : 1f, 2.5f, dt);
            float glance = s.glance;
            // a standing turn: the clip's neck (the head leads round); the neck's own turn-lead steps back meanwhile
            for (int i = 0; i < NECK.length; i++) {
                float px = (s.lookPitch * glance + droop - s.headUp) * NECK_PITCH_W[i] + (i == 3 ? sniff : 0f)
                         + alive * 0.025f * Mth.sin(age * 0.041f + i * 0.4f);
                float py = s.lookYaw * glance * NECK_YAW_W[i] * (1f - tw) + Mth.lerp(partial, s.neckDrvO[i], s.neckDrv[i]) * Mth.DEG_TO_RAD * (1f - tw)
                         + alive * 0.03f * Mth.sin(age * 0.027f + 0.8f + i * 0.3f);
                float pz = 0f;
                float[] c = sturn != null ? sturn.clip.bone(NECK[i], tt) : null;
                if (c != null) { px += c[0] * Mth.DEG_TO_RAD * tw; py += c[1] * Mth.DEG_TO_RAD * tw * side; pz += c[2] * Mth.DEG_TO_RAD * tw * side; }
                add(model, NECK[i], px, py, pz);
            }
        } else if (s.headUp > 0.001f) {
            for (int i = 0; i < NECK.length; i++) add(model, NECK[i], -s.headUp * NECK_PITCH_W[i], 0f, 0f);
        }
        // ---- refusing a drop: mouth open, head shaking ----
        Long said = Stride.COMPLAINED.get(d.getId());
        if (said != null) {
            float ct = (tick - said) + partial;
            if (ct > 30f || ct < 0f) Stride.COMPLAINED.remove(d.getId());
            else {
                float w = 1f - ct / 30f, open = Math.min(1f, ct / 3f) * w;
                add(model, "Jaw", 0.55f * open, 0f, 0f);
                add(model, "Neck3", 0f, 0.12f * w * Mth.sin(ct * 1.3f), 0f);
                add(model, "Head", -0.1f * open, 0.28f * w * Mth.sin(ct * 1.3f + 0.5f), 0.12f * w * Mth.sin(ct * 1.3f + 0.5f));
            }
        }
        if (planted && !asleep) headSpot(model, d, s, bpu, partial);
        // ---- an act over all of it; knocked flat, the body bends onto the ground under it ----
        Moves.act(model, s.mv, actHow, dt);
        // lying with its partner: the pose as drawn, then the body flat on the ground under it (never in it), the limbs
        // put down, and the tail left to fall where it falls: onto the ground, over the other
        if (s.mv.mode == 7 && Moves.acting(s.mv) && !air && !d.isInWater()) {
            // they stay as they lay; only the head turns a little now and then. The two tails fall to either side, so
            // the top one comes down onto the ground beside the other's, not through it
            Clip pc = Moves.actClip(s.mv);
            sleepHead(model, s, pc == Clip.SLEEP_SIDE_R || pc == Clip.SLEEP_SIDE ? 0.3f : 0.6f);
            float tailSide = pc == Clip.SLEEP_TOP ? 1f : pc == Clip.SLEEP_UNDER ? -1f : 0f;
            for (int i = 0; i < 3 && tailSide != 0f; i++) add(model, TAIL[i], 0f, tailSide * TAIL_APART[i] * s.mv.actW, 0f);
            if (pc == Clip.SLEEP_TOP) Lie.drapeTail(model, d, bpu, s.mv.lieCache);
            else {
                Lie.sleepBody(model, d, bpu, s.mv.lieCache);
                Gait.sitOnGround(model, d, bpu, partial, false, true, false);
                Lie.sleepChains(model, d, bpu, s.mv.lieCache);
                // whatever the pose drew: the folded wings, the neck and the tail never sink into the ground
                Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.WING_R, Lie.CLAW_R, 0, 0.5f);
                Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.WING_L, Lie.CLAW_L, 0, 0.5f);
                Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.NECK, Lie.HEAD_END, 0, 0.3f);
                Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.TAIL, Lie.TAIL_END, 1, 0.5f);
            }
        }
        if (s.mv.lie > 0.01f && !air) Lie.bend(model, d, bpu, s.mv.lie, s.mv.lieCache);
        // what it roars at (or sniffs) it faces: the head follows it, eye to eye in a challenge
        Entity at = Moves.acting(s.mv) && s.mv.target >= 0 ? d.level().getEntity(s.mv.target) : null;
        if (at == null && Moves.actClip(s.mv) == Clip.ROAR && s.focus != null && s.focus.isAlive()) at = s.focus;
        if (at != null && !watchable(d, at, 32 + 3 * dev.iafvivo.Stride.size(d))) at = null;     // never its rider, nothing behind or far off
        if (s.faceAt != null && !watchable(d, s.faceAt, 40 + 3 * dev.iafvivo.Stride.size(d))) s.faceAt = null;
        s.faceW = approach(s.faceW, at != null && !asleep ? s.mv.actW : 0f, Moves.actClip(s.mv) == Clip.BITE ? 14f : 4f, dt);
        if (at != null) { s.faceAt = at; }
        if (Moves.actClip(s.mv) == Clip.ROAR_FAR && s.mv.actW > 0.01f && !air)
            Lie.face(model, new Vector3f(0f, dev.iafvivo.Hitbox.GROUND - 80f, -30f), 0.85f * s.mv.actW, 0f);
        if (s.faceW > 0.01f && s.faceAt != null && s.faceAt.isAlive()) {
            Vec3 eye = s.faceAt.getEyePosition(partial);
            boolean rude = Moves.actClip(s.mv) == Clip.ROAR_CHALLENGE || Moves.actClip(s.mv) == Clip.BITE;   // a bite: the jaws right onto it, high or low
            Lie.face(model, toModel(d, eye, bpu, partial), s.faceW, rude ? 1f : 0f);
        }
        // the pair's head bump: the forehead brought to the other's head, whatever its size and the ground between them
        Clip nz = Moves.actClip(s.mv);
        if ((nz == Clip.NUZZLE || nz == Clip.NUZZLE_R || nz == Clip.NUZZLE_RUB || nz == Clip.NUZZLE_RUB_R) && at != null && s.mv.actW > 0.01f && !asleep) {
            Vec3 head = d.getPosition(partial).add(Vec3.directionFromRotation(0, d.yBodyRot).scale(24 * bpu)).add(0, 12 * bpu, 0);
            Vec3 other = at.getEyePosition(partial);
            Vec3 off = head.subtract(other);
            double gap = Math.min(1.0, at.getBbWidth() * 0.25);              // just short of it: forehead to forehead, never into it
            Vec3 near = off.lengthSqr() > 1e-4 ? other.add(off.normalize().scale(gap)) : other;
            Lie.reach(model, toModel(d, near, bpu, partial), 0.8f * s.mv.actW);
        }
        // the legs back on the ground under what the act did to the body (a foot it lifted on purpose stays up)
        if (Moves.acting(s.mv) && actHow == 0 && planted) Gait.sitOnGround(model, d, bpu, partial, true, true);
        // a whole drawn act on the ground too: feet and wing-hands that are down meet the ground as it is here (one
        // it lifts on purpose stays up)
        else if (Moves.acting(s.mv) && actHow == 2 && planted && s.mv.mode != 7 && s.mv.lie < 0.01f) Gait.sitOnGround(model, d, bpu, partial, true, false);
        // ---- never into the ground: neck, head and tail are lifted clear of it, whatever moved them ----
        if (planted && !asleep && s.mv.lie < 0.01f) {
            if (Moves.acting(s.mv)) {                                          // whatever an act drew: the wings never into it either
                Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.WING_R, Lie.CLAW_R, 0, 0.3f);
                Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.WING_L, Lie.CLAW_L, 0, 0.3f);
            }
            Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.TAIL, Lie.TAIL_END, 1, 1.0f);
            Lie.keepAbove(model, d, bpu, s.mv.lieCache, Lie.NECK, Lie.HEAD_END, 0, 2.0f);
        }
        // ---- sniffing where its wandering ended: nose down to the ground just ahead, little quick snuffles ----
        boolean sniffing = dev.iafvivo.Acts.sniffing(d) && !air && !asleep;
        if (sniffing && s.sniffW < 0.05f) d.level().playLocalSound(d.getX(), d.getY(), d.getZ(), net.minecraft.sounds.SoundEvents.SNIFFER_SNIFFING,
                net.minecraft.sounds.SoundSource.NEUTRAL, 1.2f, 0.6f, false);
        s.sniffW = approach(s.sniffW, sniffing ? 1f : 0f, 2.5f, dt);
        if (s.sniffW > 0.01f) {
            Entity what = s.mv.target >= 0 ? d.level().getEntity(s.mv.target) : null;
            if (what != null && what.isAlive()) {
                // at it: the muzzle to the nearest side of it, a little short (never into it)
                var box = what.getBoundingBox();
                Vec3 head = d.getPosition(partial).add(Vec3.directionFromRotation(0, d.yBodyRot).scale(24 * bpu)).add(0, 12 * bpu, 0);
                Vec3 near = new Vec3(Mth.clamp(head.x, box.minX, box.maxX), Mth.clamp(head.y, box.minY + 0.2, box.maxY), Mth.clamp(head.z, box.minZ, box.maxZ));
                Vec3 off = head.subtract(near);
                if (off.lengthSqr() > 1e-4) near = near.add(off.normalize().scale(0.35));
                Vector3f p = toModel(d, near, bpu, partial).add(0, 0.5f * Mth.sin(age * 1.7f), 0);
                Lie.reach(model, p, s.sniffW);
            } else {
                float nose = dev.iafvivo.Hitbox.GROUND - 3.5f + 0.6f * Mth.sin(age * 1.7f);
                Lie.reach(model, new Vector3f(0.8f * Mth.sin(age * 0.13f), nose, -24f), s.sniffW);
            }
            add(model, "Head", 0.25f * s.sniffW, 0f, 0f);
        }
        // ---- asking to be stroked: the head brought to exactly where its hit box is held (Hitbox.askHead), the tail wagging ----
        s.askW = approach(s.askW, dev.iafvivo.Acts.asking(d) && !air && !asleep ? 1f : 0f, 3f, dt);
        s.askT = dev.iafvivo.Acts.asking(d) ? s.askT + dt : 0f;
        if (s.askW > 0.01f) {
            // still, head low before you, eyes up on yours; with each call (every 4.5 s, as the sound) it pushes its
            // muzzle at you and rubs it side to side; between calls a curious tilt; the tail wags
            float ph = s.askT % 4.5f;
            float nudge = ph < 0.9f ? Mth.sin(ph / 0.9f * Mth.PI) : 0f;
            float[] hp = dev.iafvivo.Hitbox.askHead(d);
            Lie.reach(model, new Vector3f(hp[0], hp[1] - 1.0f * nudge, hp[2] - 2.5f * nudge), s.askW);
            add(model, "Head", -0.2f * s.askW, 0f, s.askW * (0.14f * Mth.sin(age * 0.05f) + 0.22f * nudge * Mth.sin(ph * 14f)));
            add(model, "Jaw", 0.12f * nudge * s.askW, 0f, 0f);
            float wag = 1f + 1.5f * nudge;
            for (int i = 0; i < TAIL.length; i++) add(model, TAIL[i], 0f, 0.1f * wag * s.askW * Mth.sin(age * 0.4f * wag - i * 0.6f), 0f);
        }
        // ---- a real neck: however it was bent (looking, roaring, reaching), no joint goes past what a neck can do ----
        if (!asleep && s.mv.lie < 0.01f) Lie.limitNeck(model);
        // ---- standing, sitting, lying down, waking, flying: the change is eased, never a snap ----
        int posture = perched ? Blend.PERCH : air ? Blend.AIR : asleep || waking ? Blend.SLEEP : d.isInWater() ? Blend.SWIM : sitting ? Blend.SIT : Blend.STAND;
        Blend.apply(model, s.blend, posture, dt);
    }

    /** a point in the world in this dragon's model units (y down, the head toward -z, +x its left) */
    static Vector3f toModel(EntityDragonBase d, Vec3 p, float bpu, float partial) {
        Vec3 pos = d.getPosition(partial);
        double yaw = Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot) * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), lx = Math.cos(yaw), lz = Math.sin(yaw);
        double rx = p.x - pos.x, ry = p.y - pos.y, rz = p.z - pos.z;
        return new Vector3f((float) ((rx * lx + rz * lz) / bpu), (float) (dev.iafvivo.Hitbox.GROUND - ry / bpu), (float) (-(rx * fx + rz * fz) / bpu));
    }

    /** ease a neck/tail bone from Ice and Fire's pose toward its rest pose (k = 1: rest) */
    static void toRest(AdvancedModelBox b, float k) {
        if (b == null) return;
        b.rotateAngleX = Mth.lerp(k, b.rotateAngleX, b.defaultRotationX);
        b.rotateAngleY = Mth.lerp(k, b.rotateAngleY, b.defaultRotationY);
        b.rotateAngleZ = Mth.lerp(k, b.rotateAngleZ, b.defaultRotationZ);
    }

    /** worth turning the head to: close, in front of it (never behind, where the neck would have to wring round), not riding it */
    static boolean watchable(EntityDragonBase d, Entity e, double near) {
        if (e == null || !e.isAlive() || e == d || d.hasPassenger(e) || e.getVehicle() == d) return false;
        if (e.distanceToSqr(d) > near * near) return false;
        Vec3 f = Vec3.directionFromRotation(0, d.yBodyRot), to = e.position().subtract(d.position()).multiply(1, 0, 1);
        return to.lengthSqr() < 1e-4 || f.dot(to.normalize()) > -0.2;     // within ~100 degrees of straight ahead
    }

    static void chooseLook(EntityDragonBase d, State s, long tick, boolean tired, boolean air) {
        Vec3 aim = Aim.point(d);
        s.aiming = aim != null;
        if (aim != null) {
            float[] yp = lookAt(d, aim);
            s.tLookYaw = Mth.clamp(yp[0], -AIM_YAW, AIM_YAW);
            s.tLookPitch = Mth.clamp(yp[1], -AIM_UP, (d.isFlying() || d.isHovering()) ? 1.55f : AIM_DOWN);
            return;
        }
        if (d.isVehicle()) { s.tLookYaw = 0; s.tLookPitch = 0; s.focus = null; return; }
        // every second, find something worth watching: the player close by, else the nearest creature
        if (tick >= s.nextScan) {
            s.nextScan = tick + 20;
            double near = 10 + 1.5 * dev.iafvivo.Stride.size(d);          // only what is close to it
            Entity best = null; double bestD = near * near;
            var mc = Minecraft.getInstance();
            if (mc.player != null && watchable(d, mc.player, near)) { best = mc.player; bestD = -1; }
            if (best == null) {
                AABB box = d.getBoundingBox().inflate(near);
                for (Entity e : d.level().getEntities(d, box, e -> e instanceof LivingEntity && watchable(d, e, near))) {
                    double dd = e.distanceToSqr(d);
                    if (dd < bestD) { bestD = dd; best = e; }
                }
            }
            s.focus = (best != null && s.rnd.nextFloat() < (tired ? 0.5f : 0.85f)) ? best : null;
        }
        float yawT, pitchT;
        if (s.focus != null && s.focus.isAlive()) {
            float[] yp = lookAt(d, s.focus.getEyePosition());
            yawT = yp[0]; pitchT = yp[1];
        } else {
            // idle: glance somewhere new every few seconds, sometimes sniff the air
            if (tick >= s.nextIdleLook) {
                s.nextIdleLook = tick + (tired ? 90 : 50) + s.rnd.nextInt(tired ? 120 : 90);
                s.tLookYaw = (s.rnd.nextFloat() * 2 - 1) * (tired ? 0.5f : 1.0f);
                s.tLookPitch = (s.rnd.nextFloat() * 0.6f - 0.35f);
            }
            if (tick >= s.nextSniff && !air) {
                s.nextSniff = tick + 160 + s.rnd.nextInt(300);
                s.sniffUntil = tick + 30;
            }
            yawT = s.tLookYaw;
            pitchT = tick < s.sniffUntil ? -0.35f : s.tLookPitch;      // nose up while sniffing
        }
        if (air) { yawT *= 0.3f; pitchT *= 0.3f; }
        s.tLookYaw = Mth.clamp(yawT, -LOOK_YAW, LOOK_YAW);
        s.tLookPitch = Mth.clamp(pitchT, -LOOK_UP, LOOK_DOWN);
    }

    /** where the lowest point of the head is this frame (world), for the next tick's check */
    static void headSpot(TabulaModel m, EntityDragonBase d, State s, float bpu, float partial) {
        AdvancedModelBox head = m.getCube("Head");
        if (head == null || head.cubeList.isEmpty()) return;
        Matrix4f w = Gait.world(head, false);
        Vector3f low = null;
        for (var box : head.cubeList)
            for (int k = 0; k < 8; k++) {
                Vector3f v = w.transformPosition(new Vector3f((k & 1) == 0 ? box.posX1 : box.posX2,
                        (k & 2) == 0 ? box.posY1 : box.posY2, (k & 4) == 0 ? box.posZ1 : box.posZ2));
                if (low == null || v.y > low.y) low = v;
            }
        double yaw = Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot) * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double F = -low.z * bpu, R = -low.x * bpu;
        s.hx = Mth.lerp(partial, d.xo, d.getX()) + fx * F + rx * R;
        s.hz = Mth.lerp(partial, d.zo, d.getZ()) + fz * F + rz * R;
        s.hy = Mth.lerp(partial, d.yo, d.getY()) + (Gait.GROUND_Y - low.y) * bpu;
    }

    /** the head never touches a block or the ground: the neck lifts it clear (and lets it down again slowly) */
    static void headGuard(EntityDragonBase d, State s, float bpu) {
        if (Double.isNaN(s.hx)) return;
        Level lvl = d.level();
        double margin = Math.max(0.2, 2 * bpu);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(s.hx), Mth.floor(s.hy + 3), Mth.floor(s.hz));
        double top = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 7; i++) {
            BlockState st = lvl.getBlockState(p);
            if (Stride.footing(lvl, p, st)) { top = p.getY() + Stride.surface(lvl, p, st, s.hx, s.hz); break; }
            p.move(0, -1, 0);
        }
        double deficit = top + margin - s.hy;
        double neck = Math.max(1.0, 22 * bpu);                     // rough neck length (blocks): metres -> radians
        if (deficit > 0) s.tHeadUp = Math.min(1.2f, s.tHeadUp + (float) (deficit / neck));
        else if (deficit < -margin) s.tHeadUp = Math.max(0f, s.tHeadUp - 0.03f);
    }

    /** sitting or sleeping: on flat ground nothing changes; on a slope the body settles along it (up to 45 degrees) */
    static void restOnSlope(EntityDragonBase d, State s, float bpu) {
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double x = d.getX(), y = d.getY(), z = d.getZ();
        double F = 9.5 * bpu, B = 6 * bpu, S = 4 * bpu, reach = Math.max(F, B) + 2;
        double hF = probe(d.level(), x + fx * F, z + fz * F, y + reach, reach * 2);
        double hB = probe(d.level(), x - fx * B, z - fz * B, y + reach, reach * 2);
        double hR = probe(d.level(), x + rx * S, z + rz * S, y + S + 2, (S + 2) * 2);
        double hL = probe(d.level(), x - rx * S, z - rz * S, y + S + 2, (S + 2) * 2);
        if (Double.isNaN(hF)) hF = y; if (Double.isNaN(hB)) hB = y; if (Double.isNaN(hR)) hR = y; if (Double.isNaN(hL)) hL = y;
        boolean flat = Math.abs(hF - hB) < 0.6 && Math.abs(hR - hL) < 0.6;
        if (flat) { s.tPitch = 0; s.tRoll = 0; s.tLift = 0; return; }
        s.tPitch = (float) Mth.clamp(-Math.atan((hF - hB) / (F + B)), -0.785, 0.785);
        s.tRoll = (float) Mth.clamp(Math.atan((hR - hL) / (2 * S)), -0.785, 0.785);
        s.tLift = (float) Mth.clamp(Math.min(hF, hB) + Math.abs(hF - hB) * 0.5 - y, -6 * bpu, 1 * bpu);
    }

    /** ground within reach of stretched legs: a short drop is walked down, not fallen down */
    static boolean groundNear(EntityDragonBase d) {
        double reach = Stride.reachDown(d);
        Level lvl = d.level();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(d.getX()), Mth.floor(d.getY() - 0.01), Mth.floor(d.getZ()));
        for (int i = 0; i <= Math.ceil(reach); i++) {
            if (Stride.footing(lvl, p, lvl.getBlockState(p))) return d.getY() - (p.getY() + 1) <= reach;
            p.move(0, -1, 0);
        }
        return false;
    }


    /** yaw/pitch (rad, relative to the body) from the dragon's head to a point */
    static float[] lookAt(EntityDragonBase d, Vec3 point) {
        Vec3 head = d.position().add(0, d.getBbHeight() * 0.8, 0)
                .add(Vec3.directionFromRotation(0, d.yBodyRot).scale(d.getBbWidth() * 0.9));
        Vec3 to = point.subtract(head);
        float targetYaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90f;
        return new float[]{Mth.wrapDegrees(targetYaw - d.yBodyRot) * Mth.DEG_TO_RAD,
                (float) -Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z))};
    }

    /**
     * Ground top inside [from - down, from]: scans downward from 'from'. If the start is already inside a block
     * that rises above it (a wall or a ledge), there is no usable ground: NaN. NaN also when nothing is found.
     * Grass, flowers and the like are not ground.
     */
    static double probe(Level lvl, double x, double z, double from, double down) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(from), Mth.floor(z));
        int n = (int) Math.ceil(down) + 1;
        for (int i = 0; i <= n; i++) {
            BlockState st = lvl.getBlockState(p);
            if (Stride.footing(lvl, p, st)) {
                double top = p.getY() + Stride.surface(lvl, p, st, x, z);
                if (top > from + 1e-3) return Double.NaN;   // wall or ledge above the reach
                return top < from - down ? Double.NaN : top;
            }
            p.move(0, -1, 0);
        }
        return Double.NaN;
    }

    /** the body follows its pinned feet (a swinging foot counts where it will land) */
    static void bodyFromFeet(EntityDragonBase d, State s, float bpu) {
        Gait.Feet f = s.feet; Gait.Rest r = f.rest;
        if (r == null || !f.init) return;
        double[] g = new double[4];
        for (int i = 0; i < 4; i++) g[i] = f.swing[i] ? f.to[i][1] : f.cur[i][1];
        // a limb hanging over nothing doesn't carry the body: use its partner (or the other end) instead
        for (int i = 0; i < 4; i++) if (!f.supported[i]) g[i] = f.supported[Gait.PAIR[i]] ? g[Gait.PAIR[i]] : (i >= 2 ? (g[0] + g[1]) / 2 : d.getY());
        double rear = (g[0] + g[1]) / 2, front = (g[2] + g[3]) / 2, y = d.getY();
        // the slope the body follows is the ground as a whole, not each foot's step: the terrain is read as straight
        // lines along and across the body (seven points down the middle, three each side), so a staircase or a rough
        // ramp is one even slope and the body doesn't twist step by step
        double yaw0 = d.yBodyRot * Mth.DEG_TO_RAD, ax = -Math.sin(yaw0), az = Math.cos(yaw0), bx = -az, bz = ax;
        double fr = r.f[0] * bpu - 0.5, ff = r.f[2] * bpu + 0.5, latW = Math.max(Math.abs(r.r[0]), 0.5 * Math.abs(r.r[2])) * bpu;
        double sn = 0, sF = 0, sH = 0, sFF = 0, sFH = 0, side = 0; int sideN = 0;
        for (int k = 0; k <= 6; k++) {
            double F = Mth.lerp(k / 6.0, fr, ff);
            double h = topAt(d.level(), d.getX() + ax * F, d.getZ() + az * F, y + 1.0, 3.0 + 12 * bpu);
            if (Double.isNaN(h)) continue;
            sn++; sF += F; sH += h; sFF += F * F; sFH += F * h;
            if (k % 3 == 0) {
                double hr = topAt(d.level(), d.getX() + ax * F + bx * latW, d.getZ() + az * F + bz * latW, y + 1.0, 3.0 + 12 * bpu);
                double hl = topAt(d.level(), d.getX() + ax * F - bx * latW, d.getZ() + az * F - bz * latW, y + 1.0, 3.0 + 12 * bpu);
                if (!Double.isNaN(hr) && !Double.isNaN(hl)) { side += hr - hl; sideN++; }
            }
        }
        double den = sn * sFF - sF * sF;
        boolean lined = sn >= 4 && Math.abs(den) > 1e-6;
        // pitch: small differences are taken by the legs alone (the body stays level); the rest tilts it, up to 60 degrees
        double span = Math.max(1e-3, (r.f[2] - r.f[0]) * bpu);
        double diff = lined ? (sn * sFH - sF * sH) / den * span : front - rear, free = 3 * bpu;
        double excess = Math.signum(diff) * Math.max(0, Math.abs(diff) - free);
        s.tPitch = (float) Mth.clamp(-Math.atan((Mth.clamp(diff, -free, free) * 0.3 + excess) / span), -1.05, 1.05);
        // roll: from both ends (along a slope the downhill wing doesn't turn into a stilt), only what the legs can't take
        double freeS = 2 * bpu;
        double sideR = g[0] - g[1], sideF = g[2] - g[3];               // right minus left
        double exR = Math.signum(sideR) * Math.max(0, Math.abs(sideR) - freeS), exF = Math.signum(sideF) * Math.max(0, Math.abs(sideF) - freeS);
        double rollR = Math.atan(exR / Math.max(1e-3, (r.r[0] - r.r[1]) * bpu)), rollF = Math.atan(exF / Math.max(1e-3, (r.r[2] - r.r[3]) * 0.8 * bpu));
        s.tRoll = (float) Mth.clamp((rollR + rollF) * 0.5 * 0.8, -0.785, 0.785);   // rotateAngleZ > 0 raises the right side
        if (sideN > 0) {
            double sd = side / sideN, ex = Math.signum(sd) * Math.max(0, Math.abs(sd) - freeS);
            s.tRoll = (float) Mth.clamp(Math.atan(ex / (2 * latW)) * 0.8, -0.785, 0.785);
        }
        // height: from the feet, the rear first; a tilted body rests its chest at the front ground
        double level = Math.min(0.65 * rear + 0.35 * front, Math.min(g[0], g[1]) + 2.5 * bpu);
        double w = Math.abs(excess) / (Math.abs(diff) + 1e-6);
        double base = level + (front - level) * w;
        // the hips go as high or as low as the hind legs allow, never further: a leg is never pulled off its
        // ground and never folded up into itself (the foot stays on its sole)
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD, fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double clr = Math.max(0.15, 1.5 * bpu);
        double need = base - y;
        double hF = r.hipF * bpu;
        double hipG = topAt(d.level(), d.getX() + fx * hF, d.getZ() + fz * hF, y + need + r.hipH * bpu + 1.0, 3.0 + 6 * bpu);
        if (!Double.isNaN(hipG)) need = Math.max(need, hipG + clr - (y + r.hipH * bpu - Math.sin(s.tPitch) * hF));
        double hiCap = Double.POSITIVE_INFINITY, loCap = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 2; i++) {
            if (!f.supported[i]) continue;
            double ox = d.getX() + (fx * r.rootF[i] + rx * r.rootR[i]) * bpu, oz = d.getZ() + (fz * r.rootF[i] + rz * r.rootR[i]) * bpu;
            double hx = (f.swing[i] ? f.to[i][0] : f.cur[i][0]) - ox, hz = (f.swing[i] ? f.to[i][2] : f.cur[i][2]) - oz;
            double h2 = hx * hx + hz * hz;
            double far = 0.95 * r.longest[i] * bpu, near = 0.7 * r.straight[i] * bpu;
            double rootUp = r.rootH[i] * bpu - Math.sin(s.tPitch) * r.rootF[i] * bpu;      // hip over the body's feet level
            hiCap = Math.min(hiCap, g[i] + Math.sqrt(Math.max(0, far * far - h2)) - (y + rootUp));
            loCap = Math.max(loCap, g[i] + Math.sqrt(Math.max(0, near * near - h2)) - (y + rootUp));
        }
        if (loCap <= hiCap) need = Mth.clamp(need, loCap, hiCap);
        // the chest: ground rising under it or in front of it (a hill, a ledge) rears the chest up from the waist,
        // up to 85 degrees, nearly upright; only what that can't clear lifts the body
        // probed from under the chest out to where the neck and head are: ground coming up ahead already starts the
        // rear (the further ahead, the less it counts), so the chest is on its way up by the time it gets there
        double[] chestAt = {r.chestF, r.chestF + 4f, r.chestF + 9f, r.chestF + 15f};
        double[] weight = {1.0, 1.0, 0.75, 0.5};
        double sinR = 0, extra = 0;
        for (int k = 0; k < chestAt.length; k++) {
            double F = chestAt[k] * bpu;
            double cg = topAt(d.level(), d.getX() + fx * F, d.getZ() + fz * F, y + need + r.chestH * bpu + 1.0, 3.0 + 6 * bpu);
            if (Double.isNaN(cg)) continue;
            double rise = cg + clr - (y + need + r.chestH * bpu - Math.sin(s.tPitch) * F);   // how far it must come up
            if (rise <= 0) continue;
            double lever = Math.max(0.2, (chestAt[k] - r.waistF) * bpu);                // from the waist to that point
            sinR = Math.max(sinR, rise * weight[k] / lever);
            if (k < 2) extra = Math.max(extra, rise - 0.996 * lever);
        }
        // the whole body's tilt and the chest's rear together never pass 85 degrees nose up
        s.tRear = (float) Math.min(Math.asin(Mth.clamp(sinR, 0, 0.996)), Math.max(0, 1.48 + s.tPitch));
        if (extra > 0) need += extra;                                                // reared as far as it goes: the rest lifts
        s.tLift = (float) Mth.clamp(need, -6 * bpu, 14 * bpu);
    }

    /**
     * Top of the ground in the column at (x,z) around 'from': if 'from' is inside something (a hill face), its surface
     * above; otherwise the first solid top below, down to 'down' blocks. NaN if none.
     */
    static double topAt(Level lvl, double x, double z, double from, double down) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(from), Mth.floor(z));
        for (int k = 0; k < 6 && Stride.footing(lvl, p, lvl.getBlockState(p)); k++) p.move(0, 1, 0);
        int n = (int) Math.ceil(down) + 7;
        for (int i = 0; i <= n; i++) {
            BlockState st = lvl.getBlockState(p);
            if (Stride.footing(lvl, p, st)) return p.getY() + Stride.surface(lvl, p, st, x, z);
            p.move(0, -1, 0);
        }
        return Double.NaN;
    }
}
