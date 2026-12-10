package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.util.DragonUtils;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Two dragons locked together in the air, talons in talons, like eagles: they turn round each other and sink while
 * they bite. Each has a grip (firmness: bigger and armoured holds better; stamina running out loosens it).
 * - Bite (left click): hurts the other hard (a risky hold pays) and loosens its grip; costs stamina.
 * - Let go (right click held): while one (or both) tries to let go, each second there is a chance they break apart.
 * - Only biting, never letting go: the pair keeps sinking; whoever's grip gives out falls, the other flies on; if
 *   neither gives in, they both fall when the ground comes up.
 * Ridden or not (wild dragons seize each other too; players' dragons as well). While locked the rider doesn't steer.
 */
public final class Grapple {
    private Grapple() {}

    static final class Pair {
        EntityDragonBase a, b;
        long start; float gripA, gripB; boolean relA, relB, stubbornA, stubbornB;
        double cx, cy, cz; float yaw0, angle; long biteA, biteB;
        int phase; boolean bitA, bitB;          // phase 0: circling up to the duel, 2: the charge, 1: locked together
        double chargeFrom;                       // how far apart they were when the charge began
        double fall;                             // how fast the locked pair drops (blocks/tick), speeding up
        double top, climbFrom;                   // the height they climb to (near the clouds; a rider raises or lowers it), and from where
        boolean pulled;                          // the ground was near: they tried to let go (once)
        int chargeTicks = 26; boolean pullUp = true;   // the charge's length; whether the stooper climbs over the other first
        int modeA, modeB;                        // a rider's choice in the hold (one click keeps it): 0 just holding, 1 biting, 2 trying to break free
        boolean aStoops;                         // the charge: who stoops from above (the other rolls on its back, talons up)
        double sax, say, saz, dax, day, daz;     // where the stooper and the other were when the charge began
    }
    public static final int CLIMB_TICKS = 90;
    private static final List<Pair> PAIRS = new ArrayList<>();
    /** both sides: the dragon -> its partner (the client fills it from Link) */
    private static final Map<Entity, Entity> PARTNER = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity, Long> TUMBLE = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** a duel broken off by a fall: the two go at it again once both are up in the air */
    private static final Map<EntityDragonBase, Object[]> REMATCH = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // {rival, until}
    private static final Map<Entity, Long> AGAIN = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity, Boolean> CLIMBING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity, Boolean> CHARGING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** rushing at the other, talons out (the last moment before the hold) */
    public static boolean charging(Entity d) { return CHARGING.containsKey(d); }
    private static final Map<Entity, Boolean> STOOPER = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** in the charge, the one diving from above (the other rolls onto its back to meet it) */
    public static boolean stooping(Entity d) { return STOOPER.containsKey(d); }
    /** client: the climb of the local rider's duel (from, to) */
    public static float clientClimbFrom = 0, clientTop = 0;
    private static final Map<Entity, Boolean> FIRST = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** climbing up to the duel (not yet locked together) */
    public static boolean climbing(Entity d) { return CLIMBING.containsKey(d); }
    /** which of the pair it is (for mirrored motions) */
    public static boolean first(Entity d) { return FIRST.containsKey(d); }
    /** client: the grips of the pair the local rider is in (own, other), 0..100 */
    public static float clientGrip = -1, clientOtherGrip = -1;

    public static boolean locked(Entity d) { return PARTNER.containsKey(d) || HELPING.containsKey(d); }
    /** both sides: a third dragon clinging to one of a locked pair (the helper -> the one it holds) */
    private static final Map<Entity, Entity> HELPING = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    public static Entity helping(Entity d) { return HELPING.get(d); }
    /** server: in the hold itself (not circling up or charging) */
    public static boolean inHold(Entity d) { Pair p = pairOf(d); return p != null && p.phase == 1; }
    public static Entity partner(Entity d) { return PARTNER.get(d); }
    /** knocked out of the sky (a hold, a blow), falling (since when, game time) */
    public static long tumbling(Entity d) { Long t = TUMBLE.get(d); return t == null ? -1 : t; }
    public static void untumble(Entity d) { TUMBLE.remove(d); }
    /** server: a blow knocks it out of the sky (everyone near sees it spin down) */
    public static void knockDown(EntityDragonBase d) {
        d.setFlying(false); d.setHovering(false);
        TUMBLE.put(d, d.level().getGameTime());
        Link l = new Link(d.getId(), d.getId(), false, F_A_FALLS, 0, 0);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(d, l);
    }

    public static final int F_A_FALLS = 1, F_B_FALLS = 2, F_CLIMB = 4, F_CHARGE = 8, F_A_STOOPS = 16, F_HELP = 32;
    public record Link(int a, int b, boolean on, int flags, float gripA, float gripB) implements CustomPacketPayload {
        public static final Type<Link> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "grapple"));
        public static final StreamCodec<ByteBuf, Link> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Link::a, ByteBufCodecs.VAR_INT, Link::b, ByteBufCodecs.BOOL, Link::on, ByteBufCodecs.VAR_INT, Link::flags,
                ByteBufCodecs.FLOAT, Link::gripA, ByteBufCodecs.FLOAT, Link::gripB, Link::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Link.TYPE, Link.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                var lvl = ctx.player().level();
                Entity a = lvl.getEntity(p.a()), b = lvl.getEntity(p.b());
                if (a == null || b == null) return;
                if ((p.flags() & F_HELP) != 0) {                         // a third one clinging on (a: it, b: the one it holds)
                    if (p.on()) { HELPING.put(a, b); TUMBLE.remove(a); } else HELPING.remove(a);
                    return;
                }
                if (p.on()) {
                    PARTNER.put(a, b); PARTNER.put(b, a); FIRST.put(a, true); FIRST.remove(b);
                    TUMBLE.remove(a); TUMBLE.remove(b);
                    if ((p.flags() & F_CLIMB) != 0) { CLIMBING.put(a, true); CLIMBING.put(b, true); } else { CLIMBING.remove(a); CLIMBING.remove(b); }
                    if ((p.flags() & F_CHARGE) != 0) { CHARGING.put(a, true); CHARGING.put(b, true); } else { CHARGING.remove(a); CHARGING.remove(b); }
                    STOOPER.remove(a); STOOPER.remove(b);
                    if ((p.flags() & F_CHARGE) != 0) STOOPER.put((p.flags() & F_A_STOOPS) != 0 ? a : b, true);
                    // the rider's lock stays on the rival the whole duel
                    Entity v = ctx.player().getVehicle();
                    if (v == a || v == b) dev.iafvivo.client.Aim.keepLock((EntityDragonBase) v, v == a ? b : a);
                }
                else {
                    PARTNER.remove(a); PARTNER.remove(b); CLIMBING.remove(a); CLIMBING.remove(b); CHARGING.remove(a); CHARGING.remove(b); FIRST.remove(a);
                    STOOPER.remove(a); STOOPER.remove(b);
                    if ((p.flags() & F_A_FALLS) != 0) TUMBLE.put(a, lvl.getGameTime());
                    if ((p.flags() & F_B_FALLS) != 0) TUMBLE.put(b, lvl.getGameTime());
                }
                Entity mine = ctx.player().getVehicle();
                boolean circling = (p.flags() & F_CLIMB) != 0 && (p.flags() & F_CHARGE) == 0;
                if (p.on() && circling && (mine == a || mine == b)) { clientClimbFrom = p.gripA(); clientTop = p.gripB(); }   // the climb rides in the grip fields
                else if (p.on() && (mine == a || mine == b)) { clientGrip = mine == a ? p.gripA() : p.gripB(); clientOtherGrip = mine == a ? p.gripB() : p.gripA(); }
                else if (mine == a || mine == b) { clientGrip = -1; clientOtherGrip = -1; }
            }));
        }
    }

    static float size(EntityDragonBase d) { return Stride.size(d); }
    static float baseGrip(EntityDragonBase d) { return Mth.clamp(Num.firmeza_base + Combat.armourCut(d) * Num.firmeza_por_armadura + size(d) * Num.firmeza_por_tamanho, Num.firmeza_min, Num.firmeza_max); }
    /** from its middle to its snout, as drawn (blocks) */
    static double len(EntityDragonBase d) { return 30 * d.getRenderSize() / 48.0; }
    static double reach(EntityDragonBase a, EntityDragonBase b) { return len(a) + len(b) + Num.alcance_extra; }

    static boolean canSeize(EntityDragonBase a, EntityDragonBase b) {
        if (a == b || !b.isAlive() || locked(a) || locked(b) || !(b.isFlying() || b.isHovering()) || !(a.isFlying() || a.isHovering())) return false;
        if (a.isTame() && b.isTame() && DragonUtils.hasSameOwner(a, b)) return false;
        if (Roars.mate(a) == b) return false;                                    // its own pair
        if (Stride.size(b) < Stride.size(a) * Num.tamanho_razao_min || Stride.size(a) < Stride.size(b) * Num.tamanho_razao_min) return false;   // a much smaller one goes in the talons (Talons)
        if (Talons.held(a) || Talons.held(b) || Talons.holding(a) || Talons.holding(b)) return false;
        if (Acts.stunned(a) || Acts.stunned(b) || Acts.locked(a) || Acts.locked(b) || tumbling(a) >= 0 || tumbling(b) >= 0) return false;
        Long again = AGAIN.get(a);
        if (again != null && again > a.level().getGameTime()) return false;
        Vec3 to = b.position().subtract(a.position());
        return to.length() < reach(a, b) && to.multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0, a.yBodyRot)) > -0.1;
    }

    /** the rider holds the attack in the air: the nearest flying dragon ahead within reach is seized */
    static boolean tryStart(EntityDragonBase d, ServerPlayer rider) {
        EntityDragonBase best = null; double bd = Double.MAX_VALUE;
        for (EntityDragonBase o : d.level().getEntitiesOfClass(EntityDragonBase.class, d.getBoundingBox().inflate(d.getBbWidth() * 2 + Num.busca_raio_extra))) {
            if (!canSeize(d, o)) continue;
            double dd = o.distanceToSqr(d);
            if (dd < bd) { bd = dd; best = o; }
        }
        if (best == null) return false;
        start(d, best, 2);                                       // attacked in the air: straight at it, talons first
        return true;
    }

    /** the challenge accepted: both climb high, circling each other, then lock together */
    public static boolean duel(EntityDragonBase a, EntityDragonBase b) {
        if (Roars.mate(a) == b) return false;
        if (Acts.stunned(a) || Acts.stunned(b) || Acts.locked(a) || Acts.locked(b) || tumbling(b) >= 0) return false;
        if (a == b || locked(a) || locked(b) || !a.isAlive() || !b.isAlive()) return false;
        start(a, b, 0);
        return true;
    }
    /** a dragon in a hold breaks it off (both fly on) */
    public static void release(EntityDragonBase d) { Pair p = pairOf(d); if (p != null) end(p, SEPARATE); }

    static void start(EntityDragonBase a, EntityDragonBase b, int phase) {
        Pair p = new Pair();
        p.phase = phase;
        p.a = a; p.b = b; p.start = a.level().getGameTime();
        p.gripA = Math.min(100, baseGrip(a) + Num.firmeza_bonus_quem_agarra); p.gripB = baseGrip(b);
        p.stubbornA = a.getRandom().nextFloat() < Num.teimoso_chance; p.stubbornB = b.getRandom().nextFloat() < Num.teimoso_chance;
        p.cx = (a.getX() + b.getX()) / 2; p.cz = (a.getZ() + b.getZ()) / 2;
        p.cy = (a.getY() + a.getBbHeight() / 2 + b.getY() + b.getBbHeight() / 2) / 2;
        p.yaw0 = (float) Math.atan2(b.getZ() - a.getZ(), b.getX() - a.getX());
        aimClimb(p);
        PAIRS.add(p);
        PARTNER.put(a, b); PARTNER.put(b, a);
        TUMBLE.remove(a); TUMBLE.remove(b);                     // whatever fall it had before is over: it is up in the air
        for (EntityDragonBase x : new EntityDragonBase[]{a, b}) { x.setFlying(true); x.setHovering(false); x.getNavigation().stop(); x.setInSittingPose(false); }
        if (phase == 1) { a.level().playSound(null, a.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3f, 0.7f); tellLocked(p); }
        if (phase == 0) sendClimb(p);
        else if (phase == 2) beginCharge(p, Num.investida_direta_duracao, false);
        else send(p, true, 0);
    }

    /** the charge from where they are now: the higher one stoops, the other rolls onto its back */
    static void beginCharge(Pair p, int ticks, boolean pullUp) {
        EntityDragonBase a = p.a, b = p.b;
        p.phase = 2; p.start = a.level().getGameTime(); p.chargeTicks = ticks;
        p.aStoops = a.getY() >= b.getY();
        EntityDragonBase st = p.aStoops ? a : b, df = p.aStoops ? b : a;
        p.pullUp = pullUp && st.getY() - df.getY() < span(a, b) * 0.3;          // already well above: straight down at it
        p.sax = st.getX(); p.say = st.getY() + st.getBbHeight() * 0.5; p.saz = st.getZ();
        p.dax = df.getX(); p.day = df.getY() + df.getBbHeight() * 0.5; p.daz = df.getZ();
        p.yaw0 = (float) Math.atan2(b.getZ() - a.getZ(), b.getX() - a.getX()); p.angle = 0f;
        a.level().playSound(null, a.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 4f, 0.8f);
        send(p, true, F_CLIMB | F_CHARGE | (p.aStoops ? F_A_STOOPS : 0));
    }
    static double span(EntityDragonBase a, EntityDragonBase b) { return len(a) + len(b); }

    /** where they climb to: up by the clouds (a little over or under each time), never too near the ground or the sky's end */
    static void aimClimb(Pair p) {
        var lvl = p.a.level();
        int floor = lvl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(p.cx), Mth.floor(p.cz));
        double clouds = lvl.dimension() == net.minecraft.world.level.Level.OVERWORLD ? Num.subida_nuvens : floor + Num.subida_outros_mundos;
        p.top = Mth.clamp(clouds - 25 + p.a.getRandom().nextInt(Num.subida_variacao + 1), floor + Num.subida_min_sobre_chao, lvl.getMaxBuildHeight() - 16);
        p.climbFrom = p.cy;
    }
    /** circling: the climb (from, to) rides in the grip fields, for the rider's bar */
    static void sendClimb(Pair p) { sendRaw(p, true, F_CLIMB, (float) p.climbFrom, (float) p.top); }

    static void send(Pair p, boolean on, int flags) { sendRaw(p, on, flags, p.gripA, p.gripB); }
    static void sendRaw(Pair p, boolean on, int flags, float ga, float gb) {
        Link l = new Link(p.a.getId(), p.b.getId(), on, flags, ga, gb);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p.a, l);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p.b, l);
        for (EntityDragonBase x : new EntityDragonBase[]{p.a, p.b})
            for (Entity r : x.getPassengers()) if (r instanceof ServerPlayer sp) PacketDistributor.sendToPlayer(sp, l);
    }
    static void tell(Pair p, String key, Object... args) {
        for (EntityDragonBase x : new EntityDragonBase[]{p.a, p.b})
            if (!x.getPassengers().isEmpty() && x.getPassengers().get(0) instanceof Player pl) pl.displayClientMessage(Component.translatable(key, args), true);
    }
    /** locked together: the message names the keys each player has bound (shown by their own client) */
    static void tellLocked(Pair p) { p.modeA = 0; p.modeB = 0; tell(p, "iafvivo.grapple.locked", Component.keybind("key.attack"), Component.keybind("key.use")); }
    static boolean ridden(EntityDragonBase d) { return !d.getPassengers().isEmpty() && d.getPassengers().get(0) instanceof Player; }

    /** a bite in the hold is landing (the only harm the pair may do each other) */
    private static boolean BITING;

    static Pair pairOf(Entity d) { for (Pair p : PAIRS) if (p.a == d || p.b == d) return p; return null; }

    static void input(EntityDragonBase d, ServerPlayer rider, int action) {
        Help h = HELPERS.get(d);
        if (h != null) {                                             // clinging on as the third: bite away, or let go
            if (action == Combat.GRAPPLE_BITE) { h.mode = 1; helperBite(h); }
            else if (action == Combat.GRAPPLE_LET_GO) detach(d);
            return;
        }
        Pair p = pairOf(d);
        if (p == null) return;
        boolean isA = p.a == d;
        switch (action) {
            case Combat.GRAPPLE_BITE -> { if (isA) { p.modeA = 1; p.relA = false; } else { p.modeB = 1; p.relB = false; } bite(p, isA); }
            case Combat.GRAPPLE_LET_GO -> { if (isA) { p.modeA = 2; p.relA = true; } else { p.modeB = 2; p.relB = true; } }
            default -> {}
        }
    }

    /** a bite in the hold: hard (risky holds pay), loosens the other's grip */
    static void bite(Pair p, boolean byA) {
        EntityDragonBase att = byA ? p.a : p.b, def = byA ? p.b : p.a;
        long now = att.level().getGameTime();
        if (p.phase != 1 || (byA ? p.biteA : p.biteB) > now || !Ride.spend(att, Num.mordida_estamina)) return;
        if (byA) p.biteA = now + Num.mordida_recarga; else p.biteB = now + Num.mordida_recarga;
        Acts.play(att, Acts.BITE_AIR, 0, 0);
        BITING = true;
        try { def.hurt(att.damageSources().mobAttack(att), Combat.damage(att) * Combat.vsDragon(att, def)); } finally { BITING = false; }
        // a bite loosens the other's grip, a bigger biter more; armour worn helps it hold on a little
        float loosen = Math.max(Num.mordida_afrouxa_min, (Num.mordida_afrouxa_base + Num.mordida_afrouxa_tamanho * size(att) / Math.max(0.5f, size(def))) * (1f - Combat.armourCut(def)));
        if (byA) { p.gripB -= loosen; p.bitB = true; } else { p.gripA -= loosen; p.bitA = true; }
        att.level().playSound(null, def.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 2f, 0.6f);
    }

    static final int SEPARATE = 0, A_FALLS = 1, B_FALLS = 2, BOTH_FALL = 3, QUIET = 4;

    /** server: the rider let go of the lock while they circle: the duel is called off, both fly on */
    public static boolean giveUp(EntityDragonBase d) {
        Pair p = pairOf(d);
        if (p == null || p.phase == 1) return false;
        end(p, QUIET);
        return true;
    }

    /** broken apart in the air: back to circling each other (the duel goes on), unless one of them is beaten and runs */
    static boolean regroup(Pair p) {
        boolean aRuns = p.relA || (!p.relB && p.a.getHealth() / p.a.getMaxHealth() < p.b.getHealth() / p.b.getMaxHealth());
        EntityDragonBase runner = aRuns ? p.a : p.b;
        boolean beaten = !ridden(runner) && (aRuns ? p.relA : p.relB) && runner.getHealth() < runner.getMaxHealth() * Num.derrotado_vida;
        if (beaten) return false;
        p.phase = 0; p.start = p.a.level().getGameTime(); p.fall = 0; p.pulled = false; p.modeA = 0; p.modeB = 0;
        p.relA = false; p.relB = false;
        p.gripA = Math.max(p.gripA, baseGrip(p.a) * Num.firmeza_volta_reagrupar); p.gripB = Math.max(p.gripB, baseGrip(p.b) * Num.firmeza_volta_reagrupar);
        p.cx = (p.a.getX() + p.b.getX()) / 2; p.cz = (p.a.getZ() + p.b.getZ()) / 2;
        p.yaw0 = (float) Math.atan2(p.b.getZ() - p.a.getZ(), p.b.getX() - p.a.getX()); p.angle = 0f;
        p.cy = (p.a.getY() + p.a.getBbHeight() / 2 + p.b.getY() + p.b.getBbHeight() / 2) / 2;
        aimClimb(p);
        tell(p, "iafvivo.grapple.regroup");
        sendClimb(p);
        return true;
    }

    static void end(Pair p, int how) {
        if (how == SEPARATE && regroup(p)) return;
        for (EntityDragonBase h : new ArrayList<>(HELPERS.keySet())) { Help x = HELPERS.get(h); if (x != null && (x.on == p.a || x.on == p.b)) detach(h); }
        PAIRS.remove(p);
        PARTNER.remove(p.a); PARTNER.remove(p.b);
        long now = p.a.level().getGameTime();
        AGAIN.put(p.a, now + Num.recarga_novo_agarrao); AGAIN.put(p.b, now + Num.recarga_novo_agarrao);
        boolean aFalls = how == A_FALLS || how == BOTH_FALL, bFalls = how == B_FALLS || how == BOTH_FALL;
        Vec3 apart = p.b.position().subtract(p.a.position()).multiply(1, 0, 1).normalize();
        if (aFalls) { p.a.setFlying(false); p.a.setHovering(false); TUMBLE.put(p.a, now); } else p.a.setDeltaMovement(apart.scale(-Num.empurrao_ao_soltar));
        if (bFalls) { p.b.setFlying(false); p.b.setHovering(false); TUMBLE.put(p.b, now); } else p.b.setDeltaMovement(apart.scale(Num.empurrao_ao_soltar));
        send(p, false, (aFalls ? F_A_FALLS : 0) | (bFalls ? F_B_FALLS : 0));
        // broken apart: whoever wanted out (or is the worse hurt) really flees, and leaves the other alone
        if (how == SEPARATE) {               // only a beaten one is let go of this way (regroup said no)
            boolean aRuns = p.relA || (!p.relB && p.a.getHealth() / p.a.getMaxHealth() < p.b.getHealth() / p.b.getMaxHealth());
            EntityDragonBase runner = aRuns ? p.a : p.b, other = aRuns ? p.b : p.a;
            if (!ridden(runner)) { runner.setTarget(null); Goals.Flee.from(runner, other, 600); }
        }
        // knocked down (not beaten): once up and in the air again, the duel starts over
        if (aFalls || bFalls) {
            for (EntityDragonBase x : new EntityDragonBase[]{p.a, p.b}) {
                EntityDragonBase o = x == p.a ? p.b : p.a;
                boolean fine = x.isAlive() && !x.isModelDead() && (ridden(x) || x.getHealth() >= x.getMaxHealth() * Num.derrotado_vida);
                if (fine && o.isAlive() && !o.isModelDead()) REMATCH.put(x, new Object[]{o, now + (long) Num.revanche_janela});
                else { REMATCH.remove(x); REMATCH.remove(o); break; }
            }
        }
        tell(p, how == SEPARATE || how == QUIET ? "iafvivo.grapple.apart" : how == BOTH_FALL ? "iafvivo.grapple.both_fall" : "iafvivo.grapple.one_falls");
    }

    static void tick(Pair p) {
        EntityDragonBase a = p.a, b = p.b;
        boolean aDead = !a.isAlive() || a.isModelDead() || a.getHealth() <= 0, bDead = !b.isAlive() || b.isModelDead() || b.getHealth() <= 0;
        if (aDead || bDead || a.isRemoved() || b.isRemoved() || a.level() != b.level()) { end(p, aDead ? A_FALLS : bDead ? B_FALLS : SEPARATE); return; }   // the dead one falls, the winner flies on
        long t = a.level().getGameTime() - p.start;
        // locked: belly to belly, the hind feet meeting between them; circling: snouts from almost touching to far apart
        double sep = 16 * (a.getRenderSize() + b.getRenderSize()) / 48.0, span = len(a) + len(b);
        if (p.phase == 0) {
            // sizing each other up: flying round each other, each going the way it flies (heads along the circle, eyes on
            // the other), drawing off and closing in again, climbing all the while up by the clouds; a rider raises or
            // lowers the climb by looking up or down; then the charge
            for (EntityDragonBase x : new EntityDragonBase[]{a, b})
                if (ridden(x) && x.getPassengers().get(0) instanceof Player r) {
                    float look = Mth.clamp(-r.getXRot() / 40f, -1f, 1f);          // up: higher, down: lower
                    if (Math.abs(look) > 0.25f) p.top = Mth.clamp(p.top + look * 0.5, p.climbFrom - 40, a.level().getMaxBuildHeight() - 16);
                }
            int floor = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(p.cx), Mth.floor(p.cz));
            p.top = Math.max(p.top, floor + Num.subida_min_durante);
            p.angle += Num.circular_velocidade;
            double gap = p.top - p.cy;
            p.cy += Mth.clamp(gap * 0.05, -0.3, Num.subida_velocidade_max) + (gap > 0 ? Num.subida_impulso : 0);
            if (p.cy > p.top && gap > -0.1) p.cy = p.top;
            double wide = span * (1.6 + 0.6 * Math.sin(t * 0.045));
            double bob = Math.sin(t * 0.08) * 1.5;
            double dx0 = Math.cos(p.yaw0 + p.angle), dz0 = Math.sin(p.yaw0 + p.angle);
            placeFlying(a, p.cx - dx0 * wide * 0.5, p.cy + bob, p.cz - dz0 * wide * 0.5);
            placeFlying(b, p.cx + dx0 * wide * 0.5, p.cy - bob, p.cz + dz0 * wide * 0.5);
            if (t % 10 == 0) sendClimb(p);
            boolean steering = false;
            for (EntityDragonBase x : new EntityDragonBase[]{a, b})
                if (ridden(x) && x.getPassengers().get(0) instanceof Player r && Math.abs(r.getXRot()) > 25f) steering = true;
            if ((Math.abs(p.top - p.cy) < 1.5 && t > Num.circular_min && !steering) || t > Num.circular_max) {
                // the charge: the one above (now) stoops, the other rolls onto its back, talons up
                p.chargeFrom = wide;
                beginCharge(p, Num.investida_duracao, true);
            }
            return;
        }
        if (p.phase == 2) {
            // the stoop: the attacker pulls up over the other, then dives at it talons first; the other rolls onto its
            // back with its feet up to meet it; they lock with the stooper on top
            float k = Math.min(1f, t / (float) p.chargeTicks);
            EntityDragonBase st = p.aStoops ? a : b, df = p.aStoops ? b : a;
            double mx = (p.sax + p.dax) / 2, mz = (p.saz + p.daz) / 2, my = p.day;
            double hx = Math.cos(p.yaw0), hz = Math.sin(p.yaw0);              // from a toward b
            double sgn = p.aStoops ? -1 : 1;
            double phi = LOCK_TILT;
            // where the hold begins: the stooper over the other, a little to its side
            double ox = hx * Math.cos(phi) * sep * 0.5, oy = Math.sin(phi) * sep * 0.5, oz = hz * Math.cos(phi) * sep * 0.5;
            double fax = mx - ox, faz = mz - oz, fay = my - sgn * oy, fbx = mx + ox, fbz = mz + oz, fby = my + sgn * oy;
            double fsx = p.aStoops ? fax : fbx, fsy = p.aStoops ? fay : fby, fsz = p.aStoops ? faz : fbz;
            double fdx = p.aStoops ? fbx : fax, fdy = p.aStoops ? fby : fay, fdz = p.aStoops ? fbz : faz;
            // the stooper: up over it first (a third of the time), then down at it
            double up = p.pullUp ? span * 0.6 : 0;
            double sx, sy, sz;
            if (k < 0.35f) { float u = k / 0.35f; sx = p.sax; sz = p.saz; sy = p.say + up * (u * (2 - u)); }
            else { float u = (k - 0.35f) / 0.65f; float e = u * u; sx = Mth.lerp(e, p.sax, fsx); sz = Mth.lerp(e, p.saz, fsz); sy = Mth.lerp(e, p.say + up, fsy); }
            float e = k * k * (3 - 2 * k);
            double dxp = Mth.lerp(e, p.dax, fdx), dyp = Mth.lerp(e, p.day, fdy), dzp = Mth.lerp(e, p.daz, fdz);
            place(st, sx, sy, sz, df);
            place(df, dxp, dyp, dzp, st);
            if (k >= 1f) {
                p.phase = 1; p.start = a.level().getGameTime(); p.fall = 0;
                p.cx = mx; p.cy = my; p.cz = mz;
                a.level().playSound(null, a.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 4f, 0.7f);
                a.level().playSound(null, a.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 3f, 0.5f);
                tellLocked(p);
                send(p, true, 0);
            }
            return;
        }
        if (t > Num.agarrao_duracao_max) { end(p, SEPARATE); return; }
        // talons locked, as eagles do: wings flailing they spin down together, turning round and round (the pair's
        // line wheeling) and tumbling over and back, now one on top, now the other, falling faster and faster
        p.angle += Num.giro_velocidade;
        p.fall = Math.min(Num.queda_max, (p.fall <= 0 ? Num.queda_inicial : p.fall) + Num.queda_aceleracao);
        p.cy -= p.fall;
        double phi = LOCK_TILT * Math.cos(t * 0.08), sgn = p.aStoops ? -1 : 1;
        double dx = Math.cos(p.yaw0 + p.angle) * Math.cos(phi), dz = Math.sin(p.yaw0 + p.angle) * Math.cos(phi), dy = sgn * Math.sin(phi);
        place(a, p.cx - dx * sep * 0.5, p.cy - dy * sep * 0.5, p.cz - dz * sep * 0.5, b);
        place(b, p.cx + dx * sep * 0.5, p.cy + dy * sep * 0.5, p.cz + dz * sep * 0.5, a);
        // the ground coming up: like eagles they let go just before it and fly up again (back to circling); now and
        // then they hold on too long and both crash
        int ground = a.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(p.cx), Mth.floor(p.cz));
        if (p.cy - ground < Math.max(a.getBbHeight(), b.getBbHeight()) * 0.8 + Num.chao_margem_bater) { end(p, BOTH_FALL); return; }
        if (p.cy - ground < Math.max(a.getBbHeight(), b.getBbHeight()) + Num.chao_margem_soltar + p.fall * 10 && p.gripA > 0 && p.gripB > 0 && !p.pulled) {
            p.pulled = true;
            if (a.getRandom().nextFloat() < Num.chao_soltar_chance) { end(p, SEPARATE); return; }
        }
        if (t % 20 != 19) return;
        // a round: grips tire (faster when out of breath); the riderless choose; letting go may come off
        p.gripA -= Num.cansaco_por_segundo + (Ride.stamina(a) < 10 ? Num.cansaco_sem_folego : 0);              // grips tire slowly (out of breath, fast)
        p.gripB -= Num.cansaco_por_segundo + (Ride.stamina(b) < 10 ? Num.cansaco_sem_folego : 0);
        if (!ridden(a)) { if (a.getRandom().nextFloat() < Num.ia_morder_chance) bite(p, true); p.relA = !p.stubbornA && a.getHealth() < a.getMaxHealth() * Num.ia_soltar_vida; }
        else if (p.modeA == 1) bite(p, true);                       // the rider chose to bite: it keeps at it
        if (!ridden(b)) { if (b.getRandom().nextFloat() < Num.ia_morder_chance) bite(p, false); p.relB = !p.stubbornB && b.getHealth() < b.getMaxHealth() * Num.ia_soltar_vida; }
        else if (p.modeB == 1) bite(p, false);
        // a rider without a saddle (or body armour) may be thrown off by the shaking
        for (boolean isA : new boolean[]{true, false}) {
            EntityDragonBase x = isA ? a : b;
            boolean bitten = isA ? p.bitA : p.bitB;
            if (ridden(x) && !Saddle.strapped(x) && x.getRandom().nextFloat() < Num.derrubar_montador_chance + (bitten ? Num.derrubar_montador_mordido : 0f)) {
                Player r = (Player) x.getPassengers().get(0);
                r.stopRiding();
                r.push((x.getRandom().nextFloat() - 0.5f) * 1.2f, 0.3f, (x.getRandom().nextFloat() - 0.5f) * 1.2f);
                r.hurtMarked = true;
                r.displayClientMessage(Component.translatable("iafvivo.grapple.thrown"), true);
            }
        }
        p.bitA = false; p.bitB = false;
        boolean aGone = p.gripA <= 0 || a.getHealth() < a.getMaxHealth() * Num.desiste_vida, bGone = p.gripB <= 0 || b.getHealth() < b.getMaxHealth() * Num.desiste_vida;
        if (a.isModelDead() || a.getHealth() <= 0) { end(p, A_FALLS); return; }          // killed: only it falls
        if (b.isModelDead() || b.getHealth() <= 0) { end(p, B_FALLS); return; }
        if (aGone && bGone) { end(p, BOTH_FALL); return; }
        if (aGone) { end(p, A_FALLS); return; }
        if (bGone) { end(p, B_FALLS); return; }
        int letting = (p.relA ? 1 : 0) + (p.relB ? 1 : 0);
        if (letting > 0 && a.getRandom().nextFloat() < Num.separar_chance_base + Num.separar_chance_por_quem_solta * letting + Math.abs(p.gripA - p.gripB) / Num.separar_chance_firmeza_div) { end(p, SEPARATE); return; }
        send(p, true, 0);
    }

    /** the hold's tumble over and back (rad): how far the pair's line tips from level */
    static final double LOCK_TILT = 0.9;

    /** circling: moved along, facing the way it goes (not sideways at the other) */
    static void placeFlying(EntityDragonBase d, double x, double cy, double z) {
        double mx = x - d.getX(), mz = z - d.getZ();
        float yaw = mx * mx + mz * mz > 1e-4 ? (float) (Math.atan2(mz, mx) * 180 / Math.PI) - 90f : d.getYRot();
        yaw = d.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - d.getYRot()), -12f, 12f);     // turns, doesn't snap
        d.moveTo(x, cy - d.getBbHeight() * 0.5, z, yaw, 0f);
        d.yBodyRot = yaw; d.yHeadRot = yaw;
        d.setDeltaMovement(Vec3.ZERO);
        d.fallDistance = 0;
        if (d.isBreathingFire()) d.setBreathingFire(false);
        d.setDragonPitch(0f);
        keepFlying(d);
    }

    static void place(EntityDragonBase d, double x, double cy, double z, EntityDragonBase other) {
        float yaw = (float) (Math.atan2(other.getZ() - z, other.getX() - x) * 180 / Math.PI) - 90f;
        d.moveTo(x, cy - d.getBbHeight() * 0.5, z, yaw, 0f);
        d.yBodyRot = yaw; d.yHeadRot = yaw;
        d.setDeltaMovement(Vec3.ZERO);
        d.fallDistance = 0;
        if (d.isBreathingFire()) d.setBreathingFire(false);
        d.setDragonPitch(0f);                                    // our pose tilts the body (not Ice and Fire's flight pitch)
        keepFlying(d);
    }

    /**
     * Held in the air by the duel, it is flying, every tick: Ice and Fire (or a fall just before) would otherwise set a
     * dragon that hangs still in the air to "on the ground", and it would be drawn walking, wings folded
     */
    static void keepFlying(EntityDragonBase d) {
        if (!d.isFlying() || d.isHovering()) { d.setFlying(true); d.setHovering(false); }
        d.setOnGround(false);
        TUMBLE.remove(d);
    }

    // ---------------------------------------------------------------- a third dragon in the fight
    /**
     * A dragon whose quarry is already locked with another clings on from the other side: the held one can't hurt it
     * (its talons and jaws are busy), it bites and loosens the held one's grip, so a smaller dragon can help bring down
     * a bigger one. It lets go when the pair breaks up, the held one dies or its rider calls it off.
     */
    static final class Help { EntityDragonBase on; int mode; long nextBite; int slot; }
    private static final Map<EntityDragonBase, Help> HELPERS = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /** server: it clings onto `on` (which is locked with another), on the far side from that other */
    public static boolean join(EntityDragonBase d, EntityDragonBase on) {
        Pair p = pairOf(on);
        if (p == null || p.a == d || p.b == d || locked(d) || HELPERS.containsKey(d) || on.isModelDead() || Roars.mate(d) == on) return false;
        Help h = new Help(); h.on = on;
        for (Help x : HELPERS.values()) if (x.on == on) h.slot++;
        HELPERS.put(d, h); HELPING.put(d, on); TUMBLE.remove(d);
        d.setFlying(true); d.setHovering(false); d.getNavigation().stop();
        sendHelp(d, on, true);
        d.level().playSound(null, d.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 3f, 0.6f);
        if (ridden(d) && d.getPassengers().get(0) instanceof Player pl)
            pl.displayClientMessage(Component.translatable("iafvivo.grapple.joined", on.getDisplayName(), Component.keybind("key.attack"), Component.keybind("key.use")), true);
        return true;
    }
    static void detach(EntityDragonBase d) {
        Help h = HELPERS.remove(d);
        HELPING.remove(d);
        if (h == null) return;
        sendHelp(d, h.on, false);
        Vec3 away = d.position().subtract(h.on.position()).normalize();
        d.setDeltaMovement(away.scale(Num.empurrao_ao_soltar));
        d.setFlying(true);
    }
    static void sendHelp(EntityDragonBase d, EntityDragonBase on, boolean onOff) {
        Link l = new Link(d.getId(), on.getId(), onOff, F_HELP, 0f, 0f);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(d, l);
        for (Entity r : d.getPassengers()) if (r instanceof ServerPlayer sp) PacketDistributor.sendToPlayer(sp, l);
    }
    /** on the held one's far side from its partner (more than one: spread round it), facing it */
    static void helperTick(EntityDragonBase d) {
        Help h = HELPERS.get(d);
        if (h == null) return;
        EntityDragonBase on = h.on;
        Pair p = pairOf(on);
        if (p == null || !d.isAlive() || d.isModelDead() || on.isModelDead() || d.level() != on.level()) { detach(d); return; }
        EntityDragonBase other = p.a == on ? p.b : p.a;
        Vec3 c = on.position().add(0, on.getBbHeight() * 0.5, 0);
        Vec3 away = c.subtract(other.position().add(0, other.getBbHeight() * 0.5, 0));
        if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
        away = away.normalize();
        if (h.slot > 0) away = away.yRot((float) ((h.slot % 2 == 1 ? 1 : -1) * 0.7 * ((h.slot + 1) / 2)));
        double sep = 16 * (d.getRenderSize() + on.getRenderSize()) / 48.0;
        Vec3 at = c.add(away.scale(sep));
        place(d, at.x, at.y, at.z, on);
        long now = d.level().getGameTime();
        if (now >= h.nextBite && (ridden(d) ? h.mode == 1 : d.getRandom().nextFloat() < Num.terceiro_ia_morder_chance) && p.phase == 1) helperBite(h, d);
    }
    static void helperBite(Help h) { for (var en : HELPERS.entrySet()) if (en.getValue() == h) { helperBite(h, en.getKey()); return; } }
    static void helperBite(Help h, EntityDragonBase d) {
        long now = d.level().getGameTime();
        Pair p = pairOf(h.on);
        if (p == null || p.phase != 1 || now < h.nextBite || !Ride.spend(d, Num.mordida_estamina)) return;
        h.nextBite = now + Num.terceiro_recarga;
        Acts.play(d, Acts.BITE_AIR, 0, 0);
        BITING = true;
        try { h.on.hurt(d.damageSources().mobAttack(d), Combat.damage(d) * Combat.vsDragon(d, h.on)); } finally { BITING = false; }
        float loosen = Math.max(Num.mordida_afrouxa_min, (Num.terceiro_afrouxa_base + Num.terceiro_afrouxa_tamanho * size(d) / Math.max(0.5f, size(h.on))) * (1f - Combat.armourCut(h.on)));
        if (p.a == h.on) p.gripA -= loosen; else p.gripB -= loosen;
        d.level().playSound(null, h.on.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 2f, 0.7f);
    }

    private static final java.util.Set<EntityDragonBase> DEAD = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new WeakHashMap<>()));

    private static final Map<EntityDragonBase, Integer> XP_LEFT = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    /** a grown dragon is worth as much as the ender dragon; the younger, far less (a hatchling next to nothing) */
    static int deathXp(EntityDragonBase d) {
        double k = Mth.clamp(d.getDragonStage(), 1, 5) / 5.0;
        return (int) Math.round(Num.xp_morte_adulto * k * k * k);
    }

    /** a dragon died: everyone who was fighting it (locked on it, holding it, or who hurt it last) hears of it */
    static void announceDeath(EntityDragonBase dead) {
        Entity killer = dead.getLastHurtByMob();
        for (Player pl : dead.level().players()) {
            if (!(pl instanceof ServerPlayer sp) || sp.distanceToSqr(dead) > 192 * 192) continue;
            boolean mine = killer == sp || (sp.getVehicle() instanceof EntityDragonBase m && (killer == m || partner(m) == dead || Lock.lockedId(m) == dead.getId()));
            if (mine) sp.displayClientMessage(Component.translatable("iafvivo.kill", dead.getDisplayName()), true);
        }
    }

    /** after a fall: up again (a riderless one takes off by itself) and, both flying near each other, the duel again */
    static void rematch(EntityDragonBase d, long now) {
        Object[] m = REMATCH.get(d);
        if (m == null) return;
        EntityDragonBase o = (EntityDragonBase) m[0];
        if ((long) m[1] < now || !d.isAlive() || !o.isAlive() || o.isModelDead() || d.isModelDead() || o.isRemoved() || o.level() != d.level() || Goals.Flee.fleeing(d)
                || o.distanceTo(d) > Num.revanche_distancia) { REMATCH.remove(d); return; }
        if (locked(d) || locked(o) || Acts.stunned(d) || Acts.locked(d) || tumbling(d) >= 0) return;
        boolean air = d.isFlying() || d.isHovering();
        if (!ridden(d)) {
            d.setTarget(o);
            if (!air && !Acts.stunned(d)) Goals.flyTo(d, d.position().add(0, Num.revanche_decolar_altura, 0));
        }
        if (air && (o.isFlying() || o.isHovering()) && o.distanceTo(d) < reach(d, o) * Num.revanche_alcance_mult && !Acts.stunned(o) && !Acts.locked(o) && tumbling(o) < 0) {
            REMATCH.remove(d); REMATCH.remove(o);
            start(d, o, 0);
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        /** the riders aren't hurt while their dragons fight locked together in the air */
        @SubscribeEvent
        public static void rider(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) { dev.iafvivo.Safe.run("Grapple.rider", () -> rider$(e)); }
        static void rider$(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
            if (e.getEntity() instanceof Player p && p.getVehicle() instanceof EntityDragonBase d && locked(d)) { e.setCanceled(true); return; }
            // climbing or locked: no blows, breath or claws of their own between the two, only the hold's bites
            if (e.getEntity() instanceof EntityDragonBase v && !v.level().isClientSide && locked(v) && !BITING) {
                Entity src = e.getSource().getEntity();
                if (src != null && (src == partner(v) || src == v || src == helping(v))) e.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void server(ServerTickEvent.Post e) { dev.iafvivo.Safe.run("Grapple.server", () -> server$(e)); }
        static void server$(ServerTickEvent.Post e) {
            for (Pair p : new ArrayList<>(PAIRS)) tick(p);
            for (EntityDragonBase h : new ArrayList<>(HELPERS.keySet())) helperTick(h);
        }

        @SubscribeEvent
        public static void dragon(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Grapple.dragon", () -> dragon$(e)); }
        static void dragon$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide) return;
            long now = d.level().getGameTime();
            // killed: those who fought it are told; in the air it falls (as fast as anything falls) spinning like one
            // beaten in a hold, and lies where it lands
            if (d.isModelDead()) {
                if (DEAD.add(d)) { announceDeath(d); XP_LEFT.put(d, deathXp(d)); }
                Integer xp = XP_LEFT.get(d);
                if (xp != null && xp > 0 && d.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                    // like the ender dragon: a stream of experience pours out of the body for a few seconds
                    int part = Math.min(xp, Math.max(1, deathXp(d) / 60));
                    Vec3 c = d.position().add((d.getRandom().nextDouble() - 0.5) * d.getBbWidth(), d.getBbHeight() * 0.6, (d.getRandom().nextDouble() - 0.5) * d.getBbWidth());
                    net.minecraft.world.entity.ExperienceOrb.award(sl, c, part);
                    if (xp - part <= 0) XP_LEFT.remove(d); else XP_LEFT.put(d, xp - part);
                }
                if (!d.onGround() && !d.isInWater()) {
                    if (!TUMBLE.containsKey(d) && !locked(d)) knockDown(d);
                    d.setFlying(false); d.setHovering(false);
                    Vec3 v = d.getDeltaMovement();
                    double vy = Math.max(-2.5, Math.min(v.y, 0) - 0.08) * 0.98;
                    d.setDeltaMovement(v.x * 0.9, vy, v.z * 0.9);
                    d.move(net.minecraft.world.entity.MoverType.SELF, d.getDeltaMovement());
                }
            } else DEAD.remove(d);
            // knocked out of the sky: it falls all the way (Acts stuns it where it lands)
            Long fell = TUMBLE.get(d);
            if (fell != null) {
                if (now - fell > Num.queda_derrubado_max) TUMBLE.remove(d);
                else if (!locked(d)) { d.setFlying(false); d.setHovering(false); }
            }
            if (d.tickCount % 20 == 5) Goals.Flee.chase(d);
            if (d.tickCount % 10 == 3) rematch(d, now);
            // wild (and riderless) dragons fighting in the air seize each other now and then
            if (d.tickCount % 10 == 0 && !ridden(d) && d.getTarget() instanceof EntityDragonBase t && d.getRandom().nextInt(Math.max(1, Num.ia_agarrar_chance)) == 0) {
                if (pairOf(t) != null && !locked(d) && (d.isFlying() || d.isHovering()) && d.distanceTo(t) < reach(d, t) * Num.terceiro_alcance_mult) join(d, t);   // its quarry is locked with another: it clings on too
                else if (canSeize(d, t)) start(d, t, 2);
                else if ((d.isFlying() || d.isHovering()) && t.distanceTo(d) < reach(d, t) + 2 && Talons.snatchable(d, t)) Talons.take(d, t);   // a much smaller one: in the talons
            }
        }
    }
}
