package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.platform.InputConstants;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Lock;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Riding aim. Holding right click (or breathing fire): the neck and head point at the block under the crosshair.
 * Z: lock on the nearest creature in front (Z again to release); the head follows it and the fire goes at it.
 */
public final class Aim {
    private Aim() {}

    static final KeyMapping LOCK = new KeyMapping("key.iafvivo.lock", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, "key.categories.iafvivo");
    static Entity locked;
    static float fireLockPitch;
    static int lockedDragon = -1;

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Keys {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(LOCK); e.register(PICK_LEFT); e.register(PICK_RIGHT); }
    }

    /** locked on one of two dragons in a hold: the arrow keys pick which of the two (left: the one shown left) */
    static final KeyMapping PICK_LEFT = new KeyMapping("key.iafvivo.pick_left", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT, "key.categories.iafvivo");
    static final KeyMapping PICK_RIGHT = new KeyMapping("key.iafvivo.pick_right", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT, "key.categories.iafvivo");

    /** the two of a hold as the layout shows them: [left, right] (by id, so the order stays put) */
    static EntityDragonBase[] pair(EntityDragonBase d) {
        if (!(locked instanceof EntityDragonBase l) || lockedDragon != d.getId()) return null;
        if (!(dev.iafvivo.Grapple.partner(l) instanceof EntityDragonBase o) || o == d) return null;
        return l.getId() < o.getId() ? new EntityDragonBase[]{l, o} : new EntityDragonBase[]{o, l};
    }
    static void pickTick(EntityDragonBase d) {
        EntityDragonBase[] two = pair(d);
        while (PICK_LEFT.consumeClick()) if (two != null) keepLock(d, two[0]);
        while (PICK_RIGHT.consumeClick()) if (two != null) keepLock(d, two[1]);
    }

    @EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
    public static final class Ticks {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            var mc = Minecraft.getInstance();
            var p = mc.player;
            EntityDragonBase d = p != null && p.getVehicle() instanceof EntityDragonBase v ? v : null;
            boolean aimNow = d != null && mc.options.keyUse.isDown() && mc.screen == null;
            boolean runNow = d != null && !(d.isFlying() || d.isHovering()) && mc.screen == null && mc.options.keyUp.isDown()
                    && (mc.options.keyShift.isDown() || mc.options.keySprint.isDown())
                    && (dev.iafvivo.Ride.clientDragon != d.getId() || dev.iafvivo.Ride.clientStamina > 3f);   // worn out: no gallop
            Lock.clientRunDragon = runNow ? d.getId() : -1;
            GlideSound.update(d);
            int want = aimNow ? d.getId() : -1;
            if (want != Lock.clientAimingDragon) {
                int old = Lock.clientAimingDragon;
                Lock.clientAimingDragon = want;
                if (want >= 0) Net.toServer(new Lock.AimPayload(want, true));
                else if (old >= 0) Net.toServer(new Lock.AimPayload(old, false));
            }
            // in the air: right click only aims the head (camera free, flight normal). Breathing fire while looking
            // down locks that aim: the camera's pitch stays put and the altitude holds; turning sideways stays free
            boolean airFire = aimNow && (d.isFlying() || d.isHovering()) && d.isBreathingFire();
            if (airFire && Lock.clientFireLockDragon != d.getId() && p.getXRot() > 40f) { Lock.clientFireLockDragon = d.getId(); fireLockPitch = p.getXRot(); }
            if (!airFire) Lock.clientFireLockDragon = -1;
            if (Lock.clientFireLockDragon >= 0) { p.setXRot(fireLockPitch); p.xRotO = fireLockPitch; }
            if (locked != null && (d == null || d.getId() != lockedDragon || !locked.isAlive() || locked.distanceToSqr(p) > 96 * 96)) release();
            if (d != null) pickTick(d);
            while (LOCK.consumeClick()) {
                if (d == null) continue;
                if (locked != null) { release(); continue; }
                Entity t = nearestInFront(p, d);
                if (t != null) { locked = t; lockedDragon = d.getId(); Lock.clientLocked = t; Lock.clientLockedDragon = d.getId(); Net.toServer(new Lock.Payload(d.getId(), t.getId())); }
            }
        }
    }

    static final ResourceLocation CROSSHAIR = ResourceLocation.withDefaultNamespace("hud/crosshair");

    /** riding a dragon in third person: draw the crosshair anyway (vanilla only draws it in first person) */
    @EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
    public static final class Hud {
        @SubscribeEvent
        public static void crosshair(RenderGuiLayerEvent.Post e) {
            if (!e.getName().equals(VanillaGuiLayers.CROSSHAIR)) return;
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || mc.options.getCameraType().isFirstPerson()) return;
            if (!(mc.player.getVehicle() instanceof EntityDragonBase)) return;
            var g = e.getGuiGraphics();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            g.blitSprite(CROSSHAIR, (g.guiWidth() - 15) / 2, (g.guiHeight() - 15) / 2, 15, 15);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    /** a duel: the lock is on the rival (and stays there) */
    public static void keepLock(EntityDragonBase d, Entity rival) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.getVehicle() != d || rival == null) return;
        if (locked == rival && lockedDragon == d.getId()) return;
        locked = rival; lockedDragon = d.getId(); Lock.clientLocked = rival; Lock.clientLockedDragon = d.getId();
        Net.toServer(new Lock.Payload(d.getId(), rival.getId()));
    }

    static void release() {
        if (lockedDragon >= 0) Net.toServer(new Lock.Payload(lockedDragon, -1));
        locked = null; lockedDragon = -1; Lock.clientLocked = null; Lock.clientLockedDragon = -1;
    }

    static Entity nearestInFront(Entity p, EntityDragonBase d) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Entity best = null; double bestScore = Double.MAX_VALUE;
        for (Entity e : p.level().getEntities(p, new AABB(eye, eye).inflate(64), x -> x instanceof LivingEntity && x.isAlive() && x != d && !d.hasPassenger(x))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length(), cos = to.normalize().dot(look);
            if (dist > 64 || cos < Math.cos(Math.toRadians(35))) continue;
            double score = dist * (2 - cos);
            if (score < bestScore) { bestScore = score; best = e; }
        }
        return best;
    }

    /** the point the dragon's head should aim at, or null when the rider isn't aiming */
    static Vec3 point(EntityDragonBase d) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.getVehicle() != d) return null;
        if (locked != null && lockedDragon == d.getId()) return locked.getBoundingBox().getCenter();
        if (!mc.options.keyUse.isDown() && !d.isBreathingFire()) return null;
        HitResult hit = mc.player.pick(10 * Math.max(1, d.getDragonStage()) + 8, 1f, false);
        return hit.getLocation();
    }
}
