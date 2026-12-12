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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Big monsters fought as bosses, the Dragon's Dogma way. Every boss shares the same states:
 * NORMAL; STAGGERED (a hard blow: it reels, rooted to the spot; or a knee gave way: it limps in place until a strong
 * blow brings it down, or it fights again); DOWNED (its stagger bar filled: it goes down and does not move at all);
 * SHAKING (someone is on it and nothing else holds its attention: it stops and shakes them off).
 * Below a share of its life it is ENRAGED. Two bars at the top of the screen: its life (name and level) and its stagger.
 * Where a blow lands is read on its body, part by part (Body): the cyclops's eye is its weak point, its knees bleed
 * and give way, the rest of its hide mostly shakes it; anything weaker than iron barely gets through (but the eye).
 */
public final class Boss {
    private Boss() {}

    public static final int NORMAL = 0, STAGGERED = 1, DOWNED = 2, SHAKING = 3;

    /** what kind of boss: whether it can be climbed */
    public record Profile(String id, boolean climbable, boolean boss) {}
    public static final Profile CYCLOPS = new Profile("ciclope", true, true);
    public static final Profile DRAGON = new Profile("dragao", true, true);
    /** a dragon too young to be a boss but big enough to climb: no bars, no stagger, it only minds being hurt */
    public static final Profile DRAGON_CLIMB = new Profile("dragao", true, false);

    /** the profile of a boss (null: not a boss) */
    public static Profile profile(Entity e) {
        if (!Num.chefes_ligado || !(e instanceof LivingEntity)) return null;
        if (e instanceof EntityCyclops) return CYCLOPS;
        if (e instanceof EntityDragonBase d && !d.isModelDead()) {
            if (d.getDragonStage() >= Num.chefe_dragao_estagio) return DRAGON;
            if (d.getDragonStage() >= Num.escalada_dragao_estagio) return DRAGON_CLIMB;
        }
        return null;
    }

    /** its level, shown on its bar */
    public static int level(LivingEntity b) {
        if (b instanceof EntityDragonBase d) return d.getDragonStage();
        return Math.max(1, 1 + Math.round((b.getMaxHealth() - 100f) / 25f));
    }

    // ------------------------------------------------------------------------------------------- where it was hit
    /** a part of the body: what a blow there does to its life and to its stagger; fragile = the hide doesn't matter */
    public record Zone(String name, float damage, float stagger, boolean fragile, int knee) {}
    static final Zone EYE = new Zone("olho", 1f, 2.0f, true, -1);

    static Zone zone(LivingEntity b, Body.Spot s) {
        if (s == null) return null;
        String p = s.part();
        if (b instanceof EntityCyclops) {
            if (p.startsWith("Eye")) return new Zone("olho", (float) Num.ciclope_olho_mult, 2.0f, true, -1);
            for (int k = 0; k < 2; k++) {
                String leg = k == 0 ? "rightleg" : "leftleg";
                if (!p.equals(leg) && !p.equals(leg + "2")) continue;
                Vec3 knee = Body.joint(b, leg + "2", 1f);
                RigR r = rig();
                double rad = r != null ? 9.0 / 16.0 * Body.scale(b, r.d) : 1.0;
                if (knee != null && knee.distanceTo(s.at()) <= rad) return new Zone("joelho", 0f, 1.2f, false, k);
            }
            float body = (float) Num.ciclope_corpo_vida;
            if (p.equals("Head") || p.equals("Jaw") || p.startsWith("Horn") || p.endsWith("ear") || p.contains("Teeth"))
                return new Zone("cabeca", body * 2f, (float) Num.ciclope_corpo_atordoa * 1.3f, false, -1);
            return new Zone("couro", body, (float) Num.ciclope_corpo_atordoa, false, -1);
        }
        switch (p) {
            case "cabeca": return new Zone("cabeca", 2.0f, 2.5f, true, -1);
            case "peito": {
                // the heart: under its chest, at the front
                if (s.l()[1] < -0.2f && s.l()[2] > 0.2f) return new Zone("coracao", 2.5f, 3.0f, true, -1);
                return new Zone("peito", 1f, 1f, false, -1);
            }
            case "peito_exato": {
                // its own model: the heart is low on the chest (model y points down), at the front (model -z)
                if (s.l()[1] > 0.2f && s.l()[2] < 0.1f) return new Zone("coracao", 2.5f, 3.0f, true, -1);
                return new Zone("peito", 1f, 1f, false, -1);
            }
            case "perna": return new Zone("perna", 1f, 2.0f, false, -1);
            case "asa": return new Zone("asa", 0.9f, 1.5f, false, -1);
            case "cauda": return new Zone("cauda", 1f, 1.2f, false, -1);
            default: return new Zone(p, 1f, 1f, false, -1);
        }
    }
    private record RigR(Body.RigData d) {}
    private static RigR rig() { Body.RigData d = Body.RigData.get("ciclope"); return d == null ? null : new RigR(d); }

    // ------------------------------------------------------------------------------------------- state
    static final ThreadLocal<Boolean> BLINDING = ThreadLocal.withInitial(() -> false);

    static final class State {
        int state = NORMAL;
        long until, lastHit, nextShake = -1, climbedSince = -1, since;
        float stagger;                 // 0..1
        float eye;                     // damage taken in the eye (the cyclops goes blind past a point)
        int fall;                      // the cyclops' fall: 0 on its back, 1 sitting, 2 face down
        boolean enraged, weak;         // weak: a knee gave way (limping, a strong blow brings it down)
        final float[] knee = {0f, 0f}; // how hurt each knee is (0..1; 1 = it gives way)
        long kneeHit;                  // when a knee was last hurt
        long eyeRage;                  // until when a hurt eye keeps it in a fury
        Vec3 pin; float pinYaw;        // rooted to the spot
        float irk; UUID irkBy; boolean growled;   // a dragon: how much the one on it has hurt it lately, and who
        long knockOk = -1;             // a blow from something its size: it may be pushed
        final Map<UUID, Long> fought = new HashMap<>();
        ServerBossEvent life, daze;
        int synced = -1; float syncedStagger = -1, syncedKnee = -1; boolean syncedRage, syncedWeak;
    }
    private static final Map<LivingEntity, State> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    /** of those who hurt it lately, the one farthest off (within r): who it goes after when nobody is at its feet */
    public static LivingEntity farthestFoe(LivingEntity b, double r) {
        State s = STATES.get(b);
        if (s == null || !(b.level() instanceof ServerLevel sl)) return null;
        long now = b.level().getGameTime();
        LivingEntity best = null; double bd = -1;
        for (ServerPlayer p : sl.players()) {
            Long t = s.fought.get(p.getUUID());
            if (t == null || now - t > 300 || !p.isAlive() || p.isCreative() || p.isSpectator() || Climb.on(p) == b) continue;
            double d = p.distanceToSqr(b);
            if (d <= r * r && d > bd) { bd = d; best = p; }
        }
        return best;
    }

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
    /** both sides: below a share of its life, it is furious */
    public static boolean enraged(LivingEntity b) {
        if (b.level().isClientSide) { ClientView v = CLIENT.get(b.getId()); return v != null && v.rage(); }
        State s = STATES.get(b);
        return s != null && s.enraged;
    }
    /** both sides: how the cyclops went down (0 on its back, 1 sitting, 2 face down) */
    public static int fall(LivingEntity b) {
        if (b.level().isClientSide) { ClientView v = CLIENT.get(b.getId()); return v == null ? 0 : v.fall(); }
        State s = STATES.get(b);
        return s == null ? 0 : s.fall;
    }
    static final String[] FALLS = {"costas", "sentado", "brucos"};
    static float clipLen(String name, float or) { var a = dev.iafvivo.client.Anim.get(name); return a != null ? a.length : or; }

    public static boolean shaking(LivingEntity b) { return stateOf(b) == SHAKING; }
    public static boolean down(LivingEntity b) { int s = stateOf(b); return s == DOWNED || s == STAGGERED; }

    static void set(LivingEntity b, State s, int st, long until) {
        s.state = st; s.until = until; s.since = b.level().getGameTime();
    }

    /** fill the stagger bar; a hard blow makes it reel, a full bar brings it down */
    static void stagger(LivingEntity b, State s, float amount) {
        if (s.state == DOWNED) return;
        float max = (float) Math.max(1.0, b.getMaxHealth() * Num.chefe_atordoar_fracao);
        float add = amount / max * (b instanceof EntityCyclops ? (float) Num.ciclope_atordoar_mult : 1f);
        s.stagger = Math.min(1f, s.stagger + add);
        long now = b.level().getGameTime();
        s.lastHit = now;
        if (s.stagger >= 1f) { down(b, s); return; }
        if (add >= Num.chefe_cambalear_golpe && s.state != STAGGERED) {
            set(b, s, STAGGERED, now + (b instanceof EntityCyclops ? Math.round(clipLen("ciclope_cambalear", 1.2f) * 20) : 24));
            stopActing(b);
            if (b instanceof EntityDragonBase d) Acts.lock(d, 1.2f);
            b.level().playSound(null, b.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.6f, 0.6f);
        }
    }

    /** a knee gives way: it limps in place, half stunned, until a strong blow brings it down or it gets over it */
    static void kneeGives(LivingEntity b, State s, int k) {
        long now = b.level().getGameTime();
        s.weak = true;
        set(b, s, STAGGERED, now + Math.round(Num.ciclope_joelho_tempo * 20));
        stopActing(b);
        b.level().playSound(null, b.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 2f, 0.5f);
        b.level().playSound(null, b.blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 2.5f, 0.5f);
    }

    /** the bar is full (or a strong blow on a failing knee): it goes down (a flying dragon falls out of the sky) */
    static void down(LivingEntity b, State s) { down(b, s, false); }
    static void down(LivingEntity b, State s, boolean knee) {
        long now = b.level().getGameTime();
        // the cyclops: a failed knee pitches it forward, on its face; otherwise on its back or on its backside
        s.fall = knee ? 2 : b.getRandom().nextFloat() < 0.55f ? 0 : 1;
        float hold = (float) Num.chefe_caido_tempo;
        s.stagger = 1f;
        s.weak = false;
        float len = hold + 2.6f;                                      // falling, lying there, getting up
        if (b instanceof EntityCyclops) len = hold + clipLen("ciclope_cair_" + FALLS[s.fall], 1.6f) + clipLen("ciclope_levantar_" + FALLS[s.fall], 2f);
        if (b instanceof EntityDragonBase d) {
            if (d.isFlying() || d.isHovering()) { Grapple.knockDown(d); len += 3f; }
            else Acts.play(d, Acts.FALL, hold, 0);
            len = Math.max(len, Acts.length(Acts.FALL, hold));
        }
        set(b, s, DOWNED, now + Math.round(len * 20));
        stopActing(b);
        b.level().playSound(null, b.blockPosition(), SoundEvents.GENERIC_BIG_FALL, SoundSource.HOSTILE, 3f, 0.5f);
        b.level().playSound(null, b.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.8f, 0.4f);
    }

    /** no attack carries on while it reels, limps or lies there */
    static void stopActing(LivingEntity b) {
        if (b instanceof Mob m) m.getNavigation().stop();
        if (b instanceof EntityCyclops c) { c.setAnimation(dev.vladeezyy.rampart.animation.IAnimatedEntity.NO_ANIMATION); Brute.cancel(c); }
    }

    /** the server's idea of the clip its state plays (the same timing as the client's), for where its body is */
    static Object[] stateClip(LivingEntity b) {
        State s = STATES.get(b);
        if (s == null || s.state == NORMAL) return null;
        long now = b.level().getGameTime();
        float rem = (s.until - now) / 20f, el = (now - s.since) / 20f;
        if (s.state == DOWNED) {
            float total = (s.until - s.since) / 20f;
            String v = FALLS[Math.max(0, Math.min(2, s.fall))];
            var up = dev.iafvivo.client.Anim.get("ciclope_levantar_" + v); var fall = dev.iafvivo.client.Anim.get("ciclope_cair_" + v);
            float upLen = up != null ? up.length : 1.6f;
            if (rem <= upLen && up != null) return new Object[]{"ciclope_levantar_" + v, upLen - rem};
            if (fall != null && total - rem < fall.length) return new Object[]{"ciclope_cair_" + v, total - rem};
            return new Object[]{"ciclope_caido_" + v, total - rem};
        }
        if (s.state == STAGGERED) return new Object[]{s.weak ? "ciclope_cambaleando" : "ciclope_cambalear", el};
        if (s.state == SHAKING) return new Object[]{"ciclope_sacudir", el};
        return null;
    }

    static final ResourceLocation RAGE = ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "boss_rage");

    // ------------------------------------------------------------------------------------------- network
    /** server -> watchers: state, stagger bar (0..1), enraged, ticks left, each knee's hurt (0..1), limping */
    public record Sync(int boss, int state, float stagger, boolean rage, int left, float kneeR, float kneeL, boolean weak, int fall) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "boss"));
        public static final StreamCodec<ByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(ByteBuf b) { return new Sync(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), b.readFloat(), b.readBoolean(), ByteBufCodecs.VAR_INT.decode(b), b.readFloat(), b.readFloat(), b.readBoolean(), ByteBufCodecs.VAR_INT.decode(b)); }
            @Override public void encode(ByteBuf b, Sync s) { ByteBufCodecs.VAR_INT.encode(b, s.boss); ByteBufCodecs.VAR_INT.encode(b, s.state); b.writeFloat(s.stagger); b.writeBoolean(s.rage); ByteBufCodecs.VAR_INT.encode(b, s.left); b.writeFloat(s.kneeR); b.writeFloat(s.kneeL); b.writeBoolean(s.weak); ByteBufCodecs.VAR_INT.encode(b, s.fall); }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** client: what the server last said about each boss */
    public record ClientView(int state, float stagger, boolean rage, long at, int left, float kneeR, float kneeL, boolean weak, int fall) {}
    public static final Map<Integer, ClientView> CLIENT = new java.util.concurrent.ConcurrentHashMap<>();

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Sync.TYPE, Sync.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                var lvl = ctx.player().level();
                CLIENT.put(p.boss(), new ClientView(p.state(), p.stagger(), p.rage(), lvl.getGameTime(), p.left(), p.kneeR(), p.kneeL(), p.weak(), p.fall()));
            }));
        }
    }

    static void sync(LivingEntity b, State s, boolean force) {
        float kn = s.knee[0] + s.knee[1] * 7f;
        if (!force && s.synced == s.state && Math.abs(s.syncedStagger - s.stagger) < 0.02f && s.syncedRage == s.enraged
                && Math.abs(s.syncedKnee - kn) < 0.01f && s.syncedWeak == s.weak) return;
        s.synced = s.state; s.syncedStagger = s.stagger; s.syncedRage = s.enraged; s.syncedKnee = kn; s.syncedWeak = s.weak;
        int left = (int) Math.max(0, s.until - b.level().getGameTime());
        PacketDistributor.sendToPlayersTrackingEntity(b, new Sync(b.getId(), s.state, s.stagger, s.enraged, left, s.knee[0], s.knee[1], s.weak, s.fall));
    }

    // ------------------------------------------------------------------------------------------- the bars
    static void bars(LivingEntity b, State s) {
        if (!(b.level() instanceof ServerLevel sl)) return;
        long now = b.level().getGameTime();
        Component name = Component.empty().append(b.getDisplayName()).append(Component.literal("  Nv. " + level(b)));
        if (s.life == null) {
            s.life = new ServerBossEvent(name, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
            s.daze = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_6);
        }
        s.life.setName(name);
        s.life.setProgress(Mth.clamp(b.getHealth() / b.getMaxHealth(), 0f, 1f));
        s.life.setColor(s.enraged ? BossEvent.BossBarColor.PINK : BossEvent.BossBarColor.RED);
        boolean downed = s.state == DOWNED;
        s.daze.setColor(downed ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.YELLOW);
        s.daze.setProgress(downed ? Mth.clamp((s.until - now) / (float) Math.max(1, s.until - s.since), 0f, 1f) : s.stagger);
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

    /** something its own size: a cyclops, another boss, a dragon (only they can push it about) */
    static boolean heavy(Entity e) {
        return e instanceof EntityCyclops || e instanceof EntityDragonBase || profile(e) != null;
    }

    /** the attacker's weapon: how hard the hand hits, or the arrow */
    static float weapon(LivingIncomingDamageEvent e) {
        Entity att = e.getSource().getEntity(), direct = e.getSource().getDirectEntity();
        if (att instanceof LivingEntity l && (direct == null || direct == att)) {
            var a = l.getAttribute(Attributes.ATTACK_DAMAGE);
            return a != null ? (float) a.getValue() : e.getAmount();
        }
        return e.getAmount();
    }

    // ------------------------------------------------------------------------------------------- events
    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void hurt(LivingIncomingDamageEvent e) { Safe.run("Boss.hurt", () -> hurt$(e)); }
        static void hurt$(LivingIncomingDamageEvent e) {
            LivingEntity v = e.getEntity();
            if (v.level().isClientSide || BLINDING.get()) return;
            Entity att = e.getSource().getEntity();
            // the boss hits someone: the cyclops only with its own blows (its hand touching you); none while it
            // reels or lies there; harder when enraged
            if (att instanceof LivingEntity ab && att != v && profile(att) != null) {
                if (ab instanceof EntityCyclops && !Brute.dealing()) { e.setCanceled(true); return; }
                State s = STATES.get(ab);
                if (s != null && (s.state == DOWNED || s.state == STAGGERED) && !(ab instanceof EntityCyclops && Brute.dealing())) { e.setCanceled(true); return; }
                if (s != null && s.enraged) e.setAmount(e.getAmount() * (float) Num.chefe_furia_dano);
            }
            if (profile(v) == null || !v.isAlive() || att == null || att == v) return;
            if (v instanceof OwnableEntity o && o.getOwner() == att) return;          // its owner playing with it
            if (v instanceof EntityDragonBase dv && att instanceof Player hp && Climb.on(hp) == v) {
                // hurt by the one on it: it minds, more the more it hurts (a young one sooner, an old one later)
                State si = state(v);
                float age = (float) (1 + Tune.of(dv, "dragao_irritacao_idade", Num.dragao_irritacao_idade) * (3 - dv.getDragonStage()));
                si.irk = Math.min(1.2f, si.irk + age * (float) (Tune.of(dv, "dragao_irritacao_golpe", Num.dragao_irritacao_golpe) + e.getAmount() / Math.max(1f, v.getMaxHealth()) * Tune.of(dv, "dragao_irritacao_dano", Num.dragao_irritacao_dano)));
                si.irkBy = hp.getUUID();
            }
            if (!profile(v).boss()) return;
            State s = state(v);
            long now = v.level().getGameTime();
            if (heavy(att)) s.knockOk = now;
            float raw = e.getAmount(), dmg = raw, stg = 1f;
            boolean aimed = att instanceof Player || e.getSource().getDirectEntity() instanceof Projectile;
            Body.Spot at = aimed ? Body.hit(v, e.getSource()) : null;
            Zone z = zone(v, at);
            if (att instanceof Player p) s.fought.put(p.getUUID(), now);
            if (v instanceof EntityCyclops && !heavy(att)) {
                // its hide: anything weaker than iron barely gets through, but the eye
                boolean soft = weapon(e) < Num.ciclope_couro_minimo && (z == null || !z.fragile());
                if (soft) {
                    dmg *= (float) Num.ciclope_couro_fraco; stg = 0.3f;
                    v.level().playSound(null, v.getX(), v.getY() + 1, v.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1f, 0.6f);
                }
                if (z != null && z.knee() >= 0) {
                    // the knee takes it, and only the knee: it bleeds until it gives way
                    float kneeHp = (float) Math.max(1.0, v.getMaxHealth() * Num.ciclope_joelho_resistencia);
                    s.kneeHit = now;
                    s.knee[z.knee()] = Math.min(1f, s.knee[z.knee()] + (soft ? raw * (float) Num.ciclope_couro_fraco : raw) / kneeHp);
                    e.setAmount(0.01f);
                    if (v.level() instanceof ServerLevel sl)
                        sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState()),
                                at.at().x, at.at().y, at.at().z, 12, 0.2, 0.2, 0.2, 0.1);
                    if (s.state == STAGGERED && s.weak && raw >= Num.ciclope_golpe_forte && !soft) { down(v, s, true); sync(v, s, true); return; }
                    if (s.knee[z.knee()] >= 1f && !s.weak && s.state != DOWNED) { kneeGives(v, s, z.knee()); sync(v, s, true); return; }
                    stagger(v, s, raw * z.stagger() * (soft ? 0.3f : 1f));
                    sync(v, s, false);
                    return;
                }
            }
            if (z != null && v instanceof EntityCyclops c0 && z.name().equals("olho") && raw >= Num.ciclope_golpe_forte && s.state == NORMAL)
                Brute.eyeRub(c0);                                        // a hard blow in the eye: it rubs it, blinking
            if (z != null && v instanceof EntityCyclops && z.name().equals("olho")) s.eyeRage = now + Math.round(Num.ciclope_olho_furia * 20);   // a hurt eye: fury
            if (z != null && v instanceof EntityCyclops c && z.name().equals("olho") && !c.isBlinded()) {
                // enough in the eye and it goes blind (Ice and Fire's own blinding: it gropes about, sees little)
                s.eye += raw;
                if (s.eye >= Num.ciclope_olho_cegar) {
                    BLINDING.set(true);
                    try { c.onHitEye(e.getSource(), 0f); } catch (Throwable ignored) {} finally { BLINDING.set(false); }
                }
            }
            if (z != null) {
                dmg *= z.damage(); stg *= z.stagger();
                if (z.fragile() && v.level() instanceof ServerLevel sl && at != null) {        // a weak point: you feel it
                    sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, at.at().x, at.at().y, at.at().z, 10, 0.2, 0.2, 0.2, 0.3);
                    sl.playSound(null, at.at().x, at.at().y, at.at().z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2f, 0.7f);
                }
            }
            if (s.state == DOWNED) dmg *= (float) Num.chefe_caido_dano;
            if (att instanceof Player cl && Climb.on(cl) == v) dmg *= (float) Num.escalada_dano;
            e.setAmount(dmg);
            // limping on a failed knee: a strong blow brings it down
            if (s.state == STAGGERED && s.weak && raw >= Num.ciclope_golpe_forte && stg >= 0.5f) { down(v, s, true); sync(v, s, true); return; }
            stagger(v, s, raw * stg);
            sync(v, s, false);
        }

        /** only something its own size pushes it about */
        @SubscribeEvent
        public static void knock(LivingKnockBackEvent e) {
            LivingEntity v = e.getEntity();
            if (v.level().isClientSide || profile(v) == null) return;
            State s = STATES.get(v);
            boolean down = s != null && s.state != NORMAL;
            if (down || !(v instanceof EntityCyclops) || s == null || s.knockOk != v.level().getGameTime()) {
                if (v instanceof EntityCyclops || down) e.setCanceled(true);
            }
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
            // its knees mend when left alone a while (a failed one only once it is back on its feet)
            if (b instanceof EntityCyclops && now - s.kneeHit > 100)
                for (int k = 0; k < 2; k++) if (s.knee[k] < 1f) s.knee[k] = Math.max(0f, s.knee[k] - (float) Num.ciclope_joelho_cura / 20f);
            // states run out
            if (s.state != NORMAL && now >= s.until) {
                if (s.state == DOWNED) s.stagger = 0f;
                if (s.state == DOWNED || s.state == STAGGERED && s.weak) {
                    // back on its feet: the knee holds again, if not as well as before
                    for (int k = 0; k < 2; k++) if (s.knee[k] >= 1f) s.knee[k] = 0.5f;
                    s.weak = false;
                }
                s.state = NORMAL;
            }
            // reeling, limping, lying there, shaking: rooted to the spot, not moving at all
            boolean rooted = s.state != NORMAL;
            if (rooted) {
                if (b instanceof Mob m) { m.getNavigation().stop(); m.setZza(0); m.setXxa(0); m.setJumping(false); m.setTarget(m.getTarget()); }
                if (b.onGround() || s.state == SHAKING && !(b instanceof EntityDragonBase d && (d.isFlying() || d.isHovering()))) {
                    if (s.pin == null) { s.pin = b.position(); s.pinYaw = b.yBodyRot; }
                    Vec3 v = b.getDeltaMovement();
                    b.setDeltaMovement(0, Math.min(0, v.y), 0);
                    b.setPos(s.pin.x, b.getY(), s.pin.z);
                    b.setYRot(s.pinYaw); b.yBodyRot = s.pinYaw; b.yRotO = s.pinYaw; b.yBodyRotO = s.pinYaw;
                }
            } else s.pin = null;
            // enraged below a share of its life
            boolean rage = pr.boss() && b.isAlive() && (b.getHealth() < b.getMaxHealth() * Num.chefe_furia_vida || now < s.eyeRage);
            if (rage != s.enraged) {
                s.enraged = rage;
                var speed = b.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed != null) {
                    if (rage) speed.addOrUpdateTransientModifier(new AttributeModifier(RAGE, Num.chefe_furia_velocidade, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
                    else speed.removeModifier(RAGE);
                }
                if (rage) {
                    if (b instanceof EntityCyclops c && s.state == NORMAL && Brute.idle(c)) c.setAnimation(EntityCyclops.ANIMATION_ROAR);
                    else if (b instanceof EntityDragonBase d && s.state == NORMAL) Acts.play(d, Acts.ROAR_CHALLENGE, 0, 200);
                    b.level().playSound(null, b.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.5f, 0.6f);
                }
            }
            // someone on it: if nothing else holds its attention, after a while it stops and shakes them off
            Set<Player> on = Climb.climbers(b);
            if (!on.isEmpty() && b instanceof EntityDragonBase dg) {
                // a dragon puts up with whoever is on it and goes about its life; hurt, it looks for them and growls,
                // then shifts uneasily (a short shake), and if it keeps being hurt it shakes them off for good
                s.irk = Math.max(0f, s.irk - (float) Tune.of(dg, "dragao_irritacao_passa", Num.dragao_irritacao_passa) / 20f);
                double olhar = Tune.of(dg, "dragao_irritacao_olhar", Num.dragao_irritacao_olhar), incomodo = Tune.of(dg, "dragao_irritacao_incomodo", Num.dragao_irritacao_incomodo);
                Player by = null;
                for (Player p : on) if (p.getUUID().equals(s.irkBy)) by = p;
                if (by == null && !on.isEmpty()) by = on.iterator().next();
                if (s.irk >= olhar && by != null) {
                    dg.getLookControl().setLookAt(by, 30f, 30f);
                    if (!s.growled) { s.growled = true; dg.playAmbientSound(); }
                } else if (s.irk < olhar * 0.5) s.growled = false;
                if (s.state == NORMAL && now >= s.nextShake && s.irk >= incomodo) {
                    boolean hard = s.irk >= 1f;
                    set(b, s, SHAKING, now + Math.round(Num.escalada_sacudir_tempo * 20 * (hard ? 1f : 0.35f)));
                    s.nextShake = s.until + (hard ? 40 : 60);
                    s.irk = hard ? 0.55f : s.irk - 0.1f;
                    Climb.shakeStarts(b);
                    b.level().playSound(null, b.blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, hard ? 2f : 1.2f, 0.6f);
                }
            } else if (!on.isEmpty()) {
                if (s.climbedSince < 0) { s.climbedSince = now; s.nextShake = now + Math.round(Num.escalada_sacudir_primeiro * 20); }
                LivingEntity tg = b instanceof Mob m ? m.getTarget() : null;
                boolean busy = tg != null && tg.isAlive() && !on.contains(tg);
                if (s.state == NORMAL && now >= s.nextShake && !busy && (!(b instanceof EntityCyclops c) || Brute.idle(c))) {
                    set(b, s, SHAKING, now + Math.round(Num.escalada_sacudir_tempo * 20));
                    s.nextShake = s.until + Math.round(Num.escalada_sacudir_intervalo * 20 * (1 + 0.5 * b.getRandom().nextFloat()));
                    stopActing(b);
                    Climb.shakeStarts(b);
                    b.level().playSound(null, b.blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 2f, 0.6f);
                } else if (busy && now >= s.nextShake) s.nextShake = now + 20;
            } else { s.climbedSince = -1; if (s.state == SHAKING) s.state = NORMAL; }
            if (now % 5 == 0 && pr.boss()) bars(b, s);
            sync(b, s, now % 40 == 0);
        }

        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent e) {
            if (e.getEntity() instanceof LivingEntity b && !e.getLevel().isClientSide()) drop(b);
            if (e.getLevel().isClientSide()) { CLIENT.remove(e.getEntity().getId()); Body.forget(e.getEntity().getId()); }
        }

        @SubscribeEvent
        public static void died(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
            if (!e.getEntity().level().isClientSide) drop(e.getEntity());
        }
    }
}
