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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Climbing a boss, as in Dragon's Dogma, part by part over its real body: you grab a part you can reach (G; nothing
 * higher than a few blocks above your feet, so no jumping onto a dragon's chest: its wings, feet and tail; on the
 * cyclops whatever part you reach), then crawl over the surface where you look (W A S D), from one part onto the next.
 * You strike where you are (attack button: a weak point under you hurts far more) and leap off (SPACE). When it shakes
 * you click fast until you win; until then your stamina (the wide bar above the hotbar) drains, and when it is gone
 * you are thrown. Stamina comes back slowly on the ground. Thrown or leaping off you roll as you land.
 * The climber's game moves them over the body as it is drawn; the server keeps the record and checks it.
 */
public final class Climb {
    private Climb() {}

    static final class C {
        final LivingEntity boss;
        int box; float[] l;
        long still, lastClick;
        float struggle; boolean won;
        String clip = "";
        C(LivingEntity b, int box, float[] l) { boss = b; this.box = box; this.l = l; }
    }
    private static final Map<Player, C> ON = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<UUID, Float> GRIP = new HashMap<>();
    private static final Map<Player, Long> ROLL = Collections.synchronizedMap(new WeakHashMap<>());

    /** the boss this player is climbing (server), or null */
    public static LivingEntity on(Player p) { C c = ON.get(p); return c == null ? null : c.boss; }
    /** where on the body this climber is (from the boxes given), or null */
    public static Body.Spot spot(Player p, List<Body.Box> bx) {
        C c = ON.get(p);
        if (c == null || c.box < 0 || c.box >= bx.size()) return null;
        Body.Box b = bx.get(c.box);
        return new Body.Spot(c.box, c.l.clone(), b.at(c.l), b.part);
    }
    public static Set<Player> climbers(LivingEntity b) {
        Set<Player> s = new HashSet<>();
        synchronized (ON) { for (var en : ON.entrySet()) if (en.getValue().boss == b) s.add(en.getKey()); }
        return s;
    }
    public static int count(LivingEntity b) { return climbers(b).size(); }
    /** it starts to shake: everyone on it has to win again */
    static void shakeStarts(LivingEntity b) {
        for (Player p : climbers(b)) {
            C c = ON.get(p);
            if (c == null) continue;
            c.struggle = 0; c.won = false;
            if (p instanceof ServerPlayer sp) tell(sp, c, 0, Vec3.ZERO);
        }
    }
    /** knocked off the boss (its sitting slam, a hard shake): thrown clear */
    public static void throwOff(Player p) { C c = ON.get(p); if (c != null && p instanceof ServerPlayer sp) let(sp, c, F_THROWN); }
    /** taken off the boss by its hand (it grabs whoever is on its head): no throw, the hand holds them */
    public static void pluck(Player p) { C c = ON.get(p); if (c != null && p instanceof ServerPlayer sp) let(sp, c, 0); }
    /** which part of the boss this climber holds on to (null when not on it) */
    public static String part(Player p) {
        C c = ON.get(p);
        if (c == null) return null;
        List<Body.Box> bx = Body.boxes(c.boss, 1f);
        return c.box >= 0 && c.box < bx.size() ? bx.get(c.box).part : null;
    }
    static float grip(Player p) { return GRIP.getOrDefault(p.getUUID(), (float) Num.escalada_folego); }

    public static final int LEAP = 0, STRIKE = 1, STRUGGLE = 2;
    public static final int F_THROWN = 1, F_LEAPT = 2, F_WON = 4;

    // ------------------------------------------------------------------------------------------- network
    static final StreamCodec<ByteBuf, float[]> L3 = new StreamCodec<>() {
        @Override public float[] decode(ByteBuf b) { return new float[]{b.readFloat(), b.readFloat(), b.readFloat()}; }
        @Override public void encode(ByteBuf b, float[] l) { b.writeFloat(l[0]); b.writeFloat(l[1]); b.writeFloat(l[2]); }
    };
    /** climber -> server: grab that boss there */
    public record Grab(int boss, int box, float[] l) implements CustomPacketPayload {
        public static final Type<Grab> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_grab"));
        public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Grab::boss, ByteBufCodecs.VAR_INT, Grab::box, L3, Grab::l, Grab::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** climber -> server, each tick: where on the body */
    public record Move(int box, float[] l) implements CustomPacketPayload {
        public static final Type<Move> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_move"));
        public static final StreamCodec<ByteBuf, Move> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Move::box, L3, Move::l, Move::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** climber -> server: leap off, strike, a click against its shaking */
    public record Act(int act) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_act"));
        public static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::act, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** server -> climber: the boss it is on (-1: off), where, its stamina and struggle, why it let go and how it flies off */
    public record State(int boss, int box, float[] l, float grip, float struggle, int flags, float vx, float vy, float vz) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "climb_state"));
        public static final StreamCodec<ByteBuf, State> CODEC = new StreamCodec<>() {
            @Override public State decode(ByteBuf b) {
                return new State(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), L3.decode(b), b.readFloat(), b.readFloat(), ByteBufCodecs.VAR_INT.decode(b), b.readFloat(), b.readFloat(), b.readFloat());
            }
            @Override public void encode(ByteBuf b, State s) {
                ByteBufCodecs.VAR_INT.encode(b, s.boss); ByteBufCodecs.VAR_INT.encode(b, s.box); L3.encode(b, s.l); b.writeFloat(s.grip); b.writeFloat(s.struggle);
                ByteBufCodecs.VAR_INT.encode(b, s.flags); b.writeFloat(s.vx); b.writeFloat(s.vy); b.writeFloat(s.vz);
            }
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
            r.playToServer(Grab.TYPE, Grab.CODEC, (p, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer sp) Safe.run("Climb.grab", () -> grab(sp, p)); }));
            r.playToServer(Move.TYPE, Move.CODEC, (p, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer sp) Safe.run("Climb.move", () -> move(sp, p)); }));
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
        PacketDistributor.sendToPlayer(p, new State(c == null ? -1 : c.boss.getId(), c == null ? -1 : c.box, c == null ? new float[3] : c.l, grip(p),
                c == null ? 0 : c.won ? 1f : c.struggle, flags | (c != null && c.won ? F_WON : 0), (float) v.x, (float) v.y, (float) v.z));
    }

    static boolean finite(float[] l) { return l != null && l.length == 3 && Float.isFinite(l[0]) && Float.isFinite(l[1]) && Float.isFinite(l[2]); }
    static float[] clampL(float[] l) { return new float[]{Mth.clamp(l[0], -1f, 1f), Mth.clamp(l[1], -1f, 1f), Mth.clamp(l[2], -1f, 1f)}; }

    /** a spot a climber standing at p can grab: any surface of the body within reach and not too high above their feet */
    public static boolean reachable(LivingEntity boss, Body.Box b, Vec3 at, Vec3 feet, double slack) {
        if (!b.climb) return false;   // any part of the body it can reach, wherever it is right now (a lowered head too)
        double high = boss instanceof com.github.alexthe666.iceandfire.entity.EntityDragonBase dg ? Tune.of(dg, "escalada_altura_entrada", Num.escalada_altura_entrada) : Num.escalada_altura_entrada;
        if (at.y - feet.y > high + slack) return false;
        Vec3 mid = feet.add(0, 0.9, 0);
        return at.distanceTo(mid) <= Num.escalada_alcance + 0.9 + slack;
    }

    // ------------------------------------------------------------------------------------------- grab, move, strike, let go
    static void grab(ServerPlayer p, Grab g) {
        if (ON.containsKey(p) || p.isSpectator() || p.isPassenger() || p.isSleeping() || !finite(g.l())) return;
        Entity e = p.level().getEntity(g.boss());
        if (!(e instanceof LivingEntity b) || !b.isAlive()) return;
        Boss.Profile pr = Boss.profile(b);
        if (pr == null || !pr.climbable() || b.hasPassenger(p)) return;
        List<Body.Box> bx = Body.boxes(b, 1f);
        if (g.box() < 0 || g.box() >= bx.size()) return;
        Body.Box x = bx.get(g.box());
        float[] l = clampL(g.l());
        // the server's idea of its pose is close but not exact: a little slack
        if (!reachable(b, x, x.at(l), p.position(), 1.5)) return;
        if (grip(p) < Num.escalada_folego * 0.15) { p.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.climb.tired"), true); return; }
        C c = new C(b, g.box(), l);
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
        if (c == null || !finite(m.l())) return;
        List<Body.Box> bx = Body.boxes(c.boss, 1f);
        if (m.box() < 0 || m.box() >= bx.size()) return;
        float[] l = clampL(m.l());
        Vec3 now = bx.get(m.box()).at(l);
        Vec3 was = c.box < bx.size() ? bx.get(c.box).at(c.l) : now;
        // no faster than climbing can go (slack for the network and for the server's rougher pose)
        if (now.distanceTo(was) > Num.escalada_velocidade / 20.0 * 6 + 1.5) return;
        if (m.box() != c.box || Math.abs(l[0] - c.l[0]) + Math.abs(l[1] - c.l[1]) + Math.abs(l[2] - c.l[2]) > 0.002f) c.still = p.level().getGameTime();
        c.box = m.box(); c.l = l;
    }

    static void act(ServerPlayer p, int a) {
        C c = ON.get(p);
        if (c == null) return;
        if (a == LEAP) { let(p, c, F_LEAPT); return; }
        long now = p.level().getGameTime();
        if (a == STRUGGLE) {
            if (!Boss.shaking(c.boss) || c.won || now - c.lastClick < 2) return;
            c.lastClick = now;
            c.struggle = Math.min(1f, c.struggle + 1f / Math.max(1, Num.escalada_cliques));
            if (c.struggle >= 1f) {
                c.won = true;
                p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1f, 1.3f);
            }
            tell(p, c, 0, Vec3.ZERO);
            return;
        }
        if (a == STRIKE) {
            float g = grip(p);
            if (g < Num.escalada_gasto_golpe || p.getAttackStrengthScale(0.5f) < 0.8f || Boss.shaking(c.boss) && !c.won) return;
            GRIP.put(p.getUUID(), g - (float) Num.escalada_gasto_golpe);
            p.swing(InteractionHand.MAIN_HAND, true);
            p.attack(c.boss);
            anim(p, "jogador_golpe", false, c.boss.getId());
            Body.Spot s = spot(p, Body.boxes(c.boss, 1f));
            if (s != null && p.level() instanceof ServerLevel sl) {
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR, s.at().x, s.at().y, s.at().z, 4, 0.15, 0.15, 0.15, 0.1);
                sl.playSound(null, s.at().x, s.at().y, s.at().z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.3f, 0.8f);
            }
        }
    }

    /** off the boss: leaping (SPACE), thrown by a shake, out of stamina, or the boss gone */
    static void let(ServerPlayer p, C c, int flags) {
        ON.remove(p);
        p.fallDistance = 0;
        Vec3 v = Vec3.ZERO;
        if (c.boss.isAlive() && c.boss.level() == p.level()) {
            Vec3 out = p.position().add(0, 0.9, 0).subtract(c.boss.position().add(0, c.boss.getBbHeight() * 0.5, 0));
            out = new Vec3(out.x, 0, out.z);
            out = out.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()).scale(-1) : out.normalize();
            v = (flags & F_LEAPT) != 0 ? out.scale(0.55).add(0, 0.55, 0) : (flags & F_THROWN) != 0 ? out.scale(0.9).add(0, 0.35, 0) : out.scale(0.25);
            v = v.add(c.boss.getDeltaMovement().scale(0.5));
        }
        ROLL.put(p, p.level().getGameTime() + 200);
        tell(p, null, flags, v);
        // falling (arms out, not the climbing pose), with the jump played over it
        anim(p, "jogador_cair", true, -1);
        if ((flags & F_LEAPT) != 0) anim(p, "jogador_pular", false, -1);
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
                // stamina comes back, slowly, on firm ground
                if (g < Num.escalada_folego && (p.onGround() || p.isInWater())) {
                    GRIP.put(p.getUUID(), (float) Math.min(Num.escalada_folego, g + Num.escalada_recupera / 20.0));
                    if (p.level().getGameTime() % 5 == 0) tell(p, null, 0, Vec3.ZERO);
                }
                return;
            }
            LivingEntity b = c.boss;
            if (!b.isAlive() || b.level() != p.level() || Boss.profile(b) == null || !p.isAlive() || p.isPassenger() || p.isSpectator()) { let(p, c, 0); return; }
            List<Body.Box> bx = Body.boxes(b, 1f);
            if (c.box >= bx.size()) { let(p, c, 0); return; }
            Vec3 where = bx.get(c.box).at(c.l);
            if (p.position().add(0, 0.9, 0).distanceTo(where) > 6 + b.getBbWidth()) { let(p, c, 0); return; }
            boolean shaking = Boss.shaking(b);
            if (!shaking && (c.won || c.struggle > 0)) { c.won = false; c.struggle = 0; tell(p, c, 0, Vec3.ZERO); }
            double use = (shaking && !c.won ? Num.escalada_gasto_segurar : Num.escalada_gasto) / 20.0;
            if (b.getDeltaMovement().horizontalDistance() * 20 > 3.5 || b.isSprinting()) use *= Num.escalada_gasto_corrida;   // harder to hold on while it runs
            g = (float) Math.max(0, g - use);
            GRIP.put(p.getUUID(), g);
            if (g <= 0) {
                if (shaking) let(p, c, F_THROWN);
                else { let(p, c, 0); p.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.climb.slipped"), true); }
                return;
            }
            p.fallDistance = 0;
            ((dev.iafvivo.mixin.FloatingAccess) p.connection).iafvivo$setFloating(0);    // hanging on a monster is not flying
            long now = p.level().getGameTime();
            clip(p, c, shaking ? "jogador_segurar" : now - c.still < 6 ? "jogador_escalar_mover" : "jogador_escalar");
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
