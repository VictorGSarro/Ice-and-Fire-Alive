package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Combat;
import dev.iafvivo.Grapple;
import dev.iafvivo.IafVivo;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The rider's mouse on a dragon: the left button is the dragon's, not the player's fist.
 * Click / double click / hold (hold + right button looking back = tail) on the ground; in the air click = claws,
 * hold = seize a dragon close ahead. In a hold: left = bite, right held = try to let go.
 */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class Controls {
    private Controls() {}

    static boolean was, holdSent, doubled, pending, letting;
    /** in a hold: what the rider set its dragon to (0 just holding, 1 biting, 2 breaking free), for the layout */
    static int holdMode;
    static long pressAt, releaseAt, pendingAt;

    static EntityDragonBase riding() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof EntityDragonBase d && !d.getPassengers().isEmpty() && d.getPassengers().get(0) == p ? d : null;
    }
    static void send(int a) { Net.toServer(new Combat.Input(a)); }

    /** no punching, no block breaking from a dragon's back */
    @SubscribeEvent
    public static void key(InputEvent.InteractionKeyMappingTriggered e) {
        if (riding() == null) return;
        // on a dragon's back the mouse is the dragon's: no punching, breaking, using or placing (right button = aim)
        e.setCanceled(true); e.setSwingHand(false);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        EntityDragonBase d = riding();
        if (d == null || mc.screen != null) { was = false; holdSent = false; doubled = false; pending = false; return; }
        long now = d.level().getGameTime();
        boolean down = mc.options.keyAttack.isDown();
        if (Grapple.locked(d)) {
            // one click keeps the dragon at it: left = bite (again and again), right = try to break free
            boolean let = mc.options.keyUse.isDown();
            if (down && !was) { send(Combat.GRAPPLE_BITE); holdMode = 1; }
            if (let && !letting) { send(Combat.GRAPPLE_LET_GO); holdMode = 2; }
            letting = let;
            was = down; pending = false; holdSent = false; doubled = false;
            return;
        }
        letting = false; holdMode = 0;
        if (down && !was) {
            pressAt = now;
            if (pending && now - releaseAt <= 5) { pending = false; doubled = true; send(Combat.DOUBLE); }
        }
        if (down && !holdSent && !doubled && now - pressAt >= 6) {
            holdSent = true; pending = false;
            // looking back over the shoulder (right button held): the tail; else the wings ahead
            float rel = Math.abs(Mth.wrapDegrees(mc.player.getYRot() - d.yBodyRot));
            send(mc.options.keyUse.isDown() && rel > 100f ? Combat.HOLD_BACK : Combat.HOLD);
        }
        if (!down && was) {
            releaseAt = now;
            if (!holdSent && !doubled) { pending = true; pendingAt = now; }
            holdSent = false; doubled = false;
        }
        if (pending && now - pendingAt > 5) { pending = false; send(Combat.CLICK); }
        was = down;
    }
}
