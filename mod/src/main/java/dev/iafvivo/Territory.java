package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Wild dragons among themselves:
 * - a grown wild dragon won't have another dragon in its ground: one of a size (or smaller) it takes on, in the air,
 *   as a duel (up circling, then the talons); one much bigger it keeps away from. Its own pair it leaves be.
 * - a wild dragon paired with your dragon is the exception: it puts up with you, your animals and other dragons, and
 *   it stands by your dragon: whatever your dragon fights (or whatever hurt it), it goes for, clinging on in the air
 *   when your dragon is locked in a hold.
 */
public final class Territory {
    private Territory() {}

    private static final Map<EntityDragonBase, Long> LAST = java.util.Collections.synchronizedMap(new WeakHashMap<>());   // last challenge

    static boolean busy(EntityDragonBase d) {
        return !d.isAlive() || d.isModelDead() || d.isSleeping() || Acts.stunned(d) || Acts.locked(d) || Grapple.locked(d) || Grapple.tumbling(d) >= 0;
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Territory.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || d.isTame() || d.tickCount % 20 != 7 || busy(d)) return;
            EntityDragonBase mate = Roars.tamedMate(d);
            if (mate != null) { standBy(d, mate); return; }
            if (d.getDragonStage() < Num.territorio_estagio_min || Goals.Flee.fleeing(d) || d.tickCount % 100 != 7) return;
            long now = d.level().getGameTime();
            Long last = LAST.get(d);
            if (last != null && now - last < Num.territorio_intervalo) return;
            // the nearest other dragon on its ground
            double r = Num.territorio_raio_base + Num.territorio_raio_por_tamanho * Stride.size(d);
            EntityDragonBase own = Roars.mate(d), best = null;
            double bd = r * r;
            for (EntityDragonBase o : d.level().getEntitiesOfClass(EntityDragonBase.class, d.getBoundingBox().inflate(r))) {
                if (o == d || o == own || o.isModelDead() || o.getDragonStage() < 2 || Grapple.locked(o) || Goals.Flee.cowedBy(d, o) || Goals.Flee.gaveUp(d, o)) continue;
                double dd = o.distanceToSqr(d);
                if (dd < bd) { bd = dd; best = o; }
            }
            if (best == null) return;
            LAST.put(d, now);
            float ratio = Stride.size(best) / Math.max(0.3f, Stride.size(d));
            if (ratio > Num.territorio_foge_razao) { Goals.Flee.from(d, best, Num.territorio_foge_ticks); return; }      // far bigger: it keeps out of its way
            d.setTarget(best);
            // one of a size: they take it to the air (up circling, then the talons); a small one is just run off
            if (ratio >= Num.territorio_duelo_razao_min && !busy(best) && Math.sqrt(bd) < Num.territorio_duelo_distancia && d.getRandom().nextFloat() < Num.territorio_duelo_chance) Grapple.duel(d, best);
        }
    }

    /** a wild one paired with your dragon: your dragon's fight is its fight */
    static void standBy(EntityDragonBase w, EntityDragonBase mine) {
        if (!mine.isAlive() || mine.isModelDead() || w.distanceTo(mine) > Num.selvagem_ajuda_distancia) return;
        Entity foe = Grapple.partner(mine);                                     // locked with something
        if (foe == null && mine.getTarget() != null && !Roars.yours(mine, mine.getTarget())) foe = mine.getTarget();
        LivingEntity hurt = mine.getLastHurtByMob();
        if (foe == null && hurt != null && mine.tickCount - mine.getLastHurtByMobTimestamp() < 200 && !Roars.yours(mine, hurt)) foe = hurt;
        if (!(foe instanceof LivingEntity f) || !f.isAlive() || f == w || Roars.yours(mine, f)) return;
        if (w.getTarget() != f) w.setTarget(f);
        // your dragon locked with a dragon in the air: it clings on from the other side
        if (f instanceof EntityDragonBase fd && Grapple.partner(fd) == mine && !Grapple.locked(w)) {
            boolean air = w.isFlying() || w.isHovering();
            if (air && w.distanceTo(fd) < Grapple.reach(w, fd) * Num.terceiro_alcance_mult) Grapple.join(w, fd);
            else Goals.flyTo(w, fd.position().add(0, fd.getBbHeight() + 4, 0));
        }
    }
}
