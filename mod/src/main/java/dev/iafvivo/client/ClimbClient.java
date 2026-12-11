package dev.iafvivo.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.iafvivo.Boss;
import dev.iafvivo.Climb;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Num;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.lwjgl.glfw.GLFW;

/**
 * The climber's side: G grabs the boss in front of you; on it W A S D crawl over its body (W up, S down, A and D
 * round it), the attack button strikes where you are, SHIFT holds on tight, SPACE leaps off. Your own game moves you
 * over the body as it is drawn (no lag behind a flying dragon); the grip shows under the crosshair. A blow kicks the
 * camera (it should feel like one); a shake rocks it.
 */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class ClimbClient {
    private ClimbClient() {}

    static final KeyMapping GRAB = new KeyMapping("key.iafvivo.climb", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.iafvivo");

    @EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(GRAB); }
    }

    static int boss = -1;
    static float az, el, grip = -1;
    static boolean holding, jumpWas, gravityOurs;
    static float kick, kickRoll;          // the camera kicked by a blow (degrees, easing back)

    public static boolean climbing() { return boss >= 0; }

    /** from the server: on (where, grip) or off (and how you fly off) */
    public static void state(Climb.State s) {
        var pl = Minecraft.getInstance().player;
        grip = s.grip();
        if (s.boss() < 0) {
            if (boss >= 0 && pl != null) {
                if (gravityOurs) { pl.setNoGravity(false); gravityOurs = false; }
                pl.setDeltaMovement(s.vx(), s.vy(), s.vz());
                if ((s.flags() & Climb.F_THROWN) != 0) { kick = -8f; kickRoll = 6f; }
            }
            boss = -1;
            return;
        }
        if (boss != s.boss()) { az = s.az(); el = s.el(); }       // just grabbed: start where the server put you
        boss = s.boss();
    }

    static LivingEntity target() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || boss < 0) return null;
        return mc.level.getEntity(boss) instanceof LivingEntity b && b.isAlive() ? b : null;
    }

    /** what G would grab: the boss under the crosshair, or the nearest one within reach */
    static LivingEntity reachable() {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || mc.level == null) return null;
        if (mc.hitResult instanceof EntityHitResult h && h.getEntity() instanceof LivingEntity l && Boss.profile(l) != null) return l;
        Entity pick = mc.crosshairPickEntity;
        if (pick instanceof LivingEntity l && Boss.profile(l) != null) return l;
        LivingEntity best = null; double bd = Double.MAX_VALUE;
        Vec3 mid = p.position().add(0, 0.9, 0);
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(12))) {
            if (!(e instanceof LivingEntity l) || Boss.profile(l) == null) continue;
            float[] s = Boss.spot(l, mid);
            double d = mid.distanceTo(Boss.surface(l, s[0], s[1], 0, 1f));
            if (d < bd && d < Num.escalada_alcance + 0.5) { bd = d; best = l; }
        }
        return best;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        kick *= 0.6f; kickRoll *= 0.75f;
        if (p == null || mc.level == null) { boss = -1; return; }
        while (GRAB.consumeClick()) {
            if (boss >= 0) continue;
            LivingEntity l = reachable();
            if (l != null) Net.toServer(new Climb.Grab(l.getId()));
        }
        LivingEntity b = target();
        if (b == null) {
            if (gravityOurs) { p.setNoGravity(false); gravityOurs = false; }
            return;
        }
        if (!p.isNoGravity()) { p.setNoGravity(true); gravityOurs = true; }
        var o = mc.options;
        boolean jump = o.keyJump.isDown();
        holding = o.keyShift.isDown();
        if (jump && !jumpWas && mc.screen == null) Net.toServer(new Climb.Act(Climb.LEAP));
        jumpWas = jump;
        // crawling over the body: the same speed on any part of it
        if (!holding && mc.screen == null) {
            float fwd = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
            float side = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
            double v = Num.escalada_velocidade / 20.0;
            el = Mth.clamp(el + (float) Math.toDegrees(fwd * v / Math.max(0.5, Boss.radiusV(b))), -70f, 86f);
            double ring = Math.max(0.35, Boss.radiusH(b) * Math.cos(Math.toRadians(el)));
            az = Mth.wrapDegrees(az + (float) Math.toDegrees(side * v / ring));
        }
        place(p, b, 1f);
        Net.toServer(new Climb.Move(az, el, holding));
        if (Boss.shaking(b)) kickRoll += (float) Math.sin(mc.level.getGameTime() * 1.7) * (holding ? 1.2f : 3f);
    }

    /** put the player on the body: hanging on its side, standing on top of it near the top */
    static void place(net.minecraft.world.entity.player.Player p, LivingEntity b, float partial) {
        Vec3 at = Boss.surface(b, az, el, 0.45, partial);
        float top = Mth.clamp((el - 60f) / 25f, 0f, 1f);
        at = at.subtract(0, 0.9 * (1 - top) + 0.1 * top, 0);
        p.setPos(at.x, at.y, at.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        Vec3 c = Boss.center(b, partial);
        float yaw = (float) (Mth.atan2(c.z - at.z, c.x - at.x) * Mth.RAD_TO_DEG) - 90f;
        p.yBodyRot = yaw; p.yBodyRotO = yaw;
    }

    /** climbing, the keys are ours: no walking, jumping or crouching of the player's own */
    @SubscribeEvent
    public static void input(MovementInputUpdateEvent e) {
        if (boss < 0) return;
        var in = e.getInput();
        in.forwardImpulse = 0; in.leftImpulse = 0; in.jumping = false; in.shiftKeyDown = false;
        in.up = in.down = in.left = in.right = false;
    }

    /** the attack button strikes the boss where you are; nothing else is used while hanging on */
    @SubscribeEvent
    public static void key(InputEvent.InteractionKeyMappingTriggered e) {
        if (boss < 0) return;
        e.setCanceled(true); e.setSwingHand(false);
        var p = Minecraft.getInstance().player;
        if (!e.isAttack() || p == null || holding) return;
        if (p.getAttackStrengthScale(0.5f) < 0.8f || grip < Num.escalada_gasto_golpe) return;
        Net.toServer(new Climb.Act(Climb.STRIKE));
        PlayerPose.local("jogador_golpe");
        kick = 5f; kickRoll += (p.getRandom().nextBoolean() ? 2.5f : -2.5f);
        p.resetAttackStrengthTicker();
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (Math.abs(kick) < 0.01f && Math.abs(kickRoll) < 0.01f) return;
        e.setPitch(e.getPitch() + kick);
        e.setRoll(e.getRoll() + kickRoll);
    }

    /** the grip under the crosshair (while climbing or getting it back), and what to do when it shakes */
    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        float max = (float) Num.escalada_folego;
        if (boss < 0 && (grip < 0 || grip >= max - 0.01f)) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        int x = w / 2 - 20, y = h / 2 + 10;
        float k = Mth.clamp(grip / max, 0f, 1f);
        int col = k > 0.5f ? 0xFF6FD06F : k > 0.25f ? 0xFFE0C040 : 0xFFE05040;
        g.fill(x - 1, y - 1, x + 41, y + 3, 0xAA000000);
        g.fill(x, y, x + Math.round(40 * k), y + 2, col);
        LivingEntity b = target();
        if (b != null && Boss.shaking(b)) {
            boolean blink = (mc.level.getGameTime() / 4) % 2 == 0;
            Component t = Component.translatable(holding ? "iafvivo.climb.holding" : "iafvivo.climb.hold");
            g.drawCenteredString(mc.font, t, w / 2, y + 6, holding ? 0xFFFFFFFF : blink ? 0xFFFF5040 : 0xFFFFFFFF);
        } else if (b != null && mc.level.getGameTime() % 200 < 60 && grip > max * 0.9f) {
            g.drawCenteredString(mc.font, Component.translatable("iafvivo.climb.help"), w / 2, y + 6, 0xFFDDDDDD);
        }
    }
}
