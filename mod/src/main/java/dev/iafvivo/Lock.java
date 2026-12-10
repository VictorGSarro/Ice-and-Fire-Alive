package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Target lock (key Z while riding): the rider tells the server which creature the dragon is locked on. */
@EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class Lock {
    private Lock() {}

    private static final Map<EntityDragonBase, Integer> LOCKS = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Boolean> AIMING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** client side: the dragon the local rider is aiming with (right click held), -1 when none */
    public static int clientAimingDragon = -1;
    /** client: the dragon the local rider is galloping on (shift or sprint held with forward, on the ground) */
    public static int clientRunDragon = -1;
    /** client: breathing fire while aiming down in the air locks the aim (pitch and altitude); turning stays free */
    public static int clientFireLockDragon = -1;
    public static boolean fireLocked(EntityDragonBase d) { return d.level().isClientSide && clientFireLockDragon == d.getId(); }

    /** rider holds right click: only the head turns, the body keeps its heading */
    public record AimPayload(int dragon, boolean aiming) implements CustomPacketPayload {
        public static final Type<AimPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "aim"));
        public static final StreamCodec<ByteBuf, AimPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, AimPayload::dragon, ByteBufCodecs.BOOL, AimPayload::aiming, AimPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final Map<EntityDragonBase, Boolean> SETTLING = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Heading the dragon takes from its rider each tick: held while aiming; after the button is released it turns
     * back to the camera gradually (15% of the gap per tick, 1 to 6 degrees), then follows the camera normally again.
     */
    private static final Map<EntityDragonBase, double[]> TURNING = Collections.synchronizedMap(new WeakHashMap<>());   // {tick, turn speed, yaw}
    /** a standing turn of 90 or 180 degrees, played from its clip */
    public static final class Turn {
        public TurnClip clip; public float t, total, start, rate; long tick;
        public float time(float partial) { return Math.min(clip.length, t + partial * 0.05f * rate); }
        public float weight(float partial) {   // eased in and out of the procedural pose
            float tt = time(partial);
            return net.minecraft.util.Mth.clamp(Math.min(tt / 0.2f, (clip.length - tt) / 0.3f), 0f, 1f);
        }
        public float side() { return total > 0 ? -1f : 1f; }   // clips turn left: a right turn mirrors them
    }
    private static final Map<EntityDragonBase, double[]> CAM = Collections.synchronizedMap(new WeakHashMap<>());   // {camera, heading, swing, tick}
    private static final Map<EntityDragonBase, Turn> STANDING = Collections.synchronizedMap(new WeakHashMap<>());

    /** the standing turn being played, or null */
    public static Turn standingTurn(EntityDragonBase d) { return STANDING.get(d); }

    /** client: the creature the local rider locked on (Z), and on which dragon */
    public static Entity clientLocked; public static int clientLockedDragon = -1;
    /** the locked creature on either side (the rider's client, or the server) */
    public static LivingEntity lockedTarget(EntityDragonBase d) {
        if (!d.level().isClientSide) return target(d);
        return clientLockedDragon == d.getId() && clientLocked instanceof LivingEntity l && l.isAlive() && l.distanceToSqr(d) < 96 * 96 ? l : null;
    }
    private static final Map<EntityDragonBase, Float> ORBIT = Collections.synchronizedMap(new WeakHashMap<>());
    /**
     * Flying with a lock: it circles the target at a distance (keeping it in sight, a little above it), turning as
     * it goes; the camera only nudges it. Returns {yaw, pitch} in degrees (pitch > 0 = nose down), or null.
     */
    public static float[] lockSteer(EntityDragonBase d, float camYaw, float camPitch) {
        LivingEntity t = lockedTarget(d);
        if (t == null) { ORBIT.remove(d); return null; }
        Vec3 c = t.getBoundingBox().getCenter(), me = d.position().add(0, d.getBbHeight() * 0.5, 0);
        double rx = me.x - c.x, rz = me.z - c.z, dist = Math.sqrt(rx * rx + rz * rz);
        double radius = 14 + d.getBbWidth() * 2.5 + t.getBbWidth();
        // which way round: the way it is already turning (fixed once chosen)
        Float dir = ORBIT.get(d);
        if (dir == null) {
            Vec3 f = Vec3.directionFromRotation(0, d.getYRot());
            dir = (float) Math.signum(f.x * rz - f.z * rx);
            if (dir == 0) dir = 1f;
            ORBIT.put(d, dir);
        }
        double ang = Math.atan2(rz, rx);
        double lead = dist > radius * 2.5 ? 0.25 : 0.7;               // far off: come in; close: run round the ring
        double a2 = ang + dir * lead;
        double px = c.x + Math.cos(a2) * radius, pz = c.z + Math.sin(a2) * radius;
        double py = c.y + 6 + d.getBbHeight() * 0.5;
        double tx = px - me.x, ty = py - me.y, tz = pz - me.z, flat = Math.sqrt(tx * tx + tz * tz);
        float yaw = (float) (Math.atan2(tz, tx) * 180 / Math.PI) - 90f;
        float pitch = (float) (-Math.atan2(ty, Math.max(1e-3, flat)) * 180 / Math.PI);
        yaw += net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(camYaw - yaw), -20f, 20f) * 0.3f;
        pitch += net.minecraft.util.Mth.clamp(camPitch - pitch, -20f, 20f) * 0.3f;
        return new float[]{yaw, net.minecraft.util.Mth.clamp(pitch, -45f, 50f)};
    }

    public static float riderYaw(EntityDragonBase d, float target) {
        if (d.isFlying() || d.isHovering()) {                    // in the air the heading follows the camera smoothly
            SETTLING.remove(d);
            if (aiming(d)) {                                       // right click: camera free; A/D steer the body
                float steer = d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player rp ? rp.xxa : 0f;
                return d.getYRot() - steer * 3.5f;
            }
            // locked on (Z): it flies after the target, keeping it ahead; the mouse hardly matters
            if (d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player rp) {
                float[] ls = lockSteer(d, target, rp.getXRot());
                if (ls != null) target = ls[0];
            }
            float diff = net.minecraft.util.Mth.wrapDegrees(target - d.getYRot());
            // the faster it flies, the wider it turns
            float sp = Flight.state(d).speed(), turn = 8f;
            if (sp > 0) {
                float attr = (float) d.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
                double vmax = attr * (5.2 + net.minecraft.util.Mth.clampedMap(attr, d.minimumSpeed, d.maximumSpeed, 0.0, 1.5));
                turn = (float) (8.0 * net.minecraft.util.Mth.clamp(vmax / sp, 0.45, 1.0));
            }
            float step = net.minecraft.util.Mth.clamp(Math.abs(diff) * 0.15f, 0.3f, turn);
            return Math.abs(diff) <= step ? target : d.getYRot() + Math.signum(diff) * step;
        }
        if (aiming(d)) { SETTLING.put(d, true); return d.getYRot(); }
        float diff = net.minecraft.util.Mth.wrapDegrees(target - d.getYRot());
        float step = Stride.groundTurn(d);
        long now = d.level().getGameTime();
        // standing still and asked to face far round (90 degrees or more): a standing turn played from its clip -
        // the clip brings the heading round and moves the neck; the feet, wing-hands and tail stay procedural
        Turn tr = STANDING.get(d);
        if (tr != null) {
            if (tr.tick != now) { tr.tick = now; tr.t += 0.05f * tr.rate; }
            if (tr.t >= tr.clip.length) STANDING.remove(d);
            return tr.start + tr.total * tr.clip.progress(Math.min(tr.t, tr.clip.length));
        }
        // which way round: the way the rider swung the camera, even past behind (a camera swung 200 degrees left turns
        // the dragon left, not 160 right)
        double[] cam = CAM.get(d);
        if (cam == null || now - cam[3] > 2) cam = new double[]{target, d.getYRot(), diff, now};
        else if (cam[3] != now) {
            cam[2] += net.minecraft.util.Mth.wrapDegrees(target - (float) cam[0]) - net.minecraft.util.Mth.wrapDegrees(d.getYRot() - (float) cam[1]);
            cam[2] = diff + 360.0 * Math.round((cam[2] - diff) / 360.0);           // the same direction, counted the long way if need be
            if (cam[2] > 300) cam[2] -= 360; else if (cam[2] < -300) cam[2] += 360;
            cam[0] = target; cam[1] = d.getYRot(); cam[3] = now;
        }
        CAM.put(d, cam);
        float swing = (float) cam[2];
        if (Math.abs(swing) >= 60f && d.onGround() && d.isControlledByLocalInstance() && d.getDeltaMovement().horizontalDistance() < 0.06
                && TurnClip.TURN_90 != null && TurnClip.TURN_180 != null) {
            Turn n = new Turn();
            n.clip = Math.abs(swing) >= 135f ? TurnClip.TURN_180 : TurnClip.TURN_90;
            n.total = swing; n.start = d.getYRot(); n.tick = now;
            n.rate = net.minecraft.util.Mth.clamp(step / 4f, 0.8f, 1.8f);   // small dragons turn quicker
            // the hop is slower, the more so the bigger the dragon (a heavy body takes its time to crouch, fly and land)
            if (n.clip.air != null) n.rate = net.minecraft.util.Mth.clamp(0.95f - 0.08f * Stride.size(d), 0.5f, 0.85f);
            STANDING.put(d, n);
            TURNING.remove(d);
            return d.getYRot();
        }
        if (SETTLING.getOrDefault(d, false)) step = Math.min(step, 4f);
        // a heavy body: the turn builds up and eases off (no jump to the crosshair, no hard stop on it); worked out
        // once per tick even if the rider is placed more often
        double[] tv = TURNING.computeIfAbsent(d, k -> new double[]{-1, 0, 0});
        if (tv[0] == now) return (float) tv[2];
        float want = net.minecraft.util.Mth.clamp(diff * 0.25f, -step, step);
        tv[1] += net.minecraft.util.Mth.clamp(want - tv[1], -step * 0.3, step * 0.3);
        float yaw = d.getYRot() + (float) tv[1];
        if (Math.abs(diff) < 0.3f && Math.abs(tv[1]) < 0.3f) { SETTLING.remove(d); tv[1] = 0; yaw = target; }
        tv[0] = now; tv[2] = yaw;
        return yaw;
    }

    public static boolean settling(EntityDragonBase d) { return SETTLING.getOrDefault(d, false) || d.isFlying() || d.isHovering(); }

    public static boolean aiming(EntityDragonBase d) {
        if (d.level().isClientSide) return clientAimingDragon == d.getId();
        return AIMING.getOrDefault(d, false) && d.isVehicle();
    }

    public record Payload(int dragon, int target) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "lock"));
        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::dragon, ByteBufCodecs.VAR_INT, Payload::target, Payload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToServer(Payload.TYPE, Payload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            Entity v = ctx.player().getVehicle();
            if (!(v instanceof EntityDragonBase d) || d.getId() != p.dragon()) return;
            if (p.target() < 0) {
                // letting go of the lock while they circle: it gives up the duel with a cry of fear (as key 4)
                Entity rival = Grapple.partner(d);
                LOCKS.remove(d);
                if (Grapple.giveUp(d) && rival instanceof EntityDragonBase r && ctx.player() instanceof net.minecraft.server.level.ServerPlayer sp)
                    Roars.yieldTo(d, sp, r);
            }
            else LOCKS.put(d, p.target());
        }));
        e.registrar("1").playToServer(AimPayload.TYPE, AimPayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            Entity v = ctx.player().getVehicle();
            if (v instanceof EntityDragonBase d && d.getId() == p.dragon()) AIMING.put(d, p.aiming());
        }));
    }

    /** direction for a fire charge: at the locked target, or null to keep the rider's look */
    public static Vec3 chargeDirection(EntityDragonBase d) {
        LivingEntity t = target(d);
        if (t == null) return null;
        return t.getBoundingBox().getCenter().subtract(d.getHeadPosition()).normalize();
    }

    /** the id locked on (whatever has become of it), or -1 */
    public static int lockedId(EntityDragonBase d) { Integer id = LOCKS.get(d); return id == null ? -1 : id; }

    /** the locked creature, if it is still there */
    public static LivingEntity target(EntityDragonBase d) {
        Integer id = LOCKS.get(d);
        if (id == null) return null;
        Entity e = d.level().getEntity(id);
        if (e instanceof LivingEntity l && l.isAlive() && l.distanceToSqr(d) < 96 * 96 && d.isVehicle()) return l;
        LOCKS.remove(d);
        return null;
    }
}
