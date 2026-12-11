package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * One-off acts that play the editor's animations on everyone's screen: eating, being stroked (then happy), refusing,
 * and the fall (the impact, lying dazed, getting up). While one plays the dragon stays where it is.
 */
public final class Acts {
    private Acts() {}

    public static final int EAT = 0, STROKE = 1, REFUSE = 2, FALL = 3, ROAR = 4, ASK = 5,
            BITE = 6, SHAKE = 7, TAIL = 8, WINGS = 9, CLAWS = 10, BITE_AIR = 11, SNIFF = 12,
            ROAR_FAR = 13, ROAR_GENTLE = 14, ROAR_CHALLENGE = 15, ROAR_FEAR = 16,
            NUZZLE = 17, NUZZLE_R = 18, NUZZLE_RUB = 19, NUZZLE_RUB_R = 20,   // the pair: a head bump (the partner on its left / right), then rubbing necks walking on
            SLEEP_TOP = 21, SLEEP_SIDE = 22, SLEEP_SIDE_R = 23, SLEEP_END = 24,
            DANCE = 25, DANCE_OFF = 26, DANCE_ROLL = 27, DANCE_CLAWS = 28,
            SLEEP_UNDER = 29, SLEEP_TUCK = 30, DANCE_LET_GO = 31;   // the one already asleep, its partner lying on its back / against its right side   // the dance in the air: its wings (hold: 0 flap, 1 glide, 2 dive) and partner, the end; the roll and the talons (hold: seconds locked)   // the pair asleep: on the other's back, against it (it on the left / right), and up again

    /** server -> everyone near: play an act (hold: how long it lies dazed after a fall, s) */
    /** target: what it roars at / sniffs (its head follows it), or -1 */
    public record Play(int dragon, int act, float hold, int target) implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "act"));
        public static final StreamCodec<ByteBuf, Play> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Play::dragon, ByteBufCodecs.VAR_INT, Play::act, ByteBufCodecs.FLOAT, Play::hold, ByteBufCodecs.VAR_INT, Play::target, Play::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** seconds each act keeps the dragon in place (the clips' lengths) */
    public static float length(int act, float hold) {
        return switch (act) {
            case EAT -> 2.0f;
            case STROKE -> 3.3f + 1.9f;     // stroked, then happy
            case REFUSE -> 1.9f;
            case FALL -> 1.3f + hold + 3.3f;
            case ASK, SNIFF -> hold;
            case BITE -> 1.3f;
            case SHAKE -> 3.36f;
            case TAIL -> 1.55f;
            case WINGS -> 1.8f;
            case CLAWS -> 1.5f;
            case BITE_AIR -> 1.0f;
            case ROAR_FAR -> 5.0f;
            case ROAR_GENTLE -> 2.8f;
            case ROAR_CHALLENGE -> 4.9f;
            case ROAR_FEAR -> 3.4f;
            case NUZZLE, NUZZLE_R -> 1.6f;
            case NUZZLE_RUB, NUZZLE_RUB_R -> 3.8f;
            case SLEEP_TOP, SLEEP_SIDE, SLEEP_SIDE_R, SLEEP_UNDER, SLEEP_TUCK -> hold;
            case SLEEP_END -> 0.35f;
            case DANCE, DANCE_OFF, DANCE_LET_GO -> 0f;
            case DANCE_ROLL, DANCE_CLAWS -> 0.9f + hold + 1.0f;
            default -> 2.8f;
        };
    }

    private static final Map<Entity, Long> LOCK = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity, Long> COOL = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    public static boolean locked(Entity d) {
        Long t = LOCK.get(d);
        return t != null && t > d.level().getGameTime();
    }
    public static void lock(Entity d, float seconds) { LOCK.put(d, d.level().getGameTime() + (long) (seconds * 20)); }
    /** the acts that keep it standing where it is */
    private static final Map<Entity, Long> STUN = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** knocked flat after a fall: nothing it can do until it gets up */
    public static boolean stunned(Entity d) { Long t = STUN.get(d); return t != null && t > d.level().getGameTime(); }
    public static boolean locks(int act) { return act == EAT || act == STROKE || act == REFUSE || act == FALL; }

    // ---- asking to be stroked: head held low and still where the player can reach it (both sides know)
    private static final Map<Entity, Long> ASKING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    public static boolean asking(Entity d) {
        Long t = ASKING.get(d);
        return t != null && t > d.level().getGameTime();
    }
    private static final Map<Entity, Long> SNIFFING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** nose to the ground, sniffing (both sides) */
    public static boolean sniffing(Entity d) { Long t = SNIFFING.get(d); return t != null && t > d.level().getGameTime(); }
    public static void sniff(Entity d, float seconds) { SNIFFING.put(d, d.level().getGameTime() + (long) (seconds * 20)); }
    public static void ask(Entity d, float seconds) { if (seconds <= 0) ASKING.remove(d); else ASKING.put(d, d.level().getGameTime() + (long) (seconds * 20)); }

    /** play an act for everyone watching (and keep the dragon in place meanwhile); cool: no repeat within that many ticks */
    public static void play(EntityDragonBase d, int act, float hold, int cool) { play(d, act, hold, cool, null); }
    /** with what it faces while it does it (roars: who it roars at; a sniff: what it sniffs) */
    public static void play(EntityDragonBase d, int act, float hold, int cool, Entity at) {
        if (d.level().isClientSide) return;
        // dancing, or held asleep with its partner: nothing else (a roar, a sniff) cuts into that pose
        boolean dance = act == DANCE || act == DANCE_OFF || act == DANCE_ROLL || act == DANCE_CLAWS || act == DANCE_LET_GO;
        boolean sleep = act == SLEEP_TOP || act == SLEEP_SIDE || act == SLEEP_SIDE_R || act == SLEEP_UNDER || act == SLEEP_TUCK || act == SLEEP_END;
        if (Dance.dancing(d) && !dance || Pair.bedded(d) && !sleep) return;
        long now = d.level().getGameTime();
        Long last = COOL.get(d);
        if (cool > 0 && last != null && now < last) return;
        COOL.put(d, now + cool);
        float len = length(act, hold);
        if (locks(act)) lock(d, len);
        if (act == FALL) STUN.put(d, d.level().getGameTime() + (long) (len * 20));
        if (act == ASK) ask(d, hold); else if (act == STROKE) ask(d, 0);
        if (act == SNIFF) sniff(d, hold);
        d.getNavigation().stop();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(d, new Play(d.getId(), act, hold, at != null ? at.getId() : -1));
        if ((act == NUZZLE || act == NUZZLE_R || act == NUZZLE_RUB || act == NUZZLE_RUB_R) && d.level() instanceof ServerLevel sl)
            Combat.later(d, 0.6f, x -> {                       // the bump: a heart and a low purr
                net.minecraft.world.phys.Vec3 h = x.getEyePosition().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, x.yBodyRot).scale(x.getBbWidth() * 0.5));
                sl.sendParticles(ParticleTypes.HEART, h.x, h.y, h.z, 1, 0.2, 0.2, 0.2, 0.01);
                x.level().playSound(null, x.blockPosition(), SoundEvents.CAT_PURR, SoundSource.NEUTRAL, 1.6f, 0.45f);
            });
        if (act == STROKE && d.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.HEART, d.getX(), d.getY() + d.getBbHeight() * 0.8, d.getZ(), 4, d.getBbWidth() * 0.3, 0.3, d.getBbWidth() * 0.3, 0.02);
            d.level().playSound(null, d.blockPosition(), SoundEvents.CAT_PURR, SoundSource.NEUTRAL, 2.0f, 0.4f);
        }
    }

    // ---------------------------------------------------------------- the fall
    /** a dragon falling through trees: the leaves and logs where its body is (and just under it) are broken */
    static void crash(EntityDragonBase d) {
        if (!(d.level() instanceof ServerLevel sl) || !sl.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return;
        var box = d.getBoundingBox().expandTowards(0, d.getDeltaMovement().y * 2, 0);
        int n = 0;
        for (var pos : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.util.Mth.floor(box.minX), net.minecraft.util.Mth.floor(box.minY), net.minecraft.util.Mth.floor(box.minZ),
                net.minecraft.util.Mth.floor(box.maxX), net.minecraft.util.Mth.floor(box.maxY), net.minecraft.util.Mth.floor(box.maxZ))) {
            var st = sl.getBlockState(pos);
            if (st.is(net.minecraft.tags.BlockTags.LEAVES) || st.is(net.minecraft.tags.BlockTags.LOGS)) {
                sl.destroyBlock(pos, st.is(net.minecraft.tags.BlockTags.LOGS));
                if (++n >= 48) return;
            }
        }
    }

    private static final Map<EntityDragonBase, double[]> FALLING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Long> AIRBORNE = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // {highest y while falling, fastest drop}

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Acts.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide) return;
            if (locked(d)) {
                d.getNavigation().stop();
                var m = d.getDeltaMovement();
                if (d.onGround()) d.setDeltaMovement(0, m.y, 0);
            }
            if (stunned(d)) {
                // knocked flat: it can't do a thing until it is up again; in water it goes under
                d.setFlying(false); d.setHovering(false);
                if (d.getTarget() != null) d.setTarget(null);
                var m = d.getDeltaMovement();
                if (d.isInWater()) d.setDeltaMovement(m.x * 0.5, Math.min(m.y, -0.12), m.z * 0.5);
            }
            boolean knocked = Grapple.tumbling(d) >= 0;
            long now = d.level().getGameTime();
            if (d.isFlying() || d.isHovering()) AIRBORNE.put(d, now);
            Long air = AIRBORNE.get(d);
            boolean fromFlight = air != null && now - air < 60;     // came down out of a flight: only a hold's loser is knocked flat
            boolean falling = !d.onGround() && (knocked || (!d.isFlying() && !d.isHovering())) && !d.isInWater() && !d.isPassenger() && d.isAlive();
            double[] f = FALLING.get(d);
            if (falling) {
                if (f == null) FALLING.put(d, f = new double[]{d.getY(), 0});
                f[0] = Math.max(f[0], d.getY());
                f[1] = Math.min(f[1], d.getDeltaMovement().y);
                // crashing down through the trees: leaves and branches give way under it
                if ((knocked || d.isModelDead() || f[0] - d.getY() > 4) && d.getDeltaMovement().y < -0.3) crash(d);
            } else if (f != null) {
                FALLING.remove(d);
                double drop = f[0] - d.getY();
                double size = Stride.size(d);
                double thr = 5 + 1.2 * size;                       // the bigger, the farther it must fall to be knocked flat
                boolean landed = d.onGround() || d.isInWater();
                if (knocked && landed) Grapple.untumble(d);
                // whoever falls to the ground gets hurt by it (the water softens it)
                if (landed && drop > 4 && !fromFlight || landed && knocked && drop > 4) {
                    float dmg = (float) Math.min(d.getMaxHealth() * 0.6, (drop - 4) * d.getMaxHealth() / 250.0);
                    if (d.isInWater()) dmg *= 0.3f;
                    if (dmg > 0.5f && !d.isModelDead()) d.hurt(d.damageSources().fall(), dmg);
                }
                // a real fall (not a glide down), or knocked out of the sky: flat on the ground (or sinking), stunned
                if (landed && ((drop > thr && f[1] < -0.7 && !fromFlight) || knocked) && !d.isSleeping() && !d.isModelDead() && !locked(d)) {
                    float hold = (float) Math.min(5.0, (knocked ? 3.0 : 1.0) + Math.max(0, drop - thr) * 0.12);
                    d.level().playSound(null, d.blockPosition(), SoundEvents.GENERIC_BIG_FALL, SoundSource.NEUTRAL, 2.0f, 0.5f);
                    play(d, FALL, hold, 0);
                    Bond.hardFall(d);
                }
            }
        }
    }
}
