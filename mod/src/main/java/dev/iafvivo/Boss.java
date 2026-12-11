package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Big monsters fought as bosses, the Dragon's Dogma way. Every boss shares the same states and only its profile
 * changes (where its weak points are, how much it takes to bring it down, whether it can be climbed):
 * NORMAL; STAGGERED (a hard blow: it reels a moment); DOWNED (its stagger bar filled: it goes down, weak points
 * exposed); SHAKING (someone is on it: it shakes to throw them off). Below a share of its life it is ENRAGED (faster,
 * hits harder). Two bars at the top of the screen for whoever fights it: its life and its stagger.
 * Where a blow lands is read on an ellipsoid round its body: azimuth (0 = its front) and elevation (90 = the top).
 */
public final class Boss {
    private Boss() {}

    public static final int NORMAL = 0, STAGGERED = 1, DOWNED = 2, SHAKING = 3;

    /** a weak point (or a hard one): where on the body (degrees), what it does to the damage and to the stagger */
    public record Zone(String name, float azMax, float elMin, float elMax, float damage, float stagger) {
        boolean has(float az, float el) { return Math.abs(az) <= azMax && el >= elMin && el <= elMax; }
    }

    /** what kind of boss: its weak points, how wide the climbable body is (times its hitbox), its name for the shake */
    public record Profile(String id, List<Zone> zones, float widen, float heighten, boolean climbable) {
        Zone zone(float az, float el) {
            for (Zone z : zones) if (z.has(az, el)) return z;
            return null;
        }
    }

    // the cyclops: its head and the eye are the weak point; its legs topple it (the stagger)
    public static final Profile CYCLOPS = new Profile("ciclope", List.of(
            new Zone("olho", 70, 55, 90, 2.5f, 3.0f),
            new Zone("cabeca", 180, 60, 90, 1.8f, 2.0f),
            new Zone("pernas", 180, -90, -40, 1.0f, 2.2f)), 1.35f, 1.0f, true);
    // a dragon: the head, and the heart under its chest (the soft belly in front)
    public static final Profile DRAGON = new Profile("dragao", List.of(
            new Zone("cabeca", 35, 5, 90, 2.0f, 2.5f),
            new Zone("coracao", 70, -90, -30, 2.5f, 3.0f),
            new Zone("costas", 180, 50, 90, 1.2f, 1.0f)), 1.0f, 1.0f, true);

    /** the profile of a boss (null: not a boss) */
    public static Profile profile(Entity e) {
        if (!Num.chefes_ligado || !(e instanceof LivingEntity)) return null;
        if (e instanceof EntityCyclops) return CYCLOPS;
        if (e instanceof EntityDragonBase d && d.getDragonStage() >= Num.chefe_dragao_estagio && !d.isModelDead()) return DRAGON;
        return null;
    }

    // ------------------------------------------------------------------------------------------- the body as an ellipsoid
    public static double radiusH(LivingEntity b) { Profile p = profile(b); return b.getBbWidth() * 0.5 * (p != null ? p.widen() : 1f); }
    public static double radiusV(LivingEntity b) { Profile p = profile(b); return b.getBbHeight() * 0.5 * (p != null ? p.heighten() : 1f); }
    public static Vec3 center(LivingEntity b, float partial) {
        return new Vec3(Mth.lerp(partial, b.xo, b.getX()), Mth.lerp(partial, b.yo, b.getY()) + b.getBbHeight() * 0.5, Mth.lerp(partial, b.zo, b.getZ()));
    }

    /** a point in the world as {azimuth, elevation} on the boss (degrees; azimuth 0 = its front, + = its right) */
    public static float[] spot(LivingEntity b, Vec3 p) {
        Vec3 c = center(b, 1f);
        double dx = p.x - c.x, dy = p.y - c.y, dz = p.z - c.z;
        double yaw = Math.toRadians(b.yBodyRot);
        double f = -Math.sin(yaw) * dx + Math.cos(yaw) * dz, r = -Math.cos(yaw) * dx - Math.sin(yaw) * dz;
        double az = Math.toDegrees(Math.atan2(r, f));
        double el = Math.toDegrees(Math.atan2(dy / Math.max(0.1, radiusV(b)), Math.hypot(f, r) / Math.max(0.1, radiusH(b))));
        return new float[]{(float) az, (float) el};
    }

    /** the point on the boss's body at {azimuth, elevation}, pushed out by `out` blocks (where a climber is) */
    public static Vec3 surface(LivingEntity b, float az, float el, double out, float partial) {
        Vec3 c = center(b, partial);
        double yaw = Math.toRadians(Mth.rotLerp(partial, b.yBodyRotO, b.yBodyRot));
        double a = Math.toRadians(az), e = Math.toRadians(el);
        double rh = radiusH(b) + out, rv = radiusV(b) + out;
        double f = rh * Math.cos(e) * Math.cos(a), r = rh * Math.cos(e) * Math.sin(a), y = rv * Math.sin(e);
        return c.add(-Math.sin(yaw) * f - Math.cos(yaw) * r, y, Math.cos(yaw) * f - Math.sin(yaw) * r);
    }

    /** where a blow lands: the arrow's tip, or the attacker's aim on the body */
    static float[] hitSpot(LivingEntity b, DamageSource s) {
        Entity att = s.getEntity(), direct = s.getDirectEntity();
        if (att instanceof Player p && Climb.on(p) == b) return Climb.spot(p);
        if (direct != null && direct != att) return spot(b, direct.position());
        if (att instanceof LivingEntity l) {
            Vec3 eye = l.getEyePosition(), look = l.getLookAngle();
            var hit = b.getBoundingBox().inflate(0.6).clip(eye, eye.add(look.scale(12)));
            return spot(b, hit.orElse(eye.add(look.scale(Math.max(0, eye.distanceTo(center(b, 1f)) - radiusH(b))))));
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------- state
    static final class State {
        int state = NORMAL;
        long until, lastHit, nextShake = -1, climbedSince = -1;
        float stagger;                 // 0..1
        boolean enraged;
        final Map<UUID, Long> fought = new HashMap<>();
        ServerBossEvent life, daze;
        int synced = -1; float syncedStagger = -1; boolean syncedRage;
    }
    private static final Map<LivingEntity, State> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    static State state(LivingEntity b) { return STATES.computeIfAbsent(b, k -> new State()); }

    /** both sides: the state the boss is in */
    public static int stateOf(LivingEntity b) {
        if (b.level().isClientSide) {
            ClientView v = CLIENT.get(b.getId());
            return v == null || v.state() != NORMAL && b.level().getGameTime() - v.at() > v.left() + 10 ? NORMAL : v.state();
        }
        State s = STATES.get(b);
        return s == null ? NORMAL : s.state;
    }
    public static boolean shaking(LivingEntity b) { return stateOf(b) == SHAKING; }
    public static boolean down(LivingEntity b) { int s = stateOf(b); return s == DOWNED || s == STAGGERED; }

    /** fill the stagger bar (amount: damage after weak points); a hard blow makes it reel, a full bar brings it down */
    static void stagger(LivingEntity b, State s, float amount) {
        if (s.state == DOWNED) return;
        float max = (float) Math.max(1.0, b.getMaxHealth() * Num.chefe_atordoar_fracao);
        float add = amount / max;
        s.stagger = Math.min(1f, s.stagger + add);
        long now = b.level().getGameTime();
        s.lastHit = now;
        if (s.stagger >= 1f) { down(b, s); return; }
        if (add >= Num.chefe_cambalear_golpe && s.state != STAGGERED) {
            s.state = STAGGERED; s.until = now + 24;
            stopActing(b);
            if (b instanceof EntityDragonBase d) Acts.lock(d, 1.2f);
            b.level().playSound(null, b.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.6f, 0.6f);
        }
    }

    /** the bar is full: it goes down (a flying dragon falls out of the sky) */
    static void down(LivingEntity b, State s) {
        long now = b.level().getGameTime();
        float hold = (float) Num.chefe_caido_tempo;
        s.state = DOWNED;
        s.stagger = 1f;
        float len = hold + 2.6f;                                      // falling, lying there, getting up
        if (b instanceof EntityDragonBase d) {
            if (d.isFlying() || d.isHovering()) { Grapple.knockDown(d); len += 3f; }
            else Acts.play(d, Acts.FALL, hold, 0);
            len = Math.max(len, Acts.length(Acts.FALL, hold));
        }
        s.until = now + Math.round(len * 20);
        stopActing(b);
        b.level().playSound(null, b.blockPosition(), SoundEvents.GENERIC_BIG_FALL, SoundSource.HOSTILE, 3f, 0.5f);
        b.level().playSound(null, b.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.8f, 0.4f);
    }

    /** no attack carries on while it reels or lies there */
    static void stopActing(LivingEntity b) {
        if (b instanceof Mob m) m.getNavigation().stop();
        if (b instanceof EntityCyclops c) c.setAnimation(dev.vladeezyy.rampart.animation.IAnimatedEntity.NO_ANIMATION);
    }

    static final ResourceLocation RAGE = ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "boss_rage");

    // ------------------------------------------------------------------------------------------- network
    /** server -> watchers: the boss's state, its stagger bar (0..1), enraged, ticks left in that state */
    public record Sync(int boss, int state, float stagger, boolean rage, int left) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "boss"));
        public static final StreamCodec<ByteBuf, Sync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Sync::boss, ByteBufCodecs.VAR_INT, Sync::state, ByteBufCodecs.FLOAT, Sync::stagger,
                ByteBufCodecs.BOOL, Sync::rage, ByteBufCodecs.VAR_INT, Sync::left, Sync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** client: what the server last said about each boss (state, when it was said, ticks left then) */
    public record ClientView(int state, float stagger, boolean rage, long at, int left) {}
    public static final Map<Integer, ClientView> CLIENT = new java.util.concurrent.ConcurrentHashMap<>();

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Sync.TYPE, Sync.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                var lvl = ctx.player().level();
                CLIENT.put(p.boss(), new ClientView(p.state(), p.stagger(), p.rage(), lvl.getGameTime(), p.left()));
            }));
        }
    }

    static void sync(LivingEntity b, State s, boolean force) {
        if (!force && s.synced == s.state && Math.abs(s.syncedStagger - s.stagger) < 0.02f && s.syncedRage == s.enraged) return;
        s.synced = s.state; s.syncedStagger = s.stagger; s.syncedRage = s.enraged;
        int left = (int) Math.max(0, s.until - b.level().getGameTime());
        PacketDistributor.sendToPlayersTrackingEntity(b, new Sync(b.getId(), s.state, s.stagger, s.enraged, left));
    }

    // ------------------------------------------------------------------------------------------- the bars
    static void bars(LivingEntity b, State s) {
        if (!(b.level() instanceof ServerLevel sl)) return;
        long now = b.level().getGameTime();
        if (s.life == null) {
            s.life = new ServerBossEvent(b.getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
            s.daze = new ServerBossEvent(Component.translatable("iafvivo.boss.stagger"), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_6);
        }
        s.life.setName(b.getDisplayName());
        s.life.setProgress(Mth.clamp(b.getHealth() / b.getMaxHealth(), 0f, 1f));
        s.life.setColor(s.enraged ? BossEvent.BossBarColor.PINK : BossEvent.BossBarColor.RED);
        boolean downed = s.state == DOWNED;
        s.daze.setName(Component.translatable(downed ? "iafvivo.boss.downed" : s.state == SHAKING ? "iafvivo.boss.shaking" : "iafvivo.boss.stagger"));
        s.daze.setColor(downed ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.YELLOW);
        s.daze.setProgress(downed ? Mth.clamp((s.until - now) / (float) Math.max(1, Math.round((Num.chefe_caido_tempo + 2.6) * 20)), 0f, 1f) : s.stagger);
        double range = Num.chefe_barra_alcance;
        long keep = Math.round(Num.chefe_barra_lembra * 20);
        List<ServerPlayer> want = new ArrayList<>();
        if (b.isAlive())
            for (ServerPlayer p : sl.players()) {
                if (p.distanceToSqr(b) > range * range) continue;
                Long t = s.fought.get(p.getUUID());
                boolean engaged = t != null && now - t < keep || b instanceof Mob m && m.getTarget() == p || Climb.on(p) == b;
                if (engaged) want.add(p);
            }
        for (ServerPlayer p : new ArrayList<>(s.life.getPlayers())) if (!want.contains(p)) { s.life.removePlayer(p); s.daze.removePlayer(p); }
        for (ServerPlayer p : want) {
            if (!s.life.getPlayers().contains(p)) s.life.addPlayer(p);
            boolean showDaze = s.stagger > 0.001f || s.state != NORMAL;
            if (showDaze && !s.daze.getPlayers().contains(p)) s.daze.addPlayer(p);
            else if (!showDaze && s.daze.getPlayers().contains(p)) s.daze.removePlayer(p);
        }
    }

    static void drop(LivingEntity b) {
        State s = STATES.remove(b);
        if (s != null && s.life != null) { s.life.removeAllPlayers(); s.daze.removeAllPlayers(); }
    }

    // ------------------------------------------------------------------------------------------- events
    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        /** where it was hit decides how much it hurts and how much it shakes it; a boss knocked flat hurts no one */
        @SubscribeEvent
        public static void hurt(LivingIncomingDamageEvent e) { Safe.run("Boss.hurt", () -> hurt$(e)); }
        static void hurt$(LivingIncomingDamageEvent e) {
            LivingEntity v = e.getEntity();
            if (v.level().isClientSide) return;
            Entity att = e.getSource().getEntity();
            // the boss hits someone: not while it reels or lies there; harder when enraged
            if (att instanceof LivingEntity ab && att != v && profile(att) != null) {
                State s = STATES.get(ab);
                if (s != null && (s.state == DOWNED || s.state == STAGGERED)) { e.setCanceled(true); return; }
                if (s != null && s.enraged) e.setAmount(e.getAmount() * (float) Num.chefe_furia_dano);
            }
            Profile pr = profile(v);
            if (pr == null || !v.isAlive() || att == null || att == v) return;
            if (v instanceof OwnableEntity o && o.getOwner() == att) return;          // its owner playing with it
            State s = state(v);
            float dmg = e.getAmount(), stg = 1f;
            float[] at = att instanceof Player || e.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile ? hitSpot(v, e.getSource()) : null;
            Zone z = at != null ? pr.zone(at[0], at[1]) : null;
            if (z != null) {
                dmg *= z.damage(); stg = z.stagger();
                if (s.state == DOWNED) dmg *= (float) Num.chefe_caido_dano;
                if (z.damage() > 1.4f && v.level() instanceof ServerLevel sl) {        // a weak point: you feel it
                    Vec3 p = surface(v, at[0], at[1], 0.2, 1f);
                    sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, p.x, p.y, p.z, 10, 0.2, 0.2, 0.2, 0.3);
                    sl.playSound(null, p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2f, 0.7f);
                }
            }
            if (att instanceof Player cl && Climb.on(cl) == v) dmg *= (float) Num.escalada_dano;
            e.setAmount(dmg);
            if (att instanceof Player p) s.fought.put(p.getUUID(), v.level().getGameTime());
            stagger(v, s, dmg * stg);
            sync(v, s, false);
        }

        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { Safe.run("Boss.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof LivingEntity b) || b.level().isClientSide) return;
            Profile pr = profile(b);
            if (pr == null) { if (STATES.containsKey(b)) drop(b); return; }
            State s = state(b);
            long now = b.level().getGameTime();
            // the bar empties when it is left alone a while
            if (s.state != DOWNED && now - s.lastHit > Num.chefe_atordoar_espera * 20)
                s.stagger = Math.max(0f, s.stagger - (float) Num.chefe_atordoar_esvazia / 20f);
            // states run out
            if (s.state != NORMAL && now >= s.until) {
                if (s.state == DOWNED) s.stagger = 0f;
                s.state = NORMAL;
            }
            if (s.state == DOWNED || s.state == STAGGERED) {
                if (b instanceof Mob m) { m.getNavigation().stop(); m.setZza(0); m.setXxa(0); m.setJumping(false); }
                if (b.onGround()) { Vec3 v = b.getDeltaMovement(); b.setDeltaMovement(0, v.y, 0); }
            }
            // enraged below a share of its life
            boolean rage = b.getHealth() < b.getMaxHealth() * Num.chefe_furia_vida && b.isAlive();
            if (rage != s.enraged) {
                s.enraged = rage;
                var speed = b.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed != null) {
                    if (rage) speed.addOrUpdateTransientModifier(new AttributeModifier(RAGE, Num.chefe_furia_velocidade, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
                    else speed.removeModifier(RAGE);
                }
                if (rage) {
                    if (b instanceof EntityCyclops c && s.state == NORMAL) c.setAnimation(EntityCyclops.ANIMATION_ROAR);
                    else if (b instanceof EntityDragonBase d && s.state == NORMAL) Acts.play(d, Acts.ROAR_CHALLENGE, 0, 200);
                    b.level().playSound(null, b.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.5f, 0.6f);
                }
            }
            // someone on it: after a while it shakes to throw them off
            int on = Climb.count(b);
            if (on > 0) {
                if (s.climbedSince < 0) { s.climbedSince = now; s.nextShake = now + Math.round(Num.escalada_sacudir_primeiro * 20); }
                if (s.state == NORMAL && now >= s.nextShake) {
                    s.state = SHAKING;
                    s.until = now + Math.round(Num.escalada_sacudir_tempo * 20);
                    s.nextShake = s.until + Math.round(Num.escalada_sacudir_intervalo * 20 * (1 + 0.5 * b.getRandom().nextFloat()));
                    stopActing(b);
                    b.level().playSound(null, b.blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 2f, 0.6f);
                }
            } else { s.climbedSince = -1; if (s.state == SHAKING) s.state = NORMAL; }
            if (s.state == SHAKING && b instanceof Mob m) m.getNavigation().stop();
            if (now % 5 == 0) bars(b, s);
            sync(b, s, now % 40 == 0);
        }

        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent e) {
            if (e.getEntity() instanceof LivingEntity b && !e.getLevel().isClientSide()) drop(b);
            if (e.getLevel().isClientSide()) CLIENT.remove(e.getEntity().getId());
        }

        @SubscribeEvent
        public static void died(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
            if (!e.getEntity().level().isClientSide) drop(e.getEntity());
        }
    }
}
