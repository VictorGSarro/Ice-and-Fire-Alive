package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Sitting down, standing up, lying down to sleep and getting up are played out whole: while one plays (on everyone's
 * screen) the dragon stays where it is and faces the same way. Only then does it turn and walk off (or take off).
 * A hit, a target or a rider ends the wait at once.
 */
public final class Posture {
    private Posture() {}
    // the clips' lengths (s): sentar_entrar, sentar_sair, dormir_deitar, dormir_levantar
    static final float SIT_IN = 2.7f, SIT_OUT = 2.3f, LIE_DOWN = 4.2f, WAKE_UP = 3.6f;

    static final class S { boolean init, asleep, sitting; long until; float yaw; }
    private static final Map<EntityDragonBase, S> ST = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /** in the middle of sitting down, standing up, lying down or getting up */
    public static boolean changing(EntityDragonBase d) {
        S s = ST.get(d);
        return s != null && s.until > d.level().getGameTime();
    }

    static boolean interrupted(EntityDragonBase d) {
        return d.hurtTime > 0 || d.getTarget() != null || d.getControllingPassenger() instanceof Player || d.isVehicle() || d.isPassenger()
                || d.isInWater() || !d.isAlive() || d.isModelDead() || Grapple.locked(d) || Acts.stunned(d) || Goals.Flee.fleeing(d);
    }

    static void tick(EntityDragonBase d) {
        S s = ST.computeIfAbsent(d, k -> new S());
        boolean asleep = d.isSleeping(), sitting = d.isInSittingPose(), air = d.isFlying() || d.isHovering();
        long now = d.level().getGameTime();
        if (s.init && !air && d.onGround() && !Pair.bedded(d) && !interrupted(d)) {
            float len = 0f;
            if (asleep && !s.asleep) len = LIE_DOWN;
            else if (!asleep && s.asleep) len = WAKE_UP;
            else if (!asleep && sitting && !s.sitting) len = SIT_IN;
            else if (!asleep && !sitting && s.sitting) len = SIT_OUT;
            if (len > 0f) { s.until = now + (long) (len * 20); s.yaw = d.getYRot(); }
        }
        s.init = true; s.asleep = asleep; s.sitting = sitting;
        if (s.until <= now) return;
        if (interrupted(d)) { s.until = 0; return; }
        // held for now: no steps, no turning, not up into the air
        d.getNavigation().stop();
        d.setDeltaMovement(0, d.getDeltaMovement().y, 0);
        d.setYRot(s.yaw); d.yRotO = s.yaw; d.yBodyRot = s.yaw; d.yBodyRotO = s.yaw;
        if (air && !d.isOrderedToSit()) { d.setFlying(false); d.setHovering(false); }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (e.getEntity() instanceof EntityDragonBase d && !d.level().isClientSide) Safe.run("Posture.tick", () -> Posture.tick(d));
        }
    }
}
