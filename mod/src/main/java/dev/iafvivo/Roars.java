package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Roars from a dragon's back (keys 1 to 4):
 * 1 far roar: heard far off; the rider sees every other player within ~10 chunks outlined for a while.
 * 2 gentle roar: a dragon of the other sex close by answers; they become a pair (one nest; when one is stroked the
 *   other is glad too).
 * 3 challenge: the dragon locked on (Z) answers if it has the size and the heart for it; both climb high and then
 *   lock together in the air (Grapple). If it hasn't, it backs off.
 * 4 cry of fear / pain: a dragon after you (or locked with you) may spare you and turn away.
 */
public final class Roars {
    private Roars() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, IafVivo.MODID);
    static DeferredHolder<SoundEvent, SoundEvent> sound(String n) {
        return SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, n)));
    }
    /** a call in three voices: a young dragon's is higher and thinner (same length, the animations are timed to it), an adult's deep */
    public record Voice(DeferredHolder<SoundEvent, SoundEvent> adult, DeferredHolder<SoundEvent, SoundEvent> teen, DeferredHolder<SoundEvent, SoundEvent> child) {
        public SoundEvent of(EntityDragonBase d) {
            int st = d.getDragonStage();
            return (st >= 4 ? adult : st == 3 ? teen : child).get();
        }
    }
    static Voice voice(String n) { return new Voice(sound(n), sound(n + "_teen"), sound(n + "_child")); }
    public static final Voice FAR = voice("roar_far"), GENTLE = voice("roar_gentle"), GENTLE_ANSWER = voice("roar_gentle_answer"),
            CHALLENGE = voice("roar_challenge"), CHALLENGE_ANSWER = voice("roar_challenge_answer"), FEAR = voice("roar_fear"), WARN = voice("growl_warn"),
            ASK = voice("ask");
    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE = sound("fire_burst");

    public static final int K_FAR = 0, K_GENTLE = 1, K_CHALLENGE = 2, K_FEAR = 3;

    public record Roar(int kind) implements CustomPacketPayload {
        public static final Type<Roar> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "roar"));
        public static final StreamCodec<ByteBuf, Roar> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Roar::kind, Roar::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** server -> the far roarer: these players stand out for so many ticks */
    public record Glow(List<Integer> ids, int ticks) implements CustomPacketPayload {
        public static final Type<Glow> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "glow"));
        public static final StreamCodec<ByteBuf, Glow> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Glow::ids, ByteBufCodecs.VAR_INT, Glow::ticks, Glow::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            var r = e.registrar("1");
            r.playToServer(Roar.TYPE, Roar.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp && sp.getVehicle() instanceof EntityDragonBase d
                        && !d.getPassengers().isEmpty() && d.getPassengers().get(0) == sp) roar(d, sp, p.kind());
            }));
            r.playToClient(Glow.TYPE, Glow.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.Outline.show(p.ids(), p.ticks())));
        }
    }

    private static final Map<EntityDragonBase, Long> READY = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    static void play(EntityDragonBase at, Voice v, float vol, float pitch) {
        int st = at.getDragonStage();
        float k = st >= 4 ? 1f : st == 3 ? 0.75f : 0.5f;                 // a young one isn't as loud either
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), v.of(at), SoundSource.HOSTILE, vol * k, pitch);
    }
    /** within its age's voice, a little lower the further it has grown */
    static float pitchOf(EntityDragonBase d) {
        return switch (Math.max(1, Math.min(5, d.getDragonStage()))) { case 1 -> 1.06f; case 2 -> 0.96f; case 3 -> 1.0f; case 4 -> 1.03f; default -> 0.93f; };
    }
    static void say(Player p, String key, Object... args) { p.displayClientMessage(Component.translatable(key, args), true); }

    static void roar(EntityDragonBase d, ServerPlayer rider, int kind) {
        long now = d.level().getGameTime();
        Long ready = READY.get(d);
        if (ready != null && now < ready || Acts.stunned(d)) return;
        READY.put(d, now + (kind == K_FAR || kind == K_CHALLENGE ? 100 : kind == K_FEAR ? 70 : 60));   // not before the last one has finished
        switch (kind) {
            case K_FAR -> {
                play(d, FAR, 6f, pitchOf(d));
                Acts.play(d, Acts.ROAR_FAR, 0, 0);
                List<Integer> ids = new ArrayList<>();
                for (Player o : d.level().players())
                    if (o != rider && !o.isSpectator() && o.distanceToSqr(d) < 160 * 160) ids.add(o.getId());
                PacketDistributor.sendToPlayer(rider, new Glow(ids, 240));
                if (!ids.isEmpty()) say(rider, "iafvivo.roar.far_found", ids.size());
            }
            case K_GENTLE -> { play(d, GENTLE, 2f, pitchOf(d)); Acts.play(d, Acts.ROAR_GENTLE, 0, 0, mate(d)); Combat.later(d, 1.2f, x -> gentle(x, rider)); }
            case K_CHALLENGE -> {
                play(d, CHALLENGE, 5f, pitchOf(d));
                Acts.play(d, Acts.ROAR_CHALLENGE, 0, 0, Lock.target(d));
                thuds(d);
                Combat.later(d, 1.4f, x -> challenge(x, rider));
            }
            default -> {
                LivingEntity after = null;
                for (EntityDragonBase o : d.level().getEntitiesOfClass(EntityDragonBase.class, d.getBoundingBox().inflate(64)))
                    if (o != d && (o.getTarget() == d || o.getTarget() == rider)) { after = o; break; }
                play(d, FEAR, 3f, pitchOf(d) * 1.05f);
                Acts.play(d, Acts.ROAR_FEAR, 0, 0, after != null ? after : Lock.target(d));
                fear(d, rider);
            }
        }
    }

    /** the challenge's two wing slams (TUM): dust where the wings hit the ground ahead (its breath leaves the mouth, client) */
    static void thuds(EntityDragonBase d) {
        for (float at : new float[]{1.15f, 2.5f}) Combat.later(d, at, x -> {
            if (!(x.level() instanceof net.minecraft.server.level.ServerLevel sl) || !x.onGround()) return;
            float b = x.getRenderSize() / 3f / 16f;
            var f = net.minecraft.world.phys.Vec3.directionFromRotation(0, x.yBodyRot);
            var side = new net.minecraft.world.phys.Vec3(-f.z, 0, f.x);
            for (int s = -1; s <= 1; s += 2) {
                var p = x.position().add(f.scale(22 * b)).add(side.scale(s * 28 * b));
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, p.x, p.y + 0.1, p.z, 10, 0.5 + b * 2, 0.05, 0.5 + b * 2, 0.02);
            }
            sl.playSound(null, x.getX(), x.getY(), x.getZ(), net.minecraft.sounds.SoundEvents.GENERIC_BIG_FALL, net.minecraft.sounds.SoundSource.HOSTILE, 3f, 0.5f);
            sl.playSound(null, x.getX(), x.getY(), x.getZ(), net.minecraft.sounds.SoundEvents.RAVAGER_STEP, net.minecraft.sounds.SoundSource.HOSTILE, 3f, 0.5f);
        });
    }

    // ---------------------------------------------------------------- 2: a pair
    static void gentle(EntityDragonBase d, ServerPlayer rider) {
        EntityDragonBase mate = mate(d);
        if (mate == null && Pair.mateId(d) != null) { say(rider, "iafvivo.roar.no_mate"); return; }   // its partner is out of reach: no new one
        if (mate == null) {                     // its partner answers wherever it is (if loaded); no partner: one close by
            double best = Double.MAX_VALUE;
            for (EntityDragonBase o : d.level().getEntitiesOfClass(EntityDragonBase.class, d.getBoundingBox().inflate(32))) {
                if (o == d || !o.isAlive() || o.isMale() == d.isMale() || o.isBaby() || o.isModelDead()) continue;
                if (o.isTame() && !rider.getUUID().equals(o.getOwnerUUID())) continue;     // someone else's: not yours to pair
                if (Pair.mateId(o) != null && !Pair.mateId(o).equals(d.getUUID())) continue;   // already someone's
                double dd = o.distanceToSqr(d);
                if (dd < best) { best = dd; mate = o; }
            }
        }
        if (mate == null) { say(rider, "iafvivo.roar.no_mate"); return; }
        play(mate, GENTLE_ANSWER, 2f, pitchOf(mate));
        Acts.play(mate, Acts.ROAR_GENTLE, 0, 0, d);
        if (mate(d) != mate) {
            pair(d, mate);
            say(rider, "iafvivo.roar.paired", d.getDisplayName(), mate.getDisplayName());
        } else if (mate.distanceTo(d) < Num.par_chamado_raio && !mate.isSleeping() && !(mate.isTame() && mate.isOrderedToSit())) {
            Pair.callAlong(mate);                            // ridden past its partner: the partner comes along for a while
            say(rider, "iafvivo.roar.follow", mate.getDisplayName());
        }
    }
    static CompoundTag tag(EntityDragonBase d) { return Orders.tag(d); }
    /** its partner, if close enough to be loaded */
    public static EntityDragonBase mate(EntityDragonBase d) {
        CompoundTag t = tag(d);
        if (!t.hasUUID("mate") || !(d.level() instanceof net.minecraft.server.level.ServerLevel sl)) return null;
        return sl.getEntity(t.getUUID("mate")) instanceof EntityDragonBase m && m.isAlive() ? m : null;
    }
    static void pair(EntityDragonBase a, EntityDragonBase b) {
        tag(a).putUUID("mate", b.getUUID()); tag(b).putUUID("mate", a.getUUID());
        // one nest: the one that has it shares it
        if (a.hasHomePosition && !b.hasHomePosition) { b.homePos = a.homePos; b.hasHomePosition = true; }
        else if (b.hasHomePosition && !a.hasHomePosition) { a.homePos = b.homePos; a.hasHomePosition = true; }
        for (EntityDragonBase x : new EntityDragonBase[]{a, b}) Acts.play(x, Acts.STROKE, 0, 0);
    }
    /** stroked: its partner close by is glad too */
    public static void strokedMate(EntityDragonBase d) {
        EntityDragonBase m = mate(d);
        if (m != null && m.distanceToSqr(d) < 32 * 32 && !m.isSleeping()) {
            play(m, GENTLE_ANSWER, 1.2f, pitchOf(m));
            Acts.play(m, Acts.STROKE, 0, 200);
        }
    }

    // ---------------------------------------------------------------- 3: the challenge
    static void challenge(EntityDragonBase d, ServerPlayer rider) {
        LivingEntity t = Lock.target(d);
        if (!(t instanceof EntityDragonBase o) || !o.isAlive() || o.distanceToSqr(d) > 96 * 96) { say(rider, "iafvivo.roar.no_rival"); return; }
        if (o.isTame() && rider.getUUID().equals(o.getOwnerUUID())) { say(rider, "iafvivo.roar.no_rival"); return; }
        if (o == mate(d)) { say(rider, "iafvivo.mate.refuse", d.getDisplayName()); Acts.play(d, Acts.REFUSE, 0, 40); return; }
        if (Acts.stunned(o) || Acts.locked(o) || Grapple.tumbling(o) >= 0 || o.isModelDead()) { say(rider, "iafvivo.roar.rival_down", o.getDisplayName()); return; }
        boolean brave = !o.isBaby() && Stride.size(o) >= Stride.size(d) * 0.6f && o.getHealth() > o.getMaxHealth() * 0.4f;
        if (!brave) {
            Goals.Flee.from(o, d, 900);
            say(rider, "iafvivo.roar.backs_off", o.getDisplayName());
            return;
        }
        play(o, CHALLENGE_ANSWER, 5f, pitchOf(o));
        Acts.play(o, Acts.ROAR_CHALLENGE, 0, 0, d);
        thuds(o);
        o.setTarget(d);
        if (!Grapple.duel(d, o)) say(rider, "iafvivo.roar.no_rival");
        else say(rider, "iafvivo.roar.accepted", o.getDisplayName());
    }

    // ---------------------------------------------------------------- 4: spared
    private static final Map<LivingEntity, Object[]> SPARED = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // {dragon, rider, until}

    /**
     * Giving up a duel (the lock let go while circling): the cry of fear, shrinking back, and the rival may spare you
     * (45%, then it runs off and leaves you be) or not (it stays after you).
     */
    public static void yieldTo(EntityDragonBase d, ServerPlayer rider, EntityDragonBase rival) {
        READY.put(d, d.level().getGameTime() + 70);
        play(d, FEAR, 3f, pitchOf(d) * 1.05f);
        Acts.play(d, Acts.ROAR_FEAR, 0, 0, rival);
        if (rival.isAlive() && !Goals.Flee.fleeing(rival)) rival.setTarget(d);     // it was after you: the cry is for it
        fear(d, rider);
        if (!SPARED.containsKey(rival)) say(rider, "iafvivo.roar.not_spared", rival.getDisplayName());
    }

    /** 45% each dragon after you lets you be; locked in a hold it does nothing (it works again once you have fallen) */
    static void fear(EntityDragonBase d, ServerPlayer rider) {
        if (Grapple.locked(d)) { say(rider, "iafvivo.roar.fear_useless"); return; }
        long now = d.level().getGameTime();
        int spared = 0;
        for (EntityDragonBase o : d.level().getEntitiesOfClass(EntityDragonBase.class, d.getBoundingBox().inflate(64))) {
            if (o == d || Grapple.locked(o)) continue;
            boolean after = o.getTarget() == d || o.getTarget() == rider || o == Lock.target(d);
            if (!after || o.getRandom().nextFloat() >= 0.45f) continue;
            SPARED.put(o, new Object[]{d, rider, now + 1200});
            o.setTarget(null);
            Goals.Flee.from(o, d, 600);
            spared++;
        }
        if (spared > 0) say(rider, "iafvivo.roar.spared");
    }

    // ---------------------------------------------------------------- a wild partner of your dragon
    /**
     * Your dragon's wild partner leaves you alone, but it won't put up with you: hurt it and it growls at you (once
     * for each time); the third time it goes for you, your dragon stands up for you with a roar (they don't fight),
     * the pair is over and the wild one flies off and is gone.
     */
    static EntityDragonBase tamedMate(EntityDragonBase wild) {
        EntityDragonBase m = wild.isTame() ? null : mate(wild);
        return m != null && m.isTame() ? m : null;
    }
    static boolean yours(EntityDragonBase tamed, Entity e) {
        if (e == null) return false;
        if (e == tamed || e == tamed.getOwner()) return true;
        if (e instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame() && tamed.getOwnerUUID() != null && tamed.getOwnerUUID().equals(t.getOwnerUUID())) return true;
        return e instanceof EntityDragonBase x && !x.getPassengers().isEmpty() && x.getPassengers().get(0) == tamed.getOwner();
    }
    private static final Map<EntityDragonBase, Long> FURIOUS = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<EntityDragonBase, Long> GONE = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    static void unpair(EntityDragonBase a, EntityDragonBase b) {
        tag(a).remove("mate");
        if (b != null) tag(b).remove("mate");
    }

    static void hurtWildMate(EntityDragonBase wild, Entity by) {
        EntityDragonBase m = tamedMate(wild);
        if (m == null || !yours(m, by)) return;
        int n = tag(wild).getInt("grudge") + 1;
        tag(wild).putInt("grudge", n);
        Player owner = m.getOwner() instanceof Player p ? p : null;
        if (n < 3) {
            play(wild, WARN, 3f, pitchOf(wild));
            Acts.play(wild, Acts.ROAR_FEAR, 0, 0, owner);
            if (owner != null) say(owner, "iafvivo.mate.warn", wild.getDisplayName(), n);
            return;
        }
        // the third time: it goes for you; your dragon stands up for you; the pair is over
        play(wild, CHALLENGE_ANSWER, 5f, pitchOf(wild));
        Acts.play(wild, Acts.ROAR_CHALLENGE, 0, 0, owner);
        FURIOUS.put(wild, wild.level().getGameTime() + 60);
        if (owner != null) { wild.setTarget(owner); say(owner, "iafvivo.mate.furious", wild.getDisplayName()); }
        Combat.later(m, 1.6f, x -> {
            if (!wild.isAlive()) return;
            play(x, CHALLENGE, 4f, pitchOf(x));
            Acts.play(x, Acts.ROAR_CHALLENGE, 0, 0, wild);
            FURIOUS.remove(wild);
            wild.setTarget(null);
            unpair(wild, x);
            tag(wild).remove("grudge");
            Goals.Flee.from(wild, x);
            GONE.put(wild, wild.level().getGameTime());
            if (x.getOwner() instanceof Player p) say(p, "iafvivo.mate.lost", wild.getDisplayName());
        });
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        /** a dragon that spared you leaves you (and your dragon) alone a while */
        @SubscribeEvent
        public static void target(LivingChangeTargetEvent e) { dev.iafvivo.Safe.run("Roars.target", () -> target$(e)); }
        static void target$(LivingChangeTargetEvent e) {
            LivingEntity nt = e.getNewAboutToBeSetTarget();
            // running for its life: it goes after nothing
            if (nt != null && e.getEntity() instanceof EntityDragonBase f && !f.level().isClientSide && Goals.Flee.fleeing(f)) { e.setCanceled(true); return; }
            // cowed: never again after what it ran from (or its rider); a hunter that gave up on its quarry leaves it be
            if (nt != null && e.getEntity() instanceof EntityDragonBase f && !f.level().isClientSide
                    && (Goals.Flee.cowedBy(f, nt) || Goals.Flee.gaveUp(f, nt))) { e.setCanceled(true); return; }
            // a wild partner doesn't go after you or yours (unless you have pushed it too far); nor yours after it
            if (nt != null && e.getEntity() instanceof EntityDragonBase w && !w.level().isClientSide) {
                EntityDragonBase m = tamedMate(w);
                Long fur = FURIOUS.get(w);
                boolean furious = fur != null && fur > w.level().getGameTime();
                if (m != null && !furious && yours(m, nt)) { e.setCanceled(true); return; }
                if (w.isTame() && nt instanceof EntityDragonBase o && tamedMate(o) == w) { e.setCanceled(true); return; }
            }
            Object[] s = SPARED.get(e.getEntity());
            if (s == null || e.getNewAboutToBeSetTarget() == null) return;
            if ((long) s[2] < e.getEntity().level().getGameTime()) { SPARED.remove(e.getEntity()); return; }
            if (e.getNewAboutToBeSetTarget() == s[0] || e.getNewAboutToBeSetTarget() == s[1]) e.setCanceled(true);
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class MateEvents {
        /** your dragon, close by, won't let you hurt its partner: the blow doesn't land, it stands between you */
        @SubscribeEvent
        public static void shield(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) { dev.iafvivo.Safe.run("Roars.shield", () -> shield$(e)); }
        static void shield$(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
            if (!(e.getEntity() instanceof EntityDragonBase w) || w.level().isClientSide) return;
            EntityDragonBase m = tamedMate(w);
            if (m == null || m.distanceToSqr(w) > 64 * 64 || !(e.getSource().getEntity() instanceof Player p) || !m.isOwnedBy(p)) return;
            e.setCanceled(true);
            if (w.level().getGameTime() % 10 == 0 || !Acts.locked(m)) {
                Acts.play(m, Acts.REFUSE, 0, 40);
                play(m, WARN, 1.5f, pitchOf(m));
                p.displayClientMessage(Component.translatable("iafvivo.mate.protect", m.getDisplayName(), w.getDisplayName()), true);
            }
        }

        @SubscribeEvent
        public static void hurt(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) { dev.iafvivo.Safe.run("Roars.hurt", () -> hurt$(e)); }
        static void hurt$(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) {
            if (e.getEntity() instanceof EntityDragonBase w && !w.level().isClientSide && !w.isTame() && e.getSource().getEntity() != null)
                hurtWildMate(w, e.getSource().getEntity());
        }
        /** the wild one that left: once no one is near (or a while has passed), it's gone */
        @SubscribeEvent
        public static void tick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Roars.tick", () -> tick$(e)); }
        static void tick$(net.neoforged.neoforge.event.tick.EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase w) || w.level().isClientSide || w.tickCount % 20 != 5) return;
            Long since = GONE.get(w);
            if (since == null) return;
            long t = w.level().getGameTime() - since;
            if (t > 1200 || (t > 100 && w.level().getNearestPlayer(w, 64) == null)) { GONE.remove(w); w.discard(); }
            else if (!(w.isFlying() || w.isHovering()) && w.isAllowedToTriggerFlight()) w.setHovering(true);
        }
    }
}
