package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * A dragon's own fight on the ground, with the rider's blows (Combat): what Ice and Fire's AI leaves out. Ice and
 * Fire keeps its bite and its fire; on top of that, whoever comes round behind it gets the tail, a crowd in front of
 * it gets the wings, and something small in its jaws' reach is seized and shaken. One blow at a time, with the
 * rider's cooldown; none while it is ridden, flying, asleep, busy with something else or reeling.
 */
@EventBusSubscriber(modid = IafVivo.MODID)
public final class Brawl {
    private Brawl() {}

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post e) {
        if (e.getEntity() instanceof EntityDragonBase d && !d.level().isClientSide && d.tickCount % 5 == 0) Safe.run("Brawl.tick", () -> tick$(d));
    }

    static void tick$(EntityDragonBase d) {
        if (!Num.dragao_ia_ataques || d.getDragonStage() < Num.dragao_ia_estagio || d.isModelDead() || !d.isAlive()) return;
        if (d.getControllingPassenger() != null || d.isFlying() || d.isHovering() || d.isSleeping() || !d.onGround()) return;
        if (Acts.locked(d) || Grapple.locked(d) || Talons.holding(d) || Boss.stateOf(d) != Boss.NORMAL) return;
        LivingEntity t = d.getTarget();
        if (t == null || !t.isAlive() || !Combat.foe(d, t)) return;
        long now = d.level().getGameTime();
        Long ready = Combat.READY.get(d);
        if (ready != null && now < ready) return;
        float b = Combat.bpu(d);
        Vec3 f = Combat.fwd(d), to = t.position().subtract(d.position());
        double dist = to.horizontalDistance(), dot = dist < 1e-3 ? 1 : to.multiply(1, 0, 1).normalize().dot(f);
        double tail = Tune.of(d, "rabada_comprimento", Num.rabada_comprimento) * b;
        int action = -1;
        if (dot < -0.3 && dist < tail * 0.9) action = Combat.HOLD_BACK;                                     // behind it: the tail
        else if (dot > 0.3 && Combat.foes(d, Combat.front(d, Tune.of(d, "asa_alcance", Num.asa_alcance), Tune.of(d, "asa_largura", Num.asa_largura))).size() >= 2)
            action = Combat.HOLD;                                                                              // a crowd in front: the wings
        else if (dot > 0.5 && t.getBbHeight() < d.getBbHeight() * 0.45 && Combat.inNeckReach(d, t, Num.mordida_alcance)
                && d.getRandom().nextFloat() < Num.dragao_ia_sacudir_chance) action = Combat.DOUBLE;            // small and in reach: seize and shake
        if (action < 0) return;
        Combat.READY.put(d, now + Math.round(Combat.cooldown(d) * Tune.of(d, "dragao_ia_intervalo", Num.dragao_ia_intervalo)));
        Combat.act(d, action);
    }
}
