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

    public static final int NONE = 0, PUNCH = 1, STOMP = 2, KICK = 3, GRAB = 4;
    public static final String[] CLIP = {null, "ciclope_soco", "ciclope_pisao", "ciclope_chute", "ciclope_agarrar"};
    /** the part of the clip (fractions) when the blow can land; for the grab, when the hand can close */
    static final float[][] WINDOW = {null, {0.42f, 0.6f}, {0.5f, 0.66f}, {0.44f, 0.62f}, {0.2f, 0.42f}};
    static final String[][] STRIKERS = {null, {"rightarm2"}, {"rightleg2"}, {"rightleg2"}, {"rightarm2"}};
    /** until when it still turns to follow you (then it is committed) */
    static final float[] TRACK = {0, 0.38f, 0.42f, 0.36f, 0.5f};
    static final float BITE = 0.74f;

    static final class S {
        int move; long start, next; int target = -1;
        final Set<Integer> hit = new HashSet<>();
        LivingEntity held; boolean bitten, shocked;
        int sMove = -1, sTarget = -2, sHeld = -2;
    }
    private static final Map<EntityCyclops, S> ST = Collections.synchronizedMap(new WeakHashMap<>());
    static S st(EntityCyclops c) { return ST.computeIfAbsent(c, k -> new S()); }

    private static final ThreadLocal<Boolean> DEALING = ThreadLocal.withInitial(() -> false);
    static boolean dealing() { return DEALING.get(); }

    public static boolean idle(EntityCyclops c) { S s = ST.get(c); return s == null || s.move == NONE; }

    public static float ritmo() { return (float) Math.max(0.1, Num.ciclope_golpe_ritmo); }
    /** where in the clip it is (seconds of the clip) */
    static float time(S s, long now) { return (now - s.start) / 20f * ritmo(); }

    /** stop what it is doing (it reels, goes down, shakes): drops whoever it held */
    static void cancel(EntityCyclops c) {
        S s = ST.get(c);
        if (s == null) return;
        if (s.held != null) release(c, s, false);
        s.move = NONE;
        s.next = c.level().getGameTime() + 20;
    }

    // ------------------------------------------------------------------------------------------- its body on the server
    /** at rest, plus the clip its blow or its state plays */
    static float[][] serverPose(LivingEntity b, Body.RigData r) {
        float[][] pose = r.rest();
        Anim clip = null; float t = 0;
        Object[] sc = Boss.stateClip(b);
        if (sc != null) { clip = Anim.get((String) sc[0]); t = (Float) sc[1]; }
        else if (b instanceof EntityCyclops c) {
            S s = ST.get(c);
            if (s != null && s.move != NONE) { clip = Anim.get(CLIP[s.move]); t = time(s, b.level().getGameTime()); }
        }
        if (clip == null) return pose;
        Anim.Pose p = new Anim.Pose();
        clip.sample(Math.max(0, t), p);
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
    public record Sync(int boss, int move, long start, int target, int held) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "brute"));
        public static final StreamCodec<ByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(ByteBuf b) { return new Sync(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), b.readLong(), b.readInt(), b.readInt()); }
            @Override public void encode(ByteBuf b, Sync s) { ByteBufCodecs.VAR_INT.encode(b, s.boss); ByteBufCodecs.VAR_INT.encode(b, s.move); b.writeLong(s.start); b.writeInt(s.target); b.writeInt(s.held); }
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
        PacketDistributor.sendToPlayersTrackingEntity(c, new Sync(c.getId(), s.move, s.start, s.target, held));
    }

    // ------------------------------------------------------------------------------------------- blows
    static void start(EntityCyclops c, S s, int move, LivingEntity t, long now) {
        s.move = move; s.start = now; s.target = t.getId(); s.hit.clear(); s.bitten = false; s.shocked = false;
        c.getNavigation().stop();
        c.level().playSound(null, c.blockPosition(), SoundEvents.RAVAGER_ATTACK, SoundSource.HOSTILE, 1.4f, 0.55f);
    }

    static float damage(int move) {
        return (float) (move == STOMP ? Num.ciclope_pisao_dano : move == KICK ? Num.ciclope_chute_dano : move == GRAB ? Num.ciclope_mordida_dano : Num.ciclope_soco_dano);
    }

    /** a heavy blow on someone: it hurts, throws them, wears their armour; a raised shield takes it and is knocked aside */
    static void deal(EntityCyclops c, LivingEntity t, int move, float share) {
        boolean blocking = t instanceof Player p && p.isBlocking();
        float dmg = damage(move) * share;
        boolean hurt;
        DEALING.set(true);
        try { hurt = t.hurt(c.damageSources().mobAttack(c), dmg); } finally { DEALING.set(false); }
        if (blocking && t instanceof Player p) {
            p.getCooldowns().addCooldown(p.getUseItem().getItem(), 100);
            p.stopUsingItem();
            c.level().broadcastEntityEvent(p, (byte) 30);
        }
        if (!hurt && !blocking) return;
        double kb = move == KICK ? 2.4 : move == STOMP ? 0.9 : 1.6;
        t.knockback(kb * share, c.getX() - t.getX(), c.getZ() - t.getZ());
        t.setDeltaMovement(t.getDeltaMovement().add(0, move == STOMP ? 0.55 : 0.35, 0));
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

    static void tick(EntityCyclops c) {
        S s = st(c);
        long now = c.level().getGameTime();
        // walking slowly
        var speed = c.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, Num.ciclope_passo - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        if (Math.abs(c.getBbHeight() - Num.ciclope_altura) > 0.05) c.refreshDimensions();
        // Ice and Fire's own attacks (and its grab onto its back) give way to ours
        Object an = c.getAnimation();
        if (an == EntityCyclops.ANIMATION_STOMP || an == EntityCyclops.ANIMATION_KICK || an == EntityCyclops.ANIMATION_EATPLAYER)
            c.setAnimation(dev.vladeezyy.rampart.animation.IAnimatedEntity.NO_ANIMATION);
        for (Entity p : List.copyOf(c.getPassengers())) p.stopRiding();
        LivingEntity tg = c.getTarget();
        int tid = tg != null && tg.isAlive() ? tg.getId() : -1;
        if (s.move == NONE) s.target = tid;
        if (Boss.stateOf(c) != Boss.NORMAL) { if (s.move != NONE || s.held != null) cancel(c); sync(c, s, false); return; }

        if (s.move != NONE) {
            Anim clip = Anim.get(CLIP[s.move]);
            float L = clip != null ? clip.length : 1.2f, t = time(s, now), f = t / L;
            Entity te = c.level().getEntity(s.target);
            LivingEntity target = te instanceof LivingEntity l && l.isAlive() ? l : null;
            c.getNavigation().stop();
            Vec3 dv = c.getDeltaMovement();
            c.setDeltaMovement(0, dv.y, 0);
            // it turns to you through the wind-up, then it is committed
            if (target != null && f < TRACK[s.move]) {
                float want = (float) (Mth.atan2(target.getZ() - c.getZ(), target.getX() - c.getX()) * Mth.RAD_TO_DEG) - 90f;
                float yaw = Mth.approachDegrees(c.yBodyRot, want, 5f);
                c.setYRot(yaw); c.yBodyRot = yaw; c.setYHeadRot(yaw);
            } else { c.setYRot(c.yBodyRot); }
            if (f >= 1f) {
                if (s.held != null) release(c, s, true);
                s.move = NONE; s.next = now + Math.round(Num.ciclope_espera * 20);
                sync(c, s, false);
                return;
            }
            List<Body.Box> bx = Body.boxes(c, 1f);
            if (s.move == GRAB) {
                Vec3 hand = hand(c, bx);
                if (s.held == null && !s.bitten && f >= WINDOW[GRAB][0] && f <= WINDOW[GRAB][1] && target != null && grabbable(target)) {
                    // the hand reaches out after you: it closes on you if you are in reach
                    Vec3 shoulder = Body.joint(c, "rightarm", 1f);
                    double arm = shoulder != null ? shoulder.distanceTo(hand) * 1.25 : 4;
                    Vec3 mid = target.position().add(0, target.getBbHeight() * 0.5, 0);
                    if (shoulder != null && shoulder.distanceTo(mid) <= arm) {
                        s.held = target;
                        c.level().playSound(null, target.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.HOSTILE, 1.5f, 0.5f);
                        if (target instanceof ServerPlayer sp) Climb.anim(sp, "jogador_cair", true, c.getId());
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
                        if (!s.bitten && f >= BITE) {
                            s.bitten = true;
                            deal(c, h, GRAB, 1f);
                            c.level().playSound(null, h.blockPosition(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.HOSTILE, 1.5f, 0.4f);
                        }
                    }
                }
            } else if (f >= WINDOW[s.move][0] && f <= WINDOW[s.move][1]) {
                // the blow lands where its fist (or foot) touches
                Set<String> strikers = Set.of(STRIKERS[s.move]);
                for (LivingEntity l : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(8), x -> x != c && x.isAlive() && !(x instanceof EntityCyclops))) {
                    if (s.hit.contains(l.getId()) || l instanceof Player p && (p.isSpectator() || Climb.on(p) == c)) continue;
                    var ab = l.getBoundingBox().inflate(0.1);
                    for (Body.Box b : bx) {
                        if (!strikers.contains(b.part) || !b.touches(ab)) continue;
                        s.hit.add(l.getId());
                        deal(c, l, s.move, 1f);
                        break;
                    }
                }
                if (s.move == STOMP && !s.shocked) {
                    // the foot comes down: the ground shakes round it
                    s.shocked = true;
                    Vec3 foot = null;
                    for (Body.Box b : bx) if (b.part.equals("rightleg2")) foot = b.c;
                    if (foot != null && c.level() instanceof ServerLevel sl) {
                        double r = Num.ciclope_pisao_raio;
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, c.getBlockStateOn()), foot.x, c.getY() + 0.1, foot.z, 60, r * 0.5, 0.1, r * 0.5, 0.15);
                        sl.playSound(null, foot.x, c.getY(), foot.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.6f, 0.5f);
                        for (LivingEntity l : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(foot.x - r, c.getY() - 1, foot.z - r, foot.x + r, c.getY() + 1.5, foot.z + r),
                                x -> x != c && x.onGround() && !(x instanceof EntityCyclops) && !s.hit.contains(x.getId()))) {
                            s.hit.add(l.getId());
                            deal(c, l, STOMP, 0.4f);
                        }
                    }
                }
            }
            sync(c, s, false);
            return;
        }

        // choosing a blow: only once you are within its reach, and not too soon after the last
        if (tg != null && tg.isAlive() && now >= s.next && Boss.stateOf(c) == Boss.NORMAL) {
            double dx = tg.getX() - c.getX(), dz = tg.getZ() - c.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz) - tg.getBbWidth() * 0.5;
            double reach = c.getBbWidth() * 0.5 + Num.ciclope_alcance;
            boolean level = tg.getY() <= c.getY() + c.getBbHeight() * 0.75 && tg.getY() >= c.getY() - 2;
            if (dist <= reach && level) {
                float r = c.getRandom().nextFloat();
                int move;
                if (grabbable(tg) && r < Num.ciclope_agarrar_chance) move = GRAB;
                else if (dist < reach * 0.55 && c.getRandom().nextFloat() < 0.45f) move = STOMP;
                else move = c.getRandom().nextFloat() < 0.65f ? PUNCH : KICK;
                start(c, s, move, tg, now);
            }
        }
        sync(c, s, false);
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
