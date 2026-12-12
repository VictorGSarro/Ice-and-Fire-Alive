package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.client.Anim;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The cyclops fights with its own blows in place of Ice and Fire's: slow, planted and heavy. It turns to you
 * through the wind-up and then commits (that is when you dodge), and a blow lands only where its fist or foot
 * actually touches you (its model's boxes, posed by the clip, against your hitbox). A punch, a stomp (its foot and a
 * shock round it), a kick, and a grab: it reaches out and its hand follows you until it closes on you, holds you up,
 * bites. It walks slowly; it takes a cyclops, a boss or a dragon to push it about. Its blows wear armour harder; a
 * shield takes one, and is knocked aside. Ten blocks tall (its hitbox grows with it).
 */
public final class Brute {
    private Brute() {}

    public static final int NONE = 0, PUNCH = 1, STOMP = 2, KICK = 3, GRAB = 4, SWEEP = 5, SNORT = 6, BUTT = 7, HEADGRAB = 8, EYE = 9, TURN = 10, FURY = 11;
    public static final String[] CLIP = {null, "ciclope_soco", "ciclope_pisao", "ciclope_chute", "ciclope_agarrar", "ciclope_varrida",
            "ciclope_rosnar", "ciclope_sentada", "ciclope_agarrar_cabeca", "ciclope_olho", "ciclope_giro_90", "ciclope_furia_inicio"};
    /** the part of the clip (fractions) when the blow can land; for the grabs, when the hand can close */
    static final float[][] WINDOW = {null, {0.46f, 0.62f}, {0.5f, 0.66f}, {0.46f, 0.62f}, {0.18f, 0.34f}, {0.44f, 0.62f},
            null, {0.42f, 0.5f}, {0.26f, 0.4f}, null, null, null};
    static final String[][] STRIKERS = {null, {"rightarm2"}, {"rightleg2"}, {"rightleg2"}, {"rightarm2"}, {"leftarm2", "leftarm"},
            {}, {"body", "Belly"}, {"rightarm2"}, {}, {}, {}};
    /** until when it still turns to follow you (then it is committed) */
    static final float[] TRACK = {0, 0.38f, 0.42f, 0.36f, 0.3f, 0.34f, 1f, 0f, 0f, 0f, 0f, 0.7f};
    /** the grabs: when it bites (only if what it holds is at its mouth), chews, lets go */
    static final float BITE = 0.6f, TOSS = 0.87f;
    static final float[] CHEW = {0.68f, 0.76f};

    /** the clip a move plays (a turn: the 90 or the 180, by how far it turns) */
    public static String clipName(int move, int arg) {
        if (move == TURN) return Math.abs(arg) >= 135 ? "ciclope_giro_180" : "ciclope_giro_90";
        return move > 0 && move < CLIP.length ? CLIP[move] : null;
    }
    /** the turn clips turn left: a right turn plays them mirrored */
    public static boolean mirrored(int move, int arg) { return move == TURN && arg > 0; }

    /** a pose seen in a mirror: left and right swapped, turns and leans the other way */
    public static void mirror(Anim.Pose p) {
        java.util.Map<String, float[]> out = new java.util.HashMap<>();
        for (var e : p.d.entrySet()) {
            String k = e.getKey(), m = k.contains("right") ? k.replace("right", "left") : k.contains("left") ? k.replace("left", "right")
                    : k.endsWith("R") ? k.substring(0, k.length() - 1) + "L" : k.endsWith("L") ? k.substring(0, k.length() - 1) + "R" : k;
            if (k.equals("Leftear")) m = "rightear"; else if (k.equals("rightear")) m = "Leftear";
            float[] v = e.getValue();
            out.put(m, new float[]{v[0], -v[1], -v[2]});
        }
        p.d.clear(); p.d.putAll(out);
    }

    static final class S {
        int move, arg; long start, next; int target = -1;
        final Set<Integer> hit = new HashSet<>();
        LivingEntity held; boolean bitten, shocked; int chews;
        boolean furyWarned;                           // the furious run is announced once each time its fury comes
        float press;                                  // how long someone has been glued to it (0..1): its blows reach further
        long nextRetarget, nextRageRoar;
        int sMove = -1, sTarget = -2, sHeld = -2;
        // its weight on the move: the speed it is allowed (blocks/tick, built up and let down slowly), how hard it has
        // to push for it, which way it was going, its heading and how fast that turns
        double allowed, factor = 1.0, dirX, dirZ;
        float yaw = Float.NaN, turnV, turnStart, turnTotal;
        int gait;                                     // 0 walking, 1 running, 2 the furious run
        long nextSnort, nextClimbAct;
        final Map<Integer, Long> runHit = new java.util.HashMap<>();
    }
    private static final Map<EntityCyclops, S> ST = Collections.synchronizedMap(new WeakHashMap<>());
    static S st(EntityCyclops c) { return ST.computeIfAbsent(c, k -> new S()); }

    private static final ThreadLocal<Boolean> DEALING = ThreadLocal.withInitial(() -> false);
    static boolean dealing() { return DEALING.get(); }

    public static boolean idle(EntityCyclops c) { S s = ST.get(c); return s == null || s.move == NONE; }

    public static float ritmo() { return (float) Math.max(0.1, Num.ciclope_golpe_ritmo_2); }
    /** where in the clip it is (seconds of the clip) */
    static float time(S s, long now) { return (now - s.start) / 20f * ritmo(); }

    /** stop what it is doing (it reels, goes down, shakes): drops whoever it held */
    static void cancel(EntityCyclops c) {
        S s = ST.get(c);
        if (s == null) return;
        if (s.held != null) release(c, s, false);
        s.move = NONE;
        s.allowed = 0;
        s.next = c.level().getGameTime() + 20;
    }

    /** a hard blow in its eye: whatever it was doing, it clutches its eye and rubs it, roaring */
    static void eyeRub(EntityCyclops c) {
        S s = st(c);
        if (s.move == EYE) return;
        cancel(c);
        long now = c.level().getGameTime();
        s.move = EYE; s.arg = 0; s.start = now; s.target = -1; s.hit.clear();
        c.getNavigation().stop();
        c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 2.5f, 0.45f);
        c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.2f, 0.4f);
        sync(c, s, true);
    }

    // ------------------------------------------------------------------------------------------- its body on the server
    /** at rest, plus the clip its blow or its state plays */
    static float[][] serverPose(LivingEntity b, Body.RigData r) {
        float[][] pose = r.rest();
        Anim clip = null; float t = 0; boolean mir = false;
        Object[] sc = Boss.stateClip(b);
        if (sc != null) { clip = Anim.get((String) sc[0]); t = (Float) sc[1]; }
        else if (b instanceof EntityCyclops c) {
            S s = ST.get(c);
            if (s != null && s.move != NONE) { clip = Anim.get(clipName(s.move, s.arg)); t = time(s, b.level().getGameTime()); mir = mirrored(s.move, s.arg); }
        }
        if (clip == null) return pose;
        Anim.Pose p = new Anim.Pose();
        clip.sample(Math.max(0, t), p);
        if (mir) mirror(p);
        for (var e : p.d.entrySet()) {
            int i = r.names.indexOf(e.getKey());
            if (i < 0 || i >= r.named) continue;
            pose[i][3] += e.getValue()[0]; pose[i][4] += e.getValue()[1]; pose[i][5] += e.getValue()[2];
        }
        pose[0][1] -= p.lift;
        return pose;
    }

    /** its hand: the end of its forearm farthest from the elbow */
    public static Vec3 hand(LivingEntity c, List<Body.Box> bx) {
        Vec3 elbow = Body.joint(c, "rightarm2", 1f);
        for (Body.Box b : bx) {
            if (!b.part.equals("rightarm2")) continue;
            int a = b.h[0] >= b.h[1] && b.h[0] >= b.h[2] ? 0 : b.h[1] >= b.h[2] ? 1 : 2;
            Vec3 e1 = b.c.add(b.ax[a].scale(b.h[a])), e2 = b.c.subtract(b.ax[a].scale(b.h[a]));
            if (elbow == null) return e1.y < e2.y ? e1 : e2;
            return e1.distanceToSqr(elbow) > e2.distanceToSqr(elbow) ? e1 : e2;
        }
        return c.position().add(0, c.getBbHeight() * 0.5, 0);
    }

    // ------------------------------------------------------------------------------------------- network
    /** server -> watchers: its blow (which, when it began), whom it looks at, whom it holds */
    public record Sync(int boss, int move, long start, int target, int held, int arg) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "brute"));
        public static final StreamCodec<ByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(ByteBuf b) { return new Sync(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), b.readLong(), b.readInt(), b.readInt(), b.readInt()); }
            @Override public void encode(ByteBuf b, Sync s) { ByteBufCodecs.VAR_INT.encode(b, s.boss); ByteBufCodecs.VAR_INT.encode(b, s.move); b.writeLong(s.start); b.writeInt(s.target); b.writeInt(s.held); b.writeInt(s.arg); }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static final Map<Integer, Sync> CLIENT = new java.util.concurrent.ConcurrentHashMap<>();

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Sync.TYPE, Sync.CODEC, (p, ctx) -> ctx.enqueueWork(() -> CLIENT.put(p.boss(), p)));
        }
    }

    static void sync(EntityCyclops c, S s, boolean force) {
        int held = s.held == null ? -1 : s.held.getId();
        if (!force && s.sMove == s.move && s.sTarget == s.target && s.sHeld == held) return;
        s.sMove = s.move; s.sTarget = s.target; s.sHeld = held;
        PacketDistributor.sendToPlayersTrackingEntity(c, new Sync(c.getId(), s.move, s.start, s.target, held, s.arg));
    }

    // ------------------------------------------------------------------------------------------- blows
    static void start(EntityCyclops c, S s, int move, LivingEntity t, long now) {
        s.move = move; s.arg = 0; s.start = now; s.target = t == null ? -1 : t.getId(); s.hit.clear(); s.bitten = false; s.shocked = false; s.chews = 0;
        c.getNavigation().stop();
        s.allowed = 0;
        if (move == FURY) {
            c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 3f, 0.4f);
            c.level().playSound(null, c.blockPosition(), SoundEvents.HOGLIN_ANGRY, SoundSource.HOSTILE, 2.5f, 0.35f);
        } else if (move == SNORT) {
            c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.6f, 0.35f);
            c.level().playSound(null, c.blockPosition(), SoundEvents.HOGLIN_ANGRY, SoundSource.HOSTILE, 2f, 0.4f);
        } else if (move != TURN) c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_ATTACK, SoundSource.HOSTILE, 1.4f, 0.55f);
    }

    /** a standing turn: it steps round, a little at a time (a turn of 135 degrees or more is the 180) */
    static void startTurn(EntityCyclops c, S s, float total, long now) {
        s.move = TURN; s.arg = Math.round(total); s.start = now; s.hit.clear();
        s.turnStart = s.yaw; s.turnTotal = total;
        c.getNavigation().stop();
        s.allowed = 0;
    }

    static float damage(int move) {
        return (float) (move == STOMP ? Num.ciclope_pisao_dano : move == KICK ? Num.ciclope_chute_dano : move == GRAB || move == HEADGRAB ? Num.ciclope_mordida_dano
                : move == SWEEP ? Num.ciclope_varrida_dano : move == BUTT ? Num.ciclope_sentada_dano : Num.ciclope_soco_dano);
    }

    /** a heavy blow on someone: it hurts, throws them, wears their armour; a raised shield takes it and is knocked aside */
    static void deal(EntityCyclops c, LivingEntity t, int move, float share) {
        double kb = move == KICK ? 2.4 : move == STOMP || move == BUTT ? 0.9 : move == SWEEP ? 2.2 : 1.6;
        double up = move == STOMP || move == BUTT ? 0.55 : move == SWEEP ? 0.45 : 0.35;
        hit(c, t, damage(move) * share, kb * share, up, c.getX() - t.getX(), c.getZ() - t.getZ());
    }

    static void hit(EntityCyclops c, LivingEntity t, float dmg, double kb, double up, double fromX, double fromZ) {
        boolean blocking = t instanceof Player p && p.isBlocking();
        boolean hurt;
        DEALING.set(true);
        try { hurt = t.hurt(c.damageSources().mobAttack(c), dmg); } finally { DEALING.set(false); }
        if (blocking && t instanceof Player p) {
            p.getCooldowns().addCooldown(p.getUseItem().getItem(), 100);
            p.stopUsingItem();
            c.level().broadcastEntityEvent(p, (byte) 30);
        }
        if (!hurt && !blocking) return;
        if (kb > 0) t.knockback(kb, fromX, fromZ);
        t.setDeltaMovement(t.getDeltaMovement().add(0, up, 0));
        t.hurtMarked = true;
        if (hurt) {
            int wear = (int) Math.max(1, Math.round(dmg / 4f * Num.ciclope_armadura_extra));
            for (EquipmentSlot sl : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack st = t.getItemBySlot(sl);
                if (!st.isEmpty() && st.isDamageableItem()) st.hurtAndBreak(wear, t, sl);
            }
        }
        c.level().playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.7f, 1.6f);
        c.level().playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.5f, 0.5f);
    }

    static boolean grabbable(LivingEntity t) {
        return t.getBbWidth() < 1.95f && !(t instanceof EntityDragonBase) && Boss.profile(t) == null && !t.isPassenger()
                && !(t instanceof Player p && (p.isCreative() || p.isSpectator() || Climb.on(p) != null));
    }

    static void release(EntityCyclops c, S s, boolean toss) {
        LivingEntity h = s.held;
        s.held = null;
        if (h == null || !h.isAlive()) return;
        float yaw = c.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 v = toss ? new Vec3(-Mth.sin(yaw) * 1.3, 0.5, Mth.cos(yaw) * 1.3) : new Vec3(0, -0.1, 0);
        h.setDeltaMovement(v);
        h.hurtMarked = true;
        h.fallDistance = 0;
        if (h instanceof ServerPlayer sp) Climb.anim(sp, "jogador_cair", true, -1);
    }

    /** the part of the head a climber is on (the head, its jaw, horn, ears, eye, teeth) */
    static boolean onHead(String part) {
        return part != null && (part.equals("Head") || part.equals("Jaw") || part.startsWith("Horn") || part.startsWith("Eye") || part.contains("ear") || part.contains("Teeth"));
    }
    static boolean onBack(String part) {
        return part != null && (part.equals("body") || part.equals("Belly") || part.equals("UpperBody") || part.equals("Costas") || part.equals("Chest") || part.contains("leg"));
    }

    /** where its mouth is (between its jaws) */
    static Vec3 mouth(EntityCyclops c) {
        Vec3 j = Body.joint(c, "Jaw", 1f);
        return j != null ? j : c.position().add(0, c.getBbHeight() * 0.85, 0);
    }

    // ------------------------------------------------------------------------------------------- its weight on the move
    /**
     * As the dragons (Stride): the speed builds up over a second or two and is let down as slowly, never faster than
     * its legs carry it; it turns gradually (a heavy body, no snap), and standing, a big turn is stepped round (the 90
     * or the 180). Far from what it hunts it runs; with little life left, the furious run. Running into someone, its
     * mass hits them (the arms hardest in the furious run) and it stumbles on.
     */
    static void heft(EntityCyclops c, S s, long now) {
        double vx = c.getX() - c.xo, vz = c.getZ() - c.zo, v = Math.sqrt(vx * vx + vz * vz);
        if (v > 0.01) { s.dirX = vx / v; s.dirZ = vz / v; }
        boolean nav = c.getNavigation().isInProgress();
        LivingEntity tg = c.getTarget();
        double dist = tg != null && tg.isAlive() ? Math.sqrt(c.distanceToSqr(tg)) - c.getBbWidth() * 0.5 : -1;
        boolean rage = Boss.enraged(c);
        s.gait = dist > 0 && rage && dist > Num.ciclope_alcance + c.getBbWidth() * 0.5 ? 2 : dist > Num.ciclope_correr_distancia ? 1 : 0;
        // before its first furious run it warns you: the head goes down, the arms open, it roars, then it comes
        if (!rage) s.furyWarned = false;
        else if (s.gait == 2 && !s.furyWarned && s.move == NONE && Boss.stateOf(c) == Boss.NORMAL) {
            s.furyWarned = true;
            start(c, s, FURY, tg, now);
            return;
        }
        double want = !nav ? 0 : (s.gait == 2 ? Num.ciclope_furia_vel : s.gait == 1 ? Num.ciclope_correr_vel : Num.ciclope_andar_vel) / 20.0;
        double acc = Num.ciclope_correr_vel / 20.0 / Math.max(2, Num.ciclope_aceleracao * 20), dec = Num.ciclope_correr_vel / 20.0 / Math.max(2, Num.ciclope_freada * 20);
        s.allowed = want > s.allowed ? Math.min(want, s.allowed + acc) : Math.max(want, s.allowed - dec);
        // how hard it has to push to go that fast (its own speed, whatever Ice and Fire's AI asks)
        if (nav && v > 0.004) s.factor = Mth.clamp(s.factor * Mth.clamp(s.allowed / v, 0.75, 1.3), 0.02, 6);
        else if (nav) s.factor = Math.min(6, s.factor * 1.1);
        var speed = c.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, s.factor - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        // the way stops, the body does not: it carries on, slowing
        if (!nav && s.allowed > 0.008 && c.onGround()) c.setDeltaMovement(s.dirX * s.allowed, c.getDeltaMovement().y, s.dirZ * s.allowed);
        // its heading: what the AI turned to, taken in slowly; standing, a big turn is stepped round
        float asked = c.getYRot();
        if (Float.isNaN(s.yaw)) s.yaw = asked;
        float err = Mth.wrapDegrees(asked - s.yaw);
        if (tg != null && tg.isAlive() && v < 0.04) {
            float face = (float) (Mth.atan2(tg.getZ() - c.getZ(), tg.getX() - c.getX()) * Mth.RAD_TO_DEG) - 90f;
            err = Mth.wrapDegrees(face - s.yaw);
        }
        if (v < 0.03 && s.allowed < 0.01 && Math.abs(err) >= Num.ciclope_giro_minimo && now >= s.next - 10) { startTurn(c, s, err, now); return; }
        float max = (float) Num.ciclope_virada / 20f * (s.gait > 0 ? 0.7f : 1f);
        float wantT = Mth.clamp(err * 0.2f, -max, max);
        s.turnV += Mth.clamp(wantT - s.turnV, -max * 0.15f, max * 0.15f);
        s.yaw = s.yaw + s.turnV;
        c.setYRot(s.yaw); c.yBodyRot = s.yaw; c.setYHeadRot(s.yaw);
        // running into someone: the mass of it
        if (s.gait > 0 && v > Num.ciclope_correr_vel / 20.0 * 0.55) {
            List<Body.Box> bx = null;
            for (LivingEntity l : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(1.5), x -> x != c && x.isAlive() && !(x instanceof EntityCyclops))) {
                if (l instanceof Player p && (p.isSpectator() || p.isCreative() || Climb.on(p) == c) || l == s.held) continue;
                Long last = s.runHit.get(l.getId());
                if (last != null && now - last < 20) continue;
                if (bx == null) bx = Body.boxes(c, 1f);
                Vec3[] vel = Impact.speeds(c, bx);
                for (int i = 0; i < bx.size(); i++) {
                    Body.Box b = bx.get(i);
                    float hard = Impact.lands(c, bx, vel, i, l);
                    if (hard <= 0) continue;
                    boolean arm = b.part.contains("arm");
                    float k = arm ? (s.gait == 2 ? (float) Num.ciclope_furia_bracos : 0.6f) : b.part.contains("leg") ? 0.5f : 0.8f;
                    double kb = (arm && s.gait == 2 ? 3.2 : 1.6) * (0.6 + v * 5);
                    s.runHit.put(l.getId(), now);
                    hit(c, l, (float) Num.ciclope_corrida_dano * k * hard, kb, arm && s.gait == 2 ? 0.7 : 0.4, -s.dirX, -s.dirZ);
                    s.allowed *= 0.75;                   // it stumbles on, losing a little of its speed
                    break;
                }
            }
            if (now % 40 == 0) s.runHit.values().removeIf(t -> now - t > 40);
        }
    }

    static void tick(EntityCyclops c) {
        S s = st(c);
        long now = c.level().getGameTime();
        if (Math.abs(c.getBbHeight() - Num.ciclope_altura) > 0.05) c.refreshDimensions();
        // Ice and Fire's own attacks (and its grab onto its back) give way to ours
        Object an = c.getAnimation();
        if (an == EntityCyclops.ANIMATION_STOMP || an == EntityCyclops.ANIMATION_KICK || an == EntityCyclops.ANIMATION_EATPLAYER)
            c.setAnimation(dev.vladeezyy.rampart.animation.IAnimatedEntity.NO_ANIMATION);
        for (Entity p : List.copyOf(c.getPassengers())) p.stopRiding();
        LivingEntity tg = c.getTarget();
        int tid = tg != null && tg.isAlive() ? tg.getId() : -1;
        if (s.move == NONE) s.target = tid;
        // every part's speed this tick: a blow lands only where a part comes at someone (Impact)
        Impact.speeds(c, Body.boxes(c, 1f));
        int bstate = Boss.stateOf(c);
        if (bstate == Boss.DOWNED || bstate == Boss.SHAKING) bodyBlows(c, s, bstate, now);
        if (bstate != Boss.NORMAL) {
            if (s.move != NONE || s.held != null) cancel(c);
            s.allowed = 0; s.turnV = 0; s.yaw = c.yBodyRot;
            sync(c, s, false); return;
        }

        if (s.move != NONE) {
            String name = clipName(s.move, s.arg);
            Anim clip = Anim.get(name);
            float L = clip != null ? clip.length : 1.2f, t = time(s, now), f = t / L;
            Entity te = s.target >= 0 ? c.level().getEntity(s.target) : null;
            LivingEntity target = te instanceof LivingEntity l && l.isAlive() ? l : null;
            c.getNavigation().stop();
            Vec3 dv = c.getDeltaMovement();
            c.setDeltaMovement(0, dv.y, 0);
            if (s.move == TURN) {
                // the body comes round late (the head and chest lead, drawn on the client) and settles at the end
                float k = Mth.clamp((f - 0.15f) / 0.75f, 0f, 1f), e = k * k * (3 - 2 * k);
                s.yaw = s.turnStart + s.turnTotal * e;
                c.setYRot(s.yaw); c.yBodyRot = s.yaw; c.setYHeadRot(s.yaw);
            } else if (target != null && f < TRACK[s.move]) {
                // it turns to you through the wind-up, then it is committed
                float want = (float) (Mth.atan2(target.getZ() - c.getZ(), target.getX() - c.getX()) * Mth.RAD_TO_DEG) - 90f;
                float yaw = Mth.approachDegrees(c.yBodyRot, want, (float) Num.ciclope_virada / 20f * 1.4f);
                c.setYRot(yaw); c.yBodyRot = yaw; c.setYHeadRot(yaw); s.yaw = yaw;
            } else { c.setYRot(c.yBodyRot); s.yaw = c.yBodyRot; }
            s.turnV = 0;
            if (f >= 1f) {
                if (s.held != null) release(c, s, true);
                int was = s.move;
                s.move = NONE;
                s.next = was == TURN || was == SNORT || was == FURY ? now : now + Math.round(Num.ciclope_espera * 20 * (Boss.enraged(c) ? Num.ciclope_furia_espera : 1.0));
                sync(c, s, false);
                return;
            }
            if (s.move == TURN) bodyBlows(c, s, -1, now);       // stepping round, its arms and feet swing into whoever is there
            if (s.move == TURN || s.move == SNORT || s.move == EYE || s.move == FURY) { sync(c, s, false); return; }
            List<Body.Box> bx = Body.boxes(c, 1f);
            if (s.move == GRAB || s.move == HEADGRAB) {
                Vec3 hand = hand(c, bx);
                if (s.held == null && !s.bitten && f >= WINDOW[s.move][0] && f <= WINDOW[s.move][1]) {
                    Vec3 shoulder = Body.joint(c, "rightarm", 1f);
                    double arm = shoulder != null ? shoulder.distanceTo(hand) * 1.25 : 4;
                    if (s.move == GRAB && target != null && grabbable(target)) {
                        // the hand reaches out after you: it closes on you if you are in reach
                        Vec3 mid = target.position().add(0, target.getBbHeight() * 0.5, 0);
                        if (shoulder != null && shoulder.distanceTo(mid) <= arm) take(c, s, target);
                    } else if (s.move == HEADGRAB) {
                        // whoever is on its head: the hand plucks them off
                        for (Player p : Climb.climbers(c)) {
                            if (!onHead(Climb.part(p)) || p.position().add(0, 0.9, 0).distanceTo(hand) > 3.5) continue;
                            Climb.pluck(p);
                            take(c, s, p);
                            break;
                        }
                    }
                }
                if (s.held != null) {
                    LivingEntity h = s.held;
                    if (!h.isAlive() || h.level() != c.level()) { s.held = null; }
                    else {
                        if (h instanceof ServerPlayer sp) {
                            // a player's own game puts them in the hand as it is drawn; only pull them back if far off
                            ((dev.iafvivo.mixin.FloatingAccess) sp.connection).iafvivo$setFloating(0);
                            if (sp.position().distanceTo(hand) > 5) sp.connection.teleport(hand.x, hand.y - h.getBbHeight() * 0.5, hand.z, sp.getYRot(), sp.getXRot());
                        } else {
                            h.setPos(hand.x, hand.y - h.getBbHeight() * 0.5, hand.z);
                            h.setDeltaMovement(Vec3.ZERO);
                        }
                        h.fallDistance = 0;
                        // it bites only once what it holds is at its mouth; then chews, then spits them out
                        boolean atMouth = hand.distanceTo(mouth(c)) <= Math.max(2.0, c.getBbHeight() * 0.22);
                        if (!s.bitten && f >= BITE && atMouth) {
                            s.bitten = true;
                            deal(c, h, s.move, 1f);
                            c.level().playSound(null, h.blockPosition(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.HOSTILE, 1.5f, 0.4f);
                        }
                        if (s.bitten && s.chews < CHEW.length && f >= CHEW[s.chews]) {
                            s.chews++;
                            if (h.isAlive()) hit(c, h, (float) Num.ciclope_mastigar_dano, 0, 0, 0, 0);
                            c.level().playSound(null, h.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.HOSTILE, 1.6f, 0.4f);
                        }
                        if (f >= TOSS) release(c, s, true);
                    }
                }
            } else if (WINDOW[s.move] != null && f >= WINDOW[s.move][0] && f <= WINDOW[s.move][1]) {
                // the blow lands where its fist (or foot, or backside) touches
                Set<String> strikers = Set.of(STRIKERS[s.move]);
                Vec3[] vel = Impact.speeds(c, bx);
                for (LivingEntity l : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(8), x -> x != c && x.isAlive() && !(x instanceof EntityCyclops))) {
                    if (s.hit.contains(l.getId()) || l instanceof Player p && (p.isSpectator() || Climb.on(p) == c)) continue;
                    for (int i = 0; i < bx.size(); i++) {
                        if (!strikers.contains(bx.get(i).part)) continue;
                        float k = Impact.lands(c, bx, vel, i, l, reachMult(c, s));
                        if (k <= 0) continue;
                        s.hit.add(l.getId());
                        deal(c, l, s.move, k);
                        break;
                    }
                }
                if (s.move == SWEEP) {
                    // the drag: the arm sweeps through everything within its length, at ground level, in front and to the side
                    Vec3 sh = Body.joint(c, "leftarm", 1f), hd = null;
                    for (Body.Box b0 : bx) if (b0.part.equals("leftarm2")) hd = b0.c;
                    if (sh != null && hd != null) {
                        double arm = sh.distanceTo(hd) * 1.2 * reachMult(c, s);
                        Vec3 fw = Vec3.directionFromRotation(0, c.yBodyRot);
                        for (LivingEntity l : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(arm), x -> x != c && x.isAlive() && !(x instanceof EntityCyclops))) {
                            if (s.hit.contains(l.getId()) || l instanceof Player p && (p.isSpectator() || p.isCreative() || Climb.on(p) == c)) continue;
                            Vec3 to = l.position().subtract(c.position());
                            if (to.horizontalDistance() > arm + c.getBbWidth() * 0.5 || l.getY() > c.getY() + c.getBbHeight() * 0.5) continue;
                            if (to.horizontalDistance() > 1e-3 && to.multiply(1, 0, 1).normalize().dot(fw) < -0.35) continue;   // not behind it
                            s.hit.add(l.getId());
                            deal(c, l, s.move, 1f);
                        }
                    }
                }
                if ((s.move == STOMP || s.move == BUTT) && !s.shocked) {
                    // the foot (or all of it) comes down: the ground shakes round it; on it, they are thrown off
                    s.shocked = true;
                    Vec3 at = null;
                    String part = s.move == STOMP ? "rightleg2" : "body";
                    for (Body.Box b : bx) if (b.part.equals(part)) at = b.c;
                    if (at == null) at = c.position();
                    if (c.level() instanceof ServerLevel sl) {
                        double r = Num.ciclope_pisao_raio * (s.move == BUTT ? 1.6 : 1.0) * reachMult(c, s);
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, c.getBlockStateOn()), at.x, c.getY() + 0.1, at.z, s.move == BUTT ? 120 : 60, r * 0.5, 0.1, r * 0.5, 0.15);
                        sl.playSound(null, at.x, c.getY(), at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.6f, 0.5f);
                        final Vec3 a = at;
                        for (LivingEntity l : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(a.x - r, c.getY() - 1, a.z - r, a.x + r, c.getY() + 1.5, a.z + r),
                                x -> x != c && x.onGround() && !(x instanceof EntityCyclops) && !s.hit.contains(x.getId()))) {
                            s.hit.add(l.getId());
                            deal(c, l, s.move, 0.4f);
                        }
                        if (s.move == BUTT) for (Player p : Climb.climbers(c)) { Climb.throwOff(p); hit(c, p, (float) Num.ciclope_sentada_dano * 0.5f, 0, 0.2, 0, 0); }
                    }
                }
            }
            sync(c, s, false);
            return;
        }

        heft(c, s, now);
        if (s.move != NONE) { sync(c, s, true); return; }

        // someone climbing it: whoever is on its head it plucks off; on its back, it drops its weight on them
        var on = Climb.climbers(c);
        if (!on.isEmpty() && now >= s.nextClimbAct && now >= s.next) {
            Player head = null, back = null;
            for (Player p : on) { String part = Climb.part(p); if (onHead(part)) head = p; else if (onBack(part)) back = p; }
            if (head != null) { start(c, s, HEADGRAB, null, now); s.nextClimbAct = now + 200; sync(c, s, true); return; }
            if (back != null && c.getRandom().nextFloat() < 0.5f) { start(c, s, BUTT, null, now); s.nextClimbAct = now + 240; sync(c, s, true); return; }
            s.nextClimbAct = now + 60;
        }

        // someone glued to it: the longer they stay, the further its blows reach (it makes room for itself)
        double reach0 = c.getBbWidth() * 0.5 + Num.ciclope_alcance;
        LivingEntity glued = null;
        for (LivingEntity l : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(reach0), x -> x != c && x.isAlive() && !(x instanceof EntityCyclops)
                && !(x instanceof Player p && (p.isSpectator() || p.isCreative() || Climb.on(p) == c)))) {
            if (Math.sqrt(c.distanceToSqr(l)) - c.getBbWidth() * 0.5 <= reach0 * 0.6 && (glued == null || c.distanceToSqr(l) < c.distanceToSqr(glued))) glued = l;
        }
        s.press = Mth.clamp(s.press + (glued != null ? 1f : -0.6f) / (float) Math.max(1, Num.ciclope_pressao_tempo * 20), 0f, 1f);
        // whoever hurts it from afar is not left alone: now and then it turns on them (unless someone is glued to it)
        boolean rage = Boss.enraged(c);
        if (glued == null && now >= s.nextRetarget && c.getRandom().nextFloat() < Num.ciclope_trocar_alvo) {
            s.nextRetarget = now + 100;
            LivingEntity far = Boss.farthestFoe(c, 32);
            if (far != null && far != tg) { c.setTarget(far); tg = far; }
        } else if (glued != null && tg != glued && (tg == null || !tg.isAlive() || Math.sqrt(c.distanceToSqr(tg)) > reach0 * 2)) { c.setTarget(glued); tg = glued; }
        // its fury: it roars every so often, and does not stop between blows
        if (rage && now >= s.nextRageRoar) {
            s.nextRageRoar = now + 160 + c.getRandom().nextInt(120);
            c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 3f, 0.45f);
        }

        // choosing a blow: only once you are within its reach, and not too soon after the last
        if (tg != null && tg.isAlive() && now >= s.next) {
            double dx = tg.getX() - c.getX(), dz = tg.getZ() - c.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz) - tg.getBbWidth() * 0.5;
            double reach = c.getBbWidth() * 0.5 + Num.ciclope_alcance * reachMult(c, s);
            boolean level = tg.getY() <= c.getY() + c.getBbHeight() * 0.75 && tg.getY() >= c.getY() - 2;
            if (dist <= reach * 2.5 && dist > reach && now >= s.nextSnort && c.getRandom().nextFloat() < Num.ciclope_rosnar_chance / 20f) {
                // first a snort: it hunches, glares and growls
                start(c, s, SNORT, tg, now); s.nextSnort = now + 400;
            } else if (dist <= reach && level) {
                float r = c.getRandom().nextFloat();
                int move;
                boolean close = dist < reach * 0.55 || glued != null && glued == tg;
                if (close) move = r < 0.45f ? STOMP : r < 0.85f ? SWEEP : KICK;                      // too close: it stamps and drags them off
                else if (grabbable(tg) && r < Num.ciclope_agarrar_chance) move = GRAB;
                else if (r < Num.ciclope_agarrar_chance + Num.ciclope_varrida_chance) move = SWEEP;
                else move = c.getRandom().nextFloat() < 0.65f ? PUNCH : KICK;
                start(c, s, move, tg, now);
            }
        }
        sync(c, s, false);
    }

    /** going down or shaking itself: whatever part of it comes down on (or swings into) someone hits them, once */
    static void bodyBlows(EntityCyclops c, S s, int state, long now) {
        List<Body.Box> bx = Body.boxes(c, 1f);
        Vec3[] vel = Impact.speeds(c, bx);
        Set<String> regions = state == Boss.DOWNED ? Set.of("tronco", "barriga", "cabeca", "ombros") : state < 0 ? Set.of("bracos", "maos", "pes", "pernas") : Set.of("bracos", "maos", "tronco", "barriga");
        for (LivingEntity l : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(4), x -> x != c && x.isAlive() && !(x instanceof EntityCyclops))) {
            if (l instanceof Player p && (p.isSpectator() || p.isCreative() || Climb.on(p) == c) || l == s.held) continue;
            Long last = s.runHit.get(l.getId());
            if (last != null && now - last < 20) continue;
            for (int i = 0; i < bx.size(); i++) {
                if (!regions.contains(Impact.region(bx.get(i).part))) continue;
                float k = Impact.lands(c, bx, vel, i, l);
                if (k <= 0) continue;
                s.runHit.put(l.getId(), now);
                Vec3 out = l.position().subtract(bx.get(i).c);
                if (state == Boss.DOWNED) hit(c, l, (float) Num.ciclope_queda_dano * k, 1.0, 0.3, -out.x, -out.z);
                else if (state < 0) hit(c, l, (float) Num.ciclope_giro_dano * k, 1.6, 0.3, -out.x, -out.z);
                else hit(c, l, (float) Num.ciclope_sacudir_dano * k, 1.8, 0.4, -out.x, -out.z);
                break;
            }
        }
    }

    /** how much further its blows reach: someone glued to it a while, and its fury */
    static double reachMult(EntityCyclops c, S s) {
        return (1 + s.press * Num.ciclope_pressao_alcance) * (Boss.enraged(c) ? Num.ciclope_furia_alcance : 1.0);
    }

    static void take(EntityCyclops c, S s, LivingEntity t) {
        s.held = t;
        c.level().playSound(null, t.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.HOSTILE, 1.5f, 0.5f);
        if (t instanceof ServerPlayer sp) Climb.anim(sp, "jogador_cair", true, c.getId());
    }


    static final ResourceLocation SLOW = ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "brute_slow");

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (e.getEntity() instanceof EntityCyclops c && !c.level().isClientSide && c.isAlive() && Num.chefes_ligado) Safe.run("Brute.tick", () -> Brute.tick(c));
        }

        /** ten blocks tall: its hitbox grows with it */
        @SubscribeEvent
        public static void size(EntityEvent.Size e) {
            if (!(e.getEntity() instanceof EntityCyclops)) return;
            EntityDimensions d = e.getNewSize();
            if (d.height() <= 0.01f) return;
            e.setNewSize(d.scale((float) (Num.ciclope_altura / d.height())));
        }

        /** Ice and Fire's eye (a small box at its old eye height) no longer stops arrows: its eye is on the model */
        @SubscribeEvent
        public static void arrow(ProjectileImpactEvent e) {
            if (e.getRayTraceResult() instanceof EntityHitResult h && h.getEntity().getClass().getSimpleName().equals("EntityCyclopsEye")) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void died(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
            if (e.getEntity() instanceof EntityCyclops c) { S s = ST.get(c); if (s != null && s.held != null) release(c, s, false); }
        }
    }
}
