package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import com.github.alexthe666.iceandfire.entity.util.DragonUtils;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Fighting from a dragon's back (the rider's clicks, Controls on the client):
 * - on the ground: click = bite; double click = seize and shake; hold = wing buffet ahead (knocks back), or with the
 *   right button held and looking back, a sweep of the tail;
 * - in the air: click = rake with the hind claws; hold close to another flying dragon = seize it (Grapple).
 * Each blow lands when the animation's strike does. A small dragon strikes more often; a creature far smaller than
 * the dragon dies of one blow (not players). Every blow costs stamina.
 */
public final class Combat {
    private Combat() {}

    public static final int CLICK = 0, DOUBLE = 1, HOLD = 2, HOLD_BACK = 3, GRAPPLE_BITE = 4, GRAPPLE_LET_GO = 5;

    public record Input(int action) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "combat"));
        public static final StreamCodec<ByteBuf, Input> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Input::action, Input::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToServer(Input.TYPE, Input.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer sp && sp.getVehicle() instanceof EntityDragonBase d && !d.getPassengers().isEmpty() && d.getPassengers().get(0) == sp)
                    input(d, sp, p.action());
            }));
        }
    }

    // ---------------------------------------------------------------- blows that land later (on the animation's strike)
    private record Later(long at, EntityDragonBase d, Consumer<EntityDragonBase> blow) {}
    private static final List<Later> LATER = new ArrayList<>();
    public static void later(EntityDragonBase d, float seconds, Consumer<EntityDragonBase> blow) { LATER.add(new Later(d.level().getGameTime() + Math.round(seconds * 20), d, blow)); }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Armour {
        /** a dragon's blow (bite, claws, breath, its own attacks) on another dragon: armour by its tier only, not vanilla's */
        @SubscribeEvent
        public static void dragonOnDragon(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) { dev.iafvivo.Safe.run("Combat.dragonOnDragon", () -> dragonOnDragon$(e)); }
        static void dragonOnDragon$(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
            if (!(e.getEntity() instanceof EntityDragonBase v) || v.level().isClientSide) return;
            if (!(e.getSource().getEntity() instanceof EntityDragonBase att) || att == v) return;
            if (Roars.mate(att) == v) { e.setCanceled(true); return; }      // pairs never hurt each other (breath, claws, anything)
            e.addReductionModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ARMOR, (c, r) -> 0f);
            e.setAmount(e.getAmount() * (1f - armourCut(v)));
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(ServerTickEvent.Post e) { dev.iafvivo.Safe.run("Combat.tick", () -> tick$(e)); }
        static void tick$(ServerTickEvent.Post e) {
            for (int i = LATER.size() - 1; i >= 0; i--) {
                Later l = LATER.get(i);
                if (!l.d().isAlive() || l.d().isRemoved()) { LATER.remove(i); continue; }
                if (l.d().level().getGameTime() >= l.at()) { LATER.remove(i); l.blow().accept(l.d()); }
            }
            Shake.tick();
        }
    }

    static final java.util.Map<EntityDragonBase, Long> READY = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    /** ticks between blows: a small dragon strikes more often */
    static int cooldown(EntityDragonBase d) { return Mth.clamp(Math.round(Num.recarga_base + Num.recarga_por_tamanho * Stride.size(d)), Num.recarga_min, Num.recarga_max); }

    static void input(EntityDragonBase d, ServerPlayer rider, int action) {
        if (action >= GRAPPLE_BITE) { Grapple.input(d, rider, action); return; }
        if (Grapple.locked(d) || Talons.holding(d) || Acts.locked(d) || d.isSleeping()) return;
        // aimed at its own pair: it won't
        if (Lock.target(d) != null && Lock.target(d) == Roars.mate(d)) {
            Acts.play(d, Acts.REFUSE, 0, 40);
            rider.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.mate.refuse", d.getDisplayName()), true);
            return;
        }
        long now = d.level().getGameTime();
        Long ready = READY.get(d);
        if (ready != null && now < ready) return;
        boolean air = d.isFlying() || d.isHovering();
        float cost = air ? (action == HOLD || action == HOLD_BACK ? Num.estamina_segurar_ar : Num.estamina_garras_ar) : switch (action) { case DOUBLE -> Num.estamina_sacudir; case HOLD -> Num.estamina_asa; case HOLD_BACK -> Num.estamina_rabada; default -> Num.estamina_mordida; };
        if (!Ride.spend(d, cost)) { rider.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.hud.tired"), true); return; }
        READY.put(d, now + cooldown(d) + (action == DOUBLE ? Num.recarga_extra_sacudir : 0));
        if (air) {
            if (Lock.target(d) instanceof EntityDragonBase t && Grapple.locked(t) && Grapple.partner(t) != null && Grapple.partner(t) != d
                    && d.distanceTo(t) < Grapple.reach(d, t) * Num.terceiro_alcance_mult && Grapple.join(d, t)) return;   // the one locked on is in a hold: cling on too
            if (Grapple.tryStart(d, rider)) return;                  // a flying dragon its size in reach: straight into the hold
            Acts.play(d, Acts.CLAWS, 0, 0);
            // the talons: what is too small to wrestle (and too big to die of it) is taken and carried off; the rest is raked
            later(d, 0.6f, x -> { if (!Talons.grab(x)) strike(x, front(x, Num.garras_ar_alcance, Num.garras_ar_largura).move(0, -x.getBbHeight() * 0.4, 0), Num.garras_ar_dano, Num.garras_ar_empurrao, Num.garras_ar_ergue); });
            return;
        }
        act(d, action);
    }

    /** a blow on the ground, the rider's or its own (the dragon's own fight: see Brawl) */
    static void act(EntityDragonBase d, int action) {
        switch (action) {
            case DOUBLE -> { Acts.play(d, Acts.SHAKE, 0, 0); later(d, 0.45f, Shake::seize); }
            case HOLD -> { Acts.play(d, Acts.WINGS, 0, 0); later(d, 0.76f, x -> strike(x, front(x, Tune.of(x, "asa_alcance", Num.asa_alcance), Tune.of(x, "asa_largura", Num.asa_largura)), Tune.of(x, "asa_dano", Num.asa_dano), Num.asa_empurrao, Num.asa_ergue)); }
            case HOLD_BACK -> { Acts.play(d, Acts.TAIL, 0, 0); later(d, 0.7f, Combat::tailSweep); }
            default -> {
                // whatever the neck can reach, high or low: the head goes to it (the client aims the jaws) and the bite lands on it
                LivingEntity t = biteTarget(d, Num.mordida_alcance);
                Acts.play(d, Acts.BITE, 0, 0, t);
                later(d, 0.38f, x -> {
                    if (t != null && t.isAlive() && inNeckReach(x, t, Num.mordida_alcance)) strike(x, t.getBoundingBox().inflate(0.6), Tune.of(x, "mordida_dano", Num.mordida_dano), Num.mordida_empurrao, Num.mordida_ergue);
                    else strike(x, head(x, Num.mordida_alcance), Tune.of(x, "mordida_dano", Num.mordida_dano), Num.mordida_empurrao, Num.mordida_ergue);
                });
            }
        }
    }

    // ---------------------------------------------------------------- where blows land
    static float bpu(EntityDragonBase d) { return d.getRenderSize() / 3f / 16f; }
    static Vec3 fwd(EntityDragonBase d) { return Vec3.directionFromRotation(0, d.yBodyRot); }
    /** a box at the head (scale: how far out) */
    static AABB head(EntityDragonBase d, float reach) {
        float b = bpu(d);
        Vec3 c = d.position().add(fwd(d).scale(29 * b * reach)).add(0, (Hitbox.GROUND - 11.3f) * b, 0);
        double r = Math.max(1.6, 9 * b);                                // generous: the jaws reach round what is in front
        return new AABB(c, c).inflate(r, r * 1.2, r);
    }
    /** how far the head gets from the chest with the neck stretched, any way it bends (blocks) */
    static double neckReach(EntityDragonBase d, float reach) { float b = bpu(d); return 29 * b * reach + Math.max(1.6, 9 * b); }
    /** within the neck's reach: in front (or under its chest), from the ground at its feet up to the head held high */
    static boolean inNeckReach(EntityDragonBase d, LivingEntity t, float reach) {
        double r = neckReach(d, reach), half = t.getBbWidth() * 0.5;
        AABB tb = t.getBoundingBox();
        Vec3 to = tb.getCenter().subtract(d.position());
        double h = to.horizontalDistance();
        if (h - half > r) return false;
        if (h > d.getBbWidth() * 0.5 + half + 0.5 && to.multiply(1, 0, 1).normalize().dot(fwd(d)) < 0.15) return false;   // not behind or beside it
        double headUp = (Hitbox.GROUND - 11.3f) * bpu(d);                  // the head's height standing
        return tb.maxY >= d.getY() - 1.0 && tb.minY <= d.getY() + headUp + r * 0.75;
    }
    /** what a bite goes for: the one locked on if the neck reaches it, else the nearest thing it reaches */
    static LivingEntity biteTarget(EntityDragonBase d, float reach) {
        if (Lock.target(d) instanceof LivingEntity l && foe(d, l) && inNeckReach(d, l, reach)) return l;
        double r = neckReach(d, reach);
        Vec3 head = d.position().add(fwd(d).scale(r * 0.6)).add(0, (Hitbox.GROUND - 11.3f) * bpu(d), 0);
        LivingEntity best = null; double bd = Double.MAX_VALUE;
        for (LivingEntity t : foes(d, d.getBoundingBox().inflate(r + 2, r + 2, r + 2))) {
            if (!inNeckReach(d, t, reach)) continue;
            double k = t.getBoundingBox().getCenter().distanceToSqr(head);
            if (k < bd) { bd = k; best = t; }
        }
        return best;
    }
    /** a wide box ahead of the chest (the wings' claws), reach in body lengths */
    static AABB front(EntityDragonBase d, float reach, float wide) {
        float b = bpu(d);
        Vec3 c = d.position().add(fwd(d).scale(30 * b * reach)).add(0, 10 * b, 0);
        double r = Math.max(1.5, 14 * b * wide);
        return new AABB(c, c).inflate(r, Math.max(1.5, 10 * b), r);
    }

    static boolean foe(EntityDragonBase d, Entity e) {
        if (e == d || e instanceof EntityMutlipartPart || !(e instanceof LivingEntity l) || !l.isAlive()) return false;
        if (d.hasPassenger(e) || e == d.getOwner() || DragonUtils.hasSameOwner(d, e)) return false;
        if (e == Roars.mate(d)) return false;                              // never its own pair
        return !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }
    static List<LivingEntity> foes(EntityDragonBase d, AABB box) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : d.level().getEntities(d, box)) {
            Entity t = e instanceof EntityMutlipartPart p ? p.getParent() : e;   // a dragon's part: its dragon
            if (t instanceof LivingEntity l && foe(d, l) && !out.contains(l)) out.add(l);
        }
        return out;
    }

    /** much smaller than the dragon (not a player): one blow kills it */
    static boolean fatal(EntityDragonBase d, LivingEntity t) {
        if (t instanceof Player || d.getDragonStage() < Num.mata_num_golpe_estagio_min) return false;
        double mine = d.getBbWidth() * d.getBbWidth() * d.getBbHeight(), its = t.getBbWidth() * t.getBbWidth() * t.getBbHeight();
        return its * Num.mata_num_golpe_volume < mine;
    }

    /**
     * Between dragons the size difference decides: two of a size wear each other down slowly (fights last), a much
     * bigger one hits far harder than a smaller one can hit back
     */
    public static float vsDragon(EntityDragonBase att, LivingEntity t) {
        if (!(t instanceof EntityDragonBase o)) return 1f;
        float r = Mth.clamp(Stride.size(att) / Math.max(0.3f, Stride.size(o)), Num.dragao_dano_razao_min, Num.dragao_dano_razao_max);
        return Num.dragao_dano_mult * (float) Math.pow(r, Num.dragao_dano_expoente);
    }

    /**
     * What its armour spares a dragon from another dragon's blows: only the armour it wears (not its own hide) counts,
     * and never more than a third, so two armoured dragons still fight a fair, long fight
     */
    public static float armourCut(EntityDragonBase d) {
        var a = d.getAttribute(Attributes.ARMOR);
        if (a == null) return 0f;
        double worn = Math.max(0, d.getArmorValue() - a.getBaseValue());
        return (float) Mth.clamp(worn * Num.armadura_corte_por_ponto, 0, Num.armadura_corte_max);
    }
    static float damage(EntityDragonBase d) {
        var a = d.getAttribute(Attributes.ATTACK_DAMAGE);
        return (a != null ? (float) a.getValue() : Num.dano_sem_atributo_base + Num.dano_sem_atributo_por_estagio * d.getDragonStage()) * Num.dano_mult_geral;
    }

    static void hit(EntityDragonBase d, LivingEntity t, float mul, double knock, double lift, Vec3 dir) {
        hit(d, t, mul, knock, lift, dir, false);
    }
    /** held: the blow never kills (it dies when it is thrown, not in the jaws before the shake) */
    static void hit(EntityDragonBase d, LivingEntity t, float mul, double knock, double lift, Vec3 dir, boolean held) {
        float dmg = damage(d) * mul * vsDragon(d, t);
        if (fatal(d, t)) dmg = Math.max(dmg, t.getHealth() + t.getAbsorptionAmount() + 1f);
        if (held) dmg = Math.min(dmg, t.getHealth() + t.getAbsorptionAmount() - 1f);
        if (dmg > 0f) {
            if (held) t.invulnerableTime = 0;
            t.hurt(d.damageSources().mobAttack(d), dmg);
        }

        if (knock > 0) {
            Vec3 k = dir.multiply(1, 0, 1).normalize().scale(knock);
            t.push(k.x, lift, k.z);
            t.hurtMarked = true;
        }
    }

    /** whatever is in the box: hit, knocked away from the dragon */
    static void strike(EntityDragonBase d, AABB box, float mul, double knock, double lift) {
        List<LivingEntity> hit = foes(d, box);
        for (LivingEntity t : hit) hit(d, t, mul, knock, lift, t.position().subtract(d.position()));
        if (!hit.isEmpty()) d.level().playSound(null, d.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 1.5f, 0.6f);
    }

    /** the tail sweeps round behind: everything within its length, behind the hips, flung sideways */
    static void tailSweep(EntityDragonBase d) {
        float b = bpu(d);
        double len = Tune.of(d, "rabada_comprimento", Num.rabada_comprimento) * b;
        Vec3 f = fwd(d), c = d.position();
        AABB box = new AABB(c, c).inflate(len, Math.max(2, 8 * b), len);
        for (LivingEntity t : foes(d, box)) {
            Vec3 to = t.position().subtract(c);
            double dist = to.horizontalDistance();
            if (dist > len || dist < 1e-3 || to.multiply(1, 0, 1).normalize().dot(f) > -0.2) continue;   // behind only
            Vec3 side = new Vec3(-f.z, 0, f.x);
            hit(d, t, Tune.of(d, "rabada_dano", Num.rabada_dano), Num.rabada_empurrao, Num.rabada_ergue, side.scale(Math.signum(to.dot(side)) == 0 ? 1 : Math.signum(to.dot(side))));
        }
        d.level().playSound(null, d.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 2f, 0.5f);
    }

    // ---------------------------------------------------------------- seize and shake
    static final class Shake {
        static final class Held {
            final EntityDragonBase d; final LivingEntity t; final long start; float spared;
            Held(EntityDragonBase d, LivingEntity t, long start) { this.d = d; this.t = t; this.start = start; }
            EntityDragonBase d() { return d; } LivingEntity t() { return t; } long start() { return start; }
            float spared() { return spared; } void spare(float m) { spared += m; }
        }
        static final List<Held> HELD = new ArrayList<>();

        static void seize(EntityDragonBase d) {
            LivingEntity best = null; double bd = Double.MAX_VALUE;
            for (LivingEntity t : foes(d, head(d, Num.sacudir_alcance))) {
                if (t.getBbWidth() * t.getBbHeight() > d.getBbWidth() * d.getBbHeight() * Num.sacudir_tamanho_max) continue;   // too big to shake
                double dd = t.distanceToSqr(d);
                if (dd < bd) { bd = dd; best = t; }
            }
            if (best == null) return;
            float full = damage(d) * vsDragon(d, best) * (best instanceof EntityDragonBase o ? 1f - armourCut(o) : 1f);
            Held h = new Held(d, best, d.level().getGameTime());
            if (full >= best.getHealth() + best.getAbsorptionAmount()) h.spare(1.0f);   // a killing bite: it dies once thrown
            hit(d, best, 1.0f, 0, 0, Vec3.ZERO, true);              // in the jaws: shaken first, whatever the bite would do
            HELD.add(h);
            Ragdoll.send(best, 44, true);
        }

        static void tick() {
            for (int i = HELD.size() - 1; i >= 0; i--) {
                Held h = HELD.get(i);
                long t = h.d().level().getGameTime() - h.start();
                if (!h.d().isAlive() || !h.t().isAlive() || t > Num.sacudir_duracao) {
                    HELD.remove(i);
                    if (h.t().isAlive()) {       // thrown aside, limp: the bite's full weight now (what was spared in the jaws too)
                        Vec3 f = fwd(h.d());
                        h.t().push(-f.z * Num.sacudir_arremesso + f.x * 0.6, Num.sacudir_arremesso_ergue, f.x * Num.sacudir_arremesso + f.z * 0.6);
                        h.t().hurtMarked = true;
                        Ragdoll.send(h.t(), 50, false);
                        h.t().invulnerableTime = 0;
                        hit(h.d(), h.t(), 1.0f + h.spared(), 0, 0, Vec3.ZERO);
                    }
                    continue;
                }
                // held in the jaws, swung side to side
                float b = bpu(h.d());
                Vec3 f = fwd(h.d()), side = new Vec3(-f.z, 0, f.x);
                double swing = Math.sin(t * 0.9) * 6 * b;
                Vec3 at = h.d().position().add(f.scale(27 * b)).add(side.scale(swing)).add(0, (Hitbox.GROUND - 13f) * b - h.t().getBbHeight() * 0.5, 0);
                h.t().teleportTo(at.x, at.y, at.z);
                h.t().setDeltaMovement(Vec3.ZERO);
                h.t().fallDistance = 0;
                if (t % Num.sacudir_intervalo == Num.sacudir_intervalo / 2) {
                    float before = h.t().getHealth();
                    hit(h.d(), h.t(), Num.sacudir_dano, 0, 0, Vec3.ZERO, true);
                    if (h.t().getHealth() >= before - 0.01f) h.spare(0.6f);   // would have killed it: owed at the throw
                }
            }
        }
    }
}
