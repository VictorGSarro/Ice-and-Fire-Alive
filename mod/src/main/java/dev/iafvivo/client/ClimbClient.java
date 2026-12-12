package dev.iafvivo.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.iafvivo.Body;
import dev.iafvivo.Boss;
import dev.iafvivo.Brute;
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
import net.minecraft.world.entity.player.Player;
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

import java.util.List;

/**
 * The climber's side. G grabs the part of a boss you can reach; on it W A S D crawl over its surface the way you look
 * (W toward where you look, A and D to the sides), from one part onto the next; you stand on what is level enough and
 * hang from the rest. The attack button strikes where you are, or, while it shakes, is the click that keeps you on.
 * SPACE leaps off. Your stamina is the wide bar above the hotbar; under it, while it shakes, how close you are to
 * winning. Held in a cyclops's hand, you go where its hand goes.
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

    static int boss = -1, box = -1, switchCool;
    static float[] l = new float[3];
    static float grip = -1, struggle;
    static boolean won, jumpWas, gravityOurs, held;
    static float kick, kickRoll;          // the camera kicked by a blow (degrees, easing back)

    public static boolean climbing() { return boss >= 0; }

    /** from the server: on (where, stamina, struggle) or off (and how you fly off) */
    public static void state(Climb.State s) {
        var pl = Minecraft.getInstance().player;
        grip = s.grip();
        struggle = s.struggle();
        won = (s.flags() & Climb.F_WON) != 0;
        if (s.boss() < 0) {
            if (boss >= 0 && pl != null) {
                if (gravityOurs) { pl.setNoGravity(false); gravityOurs = false; }
                pl.setDeltaMovement(s.vx(), s.vy(), s.vz());
                if ((s.flags() & Climb.F_THROWN) != 0) { kick = -8f; kickRoll = 6f; }
            }
            boss = -1; box = -1;
            return;
        }
        if (boss != s.boss()) { box = s.box(); l = s.l().clone(); }      // just grabbed: start where the server put you
        boss = s.boss();
    }

    static LivingEntity target() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || boss < 0) return null;
        return mc.level.getEntity(boss) instanceof LivingEntity b && b.isAlive() ? b : null;
    }

    /** what G would grab: the nearest part of a boss within reach, not higher than you can reach */
    static Object[] reachable() {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || mc.level == null) return null;
        Object[] best = null; double bd = Double.MAX_VALUE;
        Vec3 mid = p.position().add(0, 0.9, 0), look = p.getLookAngle();
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(16))) {
            if (!(e instanceof LivingEntity b) || Boss.profile(b) == null || !b.isAlive()) continue;
            List<Body.Box> bx = Body.boxes(b, 1f);
            for (int i = 0; i < bx.size(); i++) {
                Body.Box x = bx.get(i);
                // aim a little: the point it meets where you look, else the nearest
                Vec3 aim = mid.add(look.scale(Math.min(Num.escalada_alcance, Math.max(0.5, mid.distanceTo(x.c) - 0.5))));
                float[] ll = x.surface(aim);
                Vec3 at = x.at(ll);
                if (!Climb.reachable(b, x, at, p.position(), 0)) continue;
                boolean buried = false;
                for (int j = 0; j < bx.size() && !buried; j++) if (j != i && bx.get(j).solid && bx.get(j).inside(at, 0.06f)) buried = true;
                if (buried) continue;
                double d = at.distanceToSqr(aim);
                if (d < bd) { bd = d; best = new Object[]{b, i, ll}; }
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        kick *= 0.6f; kickRoll *= 0.75f;
        if (switchCool > 0) switchCool--;
        if (p == null || mc.level == null) { boss = -1; return; }
        if (Num.depuracao_hitboxes && p.tickCount % 4 == 0) debug(p);
        // held in a cyclops's fist: where its hand is
        held = false;
        for (Brute.Sync s : Brute.CLIENT.values()) {
            if (s.held() != p.getId() || !(mc.level.getEntity(s.boss()) instanceof LivingEntity c) || !c.isAlive()) continue;
            Vec3 h = Brute.hand(c, Body.boxes(c, 1f));
            p.setPos(h.x, h.y - p.getBbHeight() * 0.5, h.z);
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0;
            if (!p.isNoGravity()) { p.setNoGravity(true); gravityOurs = true; }
            held = true;
        }
        while (GRAB.consumeClick()) {
            if (boss >= 0 || held) continue;
            Object[] r = reachable();
            if (r != null) Net.toServer(new Climb.Grab(((LivingEntity) r[0]).getId(), (Integer) r[1], (float[]) r[2]));
        }
        LivingEntity b = target();
        if (b == null) {
            if (gravityOurs && !held) { p.setNoGravity(false); gravityOurs = false; }
            return;
        }
        if (!p.isNoGravity()) { p.setNoGravity(true); gravityOurs = true; }
        var o = mc.options;
        boolean jump = o.keyJump.isDown();
        if (jump && !jumpWas && mc.screen == null) Net.toServer(new Climb.Act(Climb.LEAP));
        jumpWas = jump;
        List<Body.Box> bx = Body.boxes(b, 1f);
        if (box < 0 || box >= bx.size()) return;
        boolean shaking = Boss.shaking(b);
        float fwd = mc.screen != null || shaking ? 0 : (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        float strafe = mc.screen != null || shaking ? 0 : (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0);
        if (fwd != 0 || strafe != 0) crawl(p, bx, fwd, strafe);
        place(p, bx.get(box));
        Net.toServer(new Climb.Move(box, l.clone()));
        if (shaking) kickRoll += (float) Math.sin(mc.level.getGameTime() * 1.7) * (won ? 1.2f : 3f);
    }

    /** over the surface, the way you look: across the face, round its edges, onto the next part */
    /** the body boxes of the monsters around, at their hit size, drawn as coloured dust at their corners (one colour per region) */
    static void debug(Player p) {
        for (Entity en : p.level().getEntities(p, p.getBoundingBox().inflate(48), x -> x instanceof LivingEntity l && Boss.profile(l) != null)) {
            for (Body.Box b0 : Body.boxes((LivingEntity) en, 1f)) {
                Body.Box b = dev.iafvivo.Impact.sized(b0);
                int rgb = dev.iafvivo.Impact.region(b.part).hashCode() * 0x9E3779B1;
                var dust = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), 0.6f);
                for (int k = 0; k < 8; k++) {
                    Vec3 q = b.at(new float[]{(k & 1) == 0 ? -1 : 1, (k & 2) == 0 ? -1 : 1, (k & 4) == 0 ? -1 : 1});
                    p.level().addParticle(dust, q.x, q.y, q.z, 0, 0, 0);
                }
            }
        }
    }

    static void crawl(Player p, List<Body.Box> bx, float fwd, float strafe) {
        Body.Box x = bx.get(box);
        Vec3 n = x.normal(l), look = p.getLookAngle(), up = new Vec3(0, 1, 0);
        Vec3 f = look.subtract(n.scale(look.dot(n))).add(up.subtract(n.scale(up.dot(n))).scale(0.35));
        if (f.lengthSqr() < 1e-5) f = x.ax[0].subtract(n.scale(x.ax[0].dot(n)));
        f = f.normalize();
        Vec3 r = f.cross(n).normalize();
        Vec3 d = f.scale(fwd).add(r.scale(strafe));
        if (d.lengthSqr() < 1e-6) return;
        d = d.normalize().scale(Num.escalada_velocidade / 20.0);
        // which way you are going on the surface: a short trail of sparks from your hands along it
        if (p.tickCount % 3 == 0) {
            Vec3 o = x.at(l).add(n.scale(0.12)), u = d.normalize();
            for (int k = 1; k <= 3; k++) {
                Vec3 q = o.add(u.scale(0.22 * k));
                p.level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, u.x * 0.02, u.y * 0.02, u.z * 0.02);
            }
        }
        // across the face (and round an edge onto the box's next face)
        int a = 0; for (int i = 1; i < 3; i++) if (Math.abs(l[i]) > Math.abs(l[a])) a = i;
        float[] nl = l.clone();
        for (int t = 0; t < 3; t++) {
            if (t == a) continue;
            nl[t] += (float) (d.dot(x.ax[t]) / Math.max(0.02, x.h[t]));
            if (Math.abs(nl[t]) > 1f) {
                double over = (Math.abs(nl[t]) - 1f) * x.h[t];
                nl[t] = Math.signum(nl[t]);
                nl[a] = Math.signum(nl[a] == 0 ? 1 : nl[a]) * (float) Mth.clamp(1 - over / Math.max(0.02, x.h[a]), -1, 1);
            }
        }
        Vec3 was = x.at(l), at = x.at(nl);
        l = nl;
        if (switchCool > 0) return;
        // onto another part: buried in it, or meeting it where you are going
        Vec3 ahead = at.add(d.normalize().scale(0.45));
        int best = -1; float[] bl = null; double bd = Double.MAX_VALUE;
        for (int j = 0; j < bx.size(); j++) {
            if (j == box || !bx.get(j).climb) continue;
            Body.Box y = bx.get(j);
            boolean in = y.inside(at, 0.02f);
            float[] yl = y.surface(in ? at.add(x.normal(nl).scale(0.3)).add(d.scale(2)) : ahead);
            Vec3 ya = y.at(yl);
            double gap = ya.distanceTo(ahead);
            if (!in && (gap > 0.3 || ya.distanceTo(was) > 0.8)) continue;
            boolean buried = false;
            for (int k = 0; k < bx.size() && !buried; k++) if (k != j && bx.get(k).solid && bx.get(k).inside(ya, 0.04f)) buried = true;
            if (buried && !in) continue;
            double score = (in ? 0 : 1) + gap;
            if (score < bd) { bd = score; best = j; bl = yl; }
        }
        if (best >= 0) { box = best; l = bl; switchCool = 4; }
    }

    /** standing on what is level enough, hanging from the rest (facing it), under it hanging by the hands */
    static void place(Player p, Body.Box x) {
        Vec3 at = x.at(l), n = x.normal(l);
        Vec3 pos;
        if (n.y > 0.55) pos = at.add(0, 0.02, 0);
        else if (n.y < -0.6) pos = at.subtract(0, 1.95, 0);
        else {
            pos = at.add(n.scale(0.35)).subtract(0, 1.1, 0);
            float yaw = (float) (Mth.atan2(-n.z, -n.x) * Mth.RAD_TO_DEG) - 90f;
            p.yBodyRot = yaw; p.yBodyRotO = yaw;
        }
        p.setPos(pos.x, pos.y, pos.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
    }

    /** climbing or held, the keys are ours: no walking, jumping or crouching of the player's own */
    @SubscribeEvent
    public static void input(MovementInputUpdateEvent e) {
        if (boss < 0 && !held) return;
        var in = e.getInput();
        in.forwardImpulse = 0; in.leftImpulse = 0; in.jumping = false; in.shiftKeyDown = false;
        in.up = in.down = in.left = in.right = false;
    }

    /** the attack button strikes the boss where you are, or fights its shaking; nothing else is used while on it */
    @SubscribeEvent
    public static void key(InputEvent.InteractionKeyMappingTriggered e) {
        if (boss < 0) return;
        e.setCanceled(true); e.setSwingHand(false);
        var p = Minecraft.getInstance().player;
        LivingEntity b = target();
        if (!e.isAttack() || p == null || b == null) return;
        if (Boss.shaking(b) && !won) {
            Net.toServer(new Climb.Act(Climb.STRUGGLE));
            kickRoll += p.getRandom().nextBoolean() ? 1.5f : -1.5f;
            return;
        }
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

    /** stamina: a wide bar above the hotbar, while climbing and while it comes back; under it, while it shakes, the struggle */
    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        float max = (float) Num.escalada_folego;
        if (boss < 0 && (grip < 0 || grip >= max - 0.01f)) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        int bw = 182, x = w / 2 - bw / 2, y = h - 62;
        float k = Mth.clamp(grip / max, 0f, 1f);
        int col = k > 0.5f ? 0xFF6FD06F : k > 0.25f ? 0xFFE0C040 : 0xFFE05040;
        g.fill(x - 1, y - 1, x + bw + 1, y + 4, 0xAA000000);
        g.fill(x, y, x + Math.round(bw * k), y + 3, col);
        LivingEntity b = target();
        if (b != null && Boss.shaking(b) && !won) {
            int sw = 120, sx = w / 2 - sw / 2, sy = y - 8;
            g.fill(sx - 1, sy - 1, sx + sw + 1, sy + 3, 0xAA000000);
            g.fill(sx, sy, sx + Math.round(sw * Mth.clamp(struggle, 0f, 1f)), sy + 2, 0xFFFFA030);
            boolean blink = (mc.level.getGameTime() / 3) % 2 == 0;
            g.drawCenteredString(mc.font, Component.translatable("iafvivo.climb.struggle"), w / 2, sy - 11, blink ? 0xFFFF6040 : 0xFFFFFFFF);
        }
    }
}
