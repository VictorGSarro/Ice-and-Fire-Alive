package dev.iafvivo;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Climbing a boss, as in Dragon's Dogma: grab it (G close to it), crawl over its body (W A S D), strike where you
 * are (attack button: a weak point under you hurts it far more), hold on tight while it shakes (SHIFT) or be thrown
 * off, leap off (SPACE). Your grip runs out the longer you hang on. Thrown or leaping off you roll as you land and
 * the fall hurts much less. The climber's own game moves them over the body (it knows where the boss is drawn);
 * the server keeps the record, checks it and decides grip, shakes and blows.
 */
public final class Climb {
    private Climb() {}

    static final class C {
        final LivingEntity boss;
        float az, el;
        boolean holding;
        long still;                        // the last tick it moved (for the clip: crawling or hanging)
        String clip = "";
        C(LivingEntity b, float az, float el) { boss = b; this.az = az; this.el = el; }
    }
    private static final Map<Player, C> ON = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<UUID, Float> GRIP = new HashMap<>();
    private static final Map<Player, Long> ROLL = Collections.synchronizedMap(new WeakHashMap<>());

    /** the boss this player is climbing (server), or null */
    public static LivingEntity on(Player p) { C c = ON.get(p); return c == null ? null : c.boss; }
    public static float[] spot(Player p) { C c = ON.get(p); return c == null ? null : new float[]{c.az, c.el}; }
    public static int count(LivingEntity b) {
        int n = 0;
        synchronized (ON) { for (C c : ON.values()) if (c.boss == b) n++; }
        return n;
    }
    static float grip(Player p) { return GRIP.getOrDefault(p.getUUID(), (float) Num.escalada_folego); }

    public static final int LEAP = 0, STRIKE = 1;
    public static final int F_THROWN = 1, F_LEAPT = 2;

    // ------------------------------------------------------------------------------------------- network
    /** climber -> server: grab that boss */
    public record Grab(int boss) implements CustomPacketPayload {
        public static final Type<Grab> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_grab"));
        public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Grab::boss, Grab::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** climber -> server, each tick: where on the body (degrees) and whether SHIFT is held */
    public record Move(float az, float el, boolean holding) implements CustomPacketPayload {
        public static final Type<Move> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_move"));
        public static final StreamCodec<ByteBuf, Move> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Move::az, ByteBufCodecs.FLOAT, Move::el, ByteBufCodecs.BOOL, Move::holding, Move::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** climber -> server: leap off, strike */
    public record Act(int act) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_act"));
        public static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::act, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** server -> climber: the boss it is on (-1: off), where, its grip, why it let go and how it flies off */
    public record State(int boss, float az, float el, float grip, int flags, float vx, float vy, float vz) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_state"));
        public static final StreamCodec<ByteBuf, State> CODEC = new StreamCodec<>() {
            @Override public State decode(ByteBuf b) { return new State(ByteBufCodecs.VAR_INT.decode(b), b.readFloat(), b.readFloat(), b.readFloat(), ByteBufCodecs.VAR_INT.decode(b), b.readFloat(), b.readFloat(), b.readFloat()); }
            @Override public void encode(ByteBuf b, State s) { ByteBufCodecs.VAR_INT.encode(b, s.boss); b.writeFloat(s.az); b.writeFloat(s.el); b.writeFloat(s.grip); ByteBufCodecs.VAR_INT.encode(b, s.flags); b.writeFloat(s.vx); b.writeFloat(s.vy); b.writeFloat(s.vz); }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** server -> everyone watching: a player's animation (loop: kept until the next; target: the boss it faces) */
    public record Anim(int player, String clip, boolean loop, int target) implements CustomPacketPayload {
        public static final Type<Anim> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "player_anim"));
        public static final StreamCodec<ByteBuf, Anim> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Anim::player, ByteBufCodecs.STRING_UTF8, Anim::clip,
                ByteBufCodecs.BOOL, Anim::loop, ByteBufCodecs.VAR_INT, Anim::target, Anim::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            var r = e.registrar("1");
            r.playToServer(Grab.TYPE, Grab.CODEC, (p, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer sp) Safe.run("Climb.grab", () -> grab(sp, p.boss())); }));
            r.playToServer(Move.TYPE, Move.CODEC, (p, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer sp) move(sp, p); }));
            r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer sp) Safe.run("Climb.act", () -> act(sp, p.act())); }));
            r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.ClimbClient.state(p)));
            r.playToClient(Anim.TYPE, Anim.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.PlayerPose.take(p)));
        }
    }

    /** a player's animation for everyone who sees them */
    public static void anim(ServerPlayer p, String clip, boolean loop, int target) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new Anim(p.getId(), clip, loop, target));
    }

    static void tell(ServerPlayer p, C c, int flags, Vec3 v) {
        PacketDistributor.sendToPlayer(p, new State(c == null ? -1 : c.boss.getId(), c == null ? 0 : c.az, c == null ? 0 : c.el, grip(p), flags,
                (float) v.x, (float) v.y, (float) v.z));
    }

    // ------------------------------------------------------------------------------------------- grab, move, strike, let go
    static void grab(ServerPlayer p, int id) {
        if (ON.containsKey(p) || p.isSpectator() || p.isPassenger() || p.isSleeping()) return;
        Entity e = p.level().getEntity(id);
        if (!(e instanceof LivingEntity b) || !b.isAlive()) return;
        Boss.Profile pr = Boss.profile(b);
        if (pr == null || !pr.climbable() || b.hasPassenger(p)) return;
        Vec3 mid = p.position().add(0, p.getBbHeight() * 0.5, 0);
        float[] s = Boss.spot(b, mid);
        double gap = mid.distanceTo(Boss.surface(b, s[0], s[1], 0, 1f));
        boolean inside = mid.distanceTo(Boss.center(b, 1f)) < Boss.center(b, 1f).distanceTo(Boss.surface(b, s[0], s[1], 0, 1f));
        if (!inside && gap > Num.escalada_alcance + 0.5) return;
        if (grip(p) < Num.escalada_folego * 0.15) { p.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.climb.tired"), true); return; }
        C c = new C(b, s[0], Mth.clamp(s[1], -70f, 84f));
        c.still = p.level().getGameTime();
        ON.put(p, c);
        p.fallDistance = 0;
        ROLL.remove(p);
        p.level().playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.2f, 0.7f);
        tell(p, c, 0, Vec3.ZERO);
        clip(p, c, "jogador_escalar");
    }

    static void clip(ServerPlayer p, C c, String name) {
        if (name.equals(c.clip)) return;
        c.clip = name;
        anim(p, name, true, c.boss.getId());
    }

    static void move(ServerPlayer p, Move m) {
        C c = ON.get(p);
        if (c == null || !Float.isFinite(m.az()) || !Float.isFinite(m.el())) return;
        // no faster than climbing can go (a few ticks of slack for the network)
        double step = Math.toDegrees(Num.escalada_velocidade / 20.0 * 4 / Math.max(0.5, Math.min(Boss.radiusH(c.boss), Boss.radiusV(c.boss))));
        float da = Mth.wrapDegrees(m.az() - c.az), de = m.el() - c.el;
        if (Math.abs(da) > 0.01f || Math.abs(de) > 0.01f) c.still = p.level().getGameTime();
        c.az = Mth.wrapDegrees(c.az + (float) Mth.clamp(da, -step * Math.max(1, 1 / Math.max(0.15, Math.cos(Math.toRadians(c.el)))), step * Math.max(1, 1 / Math.max(0.15, Math.cos(Math.toRadians(c.el))))));
        c.el = Mth.clamp(c.el + (float) Mth.clamp(de, -step, step), -70f, 86f);
        c.holding = m.holding();
    }

    static void act(ServerPlayer p, int a) {
        C c = ON.get(p);
        if (c == null) return;
        if (a == LEAP) { let(p, c, F_LEAPT); return; }
        if (a == STRIKE) {
            float g = grip(p);
            if (g < Num.escalada_gasto_golpe || p.getAttackStrengthScale(0.5f) < 0.8f || c.holding) return;
            GRIP.put(p.getUUID(), g - (float) Num.escalada_gasto_golpe);
            p.swing(InteractionHand.MAIN_HAND, true);
            p.attack(c.boss);
            anim(p, "jogador_golpe", false, c.boss.getId());
            if (p.level() instanceof ServerLevel sl) {
                Vec3 at = Boss.surface(c.boss, c.az, c.el, 0.1, 1f);
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 4, 0.15, 0.15, 0.15, 0.1);
                sl.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.3f, 0.8f);
            }
        }
    }

    /** off the boss: leaping (SPACE), thrown by a shake, out of grip, or the boss gone */
    static void let(ServerPlayer p, C c, int flags) {
        ON.remove(p);
        p.fallDistance = 0;
        Vec3 v = Vec3.ZERO;
        if (c.boss.isAlive() && c.boss.level() == p.level()) {
            Vec3 out = p.position().add(0, 0.9, 0).subtract(Boss.center(c.boss, 1f));
            out = new Vec3(out.x, 0, out.z);
            out = out.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()).scale(-1) : out.normalize();
            v = (flags & F_LEAPT) != 0 ? out.scale(0.55).add(0, 0.55, 0) : (flags & F_THROWN) != 0 ? out.scale(0.9).add(0, 0.35, 0) : out.scale(0.25);
            v = v.add(c.boss.getDeltaMovement().scale(0.5));
        }
        ROLL.put(p, p.level().getGameTime() + 200);
        tell(p, null, flags, v);
        anim(p, (flags & F_LEAPT) != 0 ? "jogador_pular" : "jogador_cair", (flags & F_LEAPT) == 0, -1);
        if ((flags & F_THROWN) != 0) p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    // ------------------------------------------------------------------------------------------- each tick
    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(PlayerTickEvent.Post e) { if (e.getEntity() instanceof ServerPlayer p) Safe.run("Climb.tick", () -> tick$(p)); }
        static void tick$(ServerPlayer p) {
            C c = ON.get(p);
            float g = grip(p);
            if (c == null) {
                // the grip comes back on firm ground
                if (g < Num.escalada_folego && (p.onGround() || p.isInWater())) GRIP.put(p.getUUID(), (float) Math.min(Num.escalada_folego, g + Num.escalada_recupera / 20.0));
                return;
            }
            LivingEntity b = c.boss;
            if (!b.isAlive() || b.level() != p.level() || Boss.profile(b) == null || !p.isAlive() || p.isPassenger() || p.isSpectator()) { let(p, c, 0); return; }
            Vec3 where = Boss.surface(b, c.az, c.el, 0.45, 1f);
            if (p.position().add(0, 0.9, 0).distanceTo(where) > 6 + b.getBbWidth()) { let(p, c, 0); return; }
            boolean shaking = Boss.shaking(b);
            if (shaking && !c.holding) { let(p, c, F_THROWN); return; }
            double use = (shaking ? Num.escalada_gasto_segurar : Num.escalada_gasto) / 20.0;
            g = (float) Math.max(0, g - use);
            GRIP.put(p.getUUID(), g);
            if (g <= 0) { let(p, c, 0); p.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.climb.slipped"), true); return; }
            p.fallDistance = 0;
            ((dev.iafvivo.mixin.FloatingAccess) p.connection).iafvivo$setFloating(0);    // hanging on a monster is not flying
            long now = p.level().getGameTime();
            clip(p, c, shaking || c.holding ? "jogador_segurar" : now - c.still < 6 ? "jogador_escalar_mover" : "jogador_escalar");
            if (now % 4 == 0) tell(p, c, 0, Vec3.ZERO);
        }

        /** coming down off a boss: roll as you land, the fall hurts much less */
        @SubscribeEvent
        public static void fall(LivingFallEvent e) {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            Long until = ROLL.remove(p);
            if (until == null || p.level().getGameTime() > until) { if (until != null) anim(p, "", true, -1); return; }
            e.setDamageMultiplier(e.getDamageMultiplier() * (float) Num.escalada_rolar_dano);
            if (e.getDistance() > 1.5f) {
                anim(p, "jogador_rolar", false, -1);
                p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_SMALL_FALL, SoundSource.PLAYERS, 1.2f, 0.8f);
            }
            anim(p, "", true, -1);
        }

        @SubscribeEvent
        public static void out(PlayerEvent.PlayerLoggedOutEvent e) {
            ON.remove(e.getEntity());
        }

        @SubscribeEvent
        public static void changed(PlayerEvent.PlayerChangedDimensionEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) { C c = ON.get(p); if (c != null) let(p, c, 0); }
        }
    }
}
