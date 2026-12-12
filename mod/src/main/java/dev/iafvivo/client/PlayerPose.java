package dev.iafvivo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.iafvivo.Boss;
import dev.iafvivo.Climb;
import dev.iafvivo.IafVivo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Our own player animations (no other mod needed): a looping clip (hanging on, crawling, holding tight, falling)
 * and one-off clips over it (a strike, a roll, a leap), made in the editor like the dragons' (bones: head, body,
 * right_arm, left_arm, right_leg, left_leg, and root for the whole body). Laid over the vanilla pose with a short
 * blend in and out, so a blow snaps in hard and the body settles after it.
 */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class PlayerPose {
    private PlayerPose() {}

    static final class St {
        Anim loop, shot, lastLoop;
        float loopAt, shotAt, lastLoopEnd;    // seconds (client clock)
        int target = -1;
        final Anim.Pose pose = new Anim.Pose(), under = new Anim.Pose();
        float weight;                          // how much of the pose is ours this frame
        boolean drawing, rooted;
    }
    private static final Map<Integer, St> STATES = new HashMap<>();

    static float now(float partial) {
        var l = Minecraft.getInstance().level;
        return l == null ? 0f : (l.getGameTime() + partial) / 20f;
    }

    /** from the server: a player's clip */
    public static void take(Climb.Anim p) {
        St s = STATES.computeIfAbsent(p.player(), k -> new St());
        float t = now(0f);
        if (p.loop()) {
            Anim a = Anim.get(p.clip());
            if (a != s.loop) { s.lastLoop = s.loop; s.lastLoopEnd = t; s.loop = a; s.loopAt = t; }
            s.target = p.target();
        } else {
            s.shot = Anim.get(p.clip()); s.shotAt = t;
        }
        if (s.loop == null && s.shot == null && s.lastLoop == null) STATES.remove(p.player());
    }
    /** the local player starts its own one-off at once (the server's word comes a moment later) */
    static void local(String clip) {
        var pl = Minecraft.getInstance().player;
        if (pl != null) take(new Climb.Anim(pl.getId(), clip, false, -1));
    }
    static int target(Player p) { St s = STATES.get(p.getId()); return s == null ? -1 : s.target; }

    private static final float FADE = 0.12f, SHOT_IN = 0.04f, SHOT_OUT = 0.12f;

    /** sample this frame's pose: the loop, the one-off over it */
    static boolean sample(St s, float partial) {
        float t = now(partial);
        s.pose.clear();
        float w = 0f;
        if (s.loop != null) {
            s.loop.sample(t - s.loopAt, s.pose);
            w = Mth.clamp((t - s.loopAt) / FADE, 0f, 1f);
        } else if (s.lastLoop != null && t - s.lastLoopEnd < FADE) {
            s.lastLoop.sample(t - s.lastLoopEnd, s.pose);
            w = 1f - (t - s.lastLoopEnd) / FADE;
        } else s.lastLoop = null;
        if (s.shot != null) {
            float st = t - s.shotAt;
            if (st > s.shot.length + SHOT_OUT) s.shot = null;
            else {
                s.shot.sample(Math.min(st, s.shot.length), s.under);
                float k = st < SHOT_IN ? st / SHOT_IN : st > s.shot.length ? 1f - (st - s.shot.length) / SHOT_OUT : 1f;
                for (var e : s.under.d.entrySet()) {
                    float[] base = s.pose.d.get(e.getKey());
                    float[] v = e.getValue();
                    if (base == null || w < 1e-3f) s.pose.d.put(e.getKey(), new float[]{v[0] * k + 0, v[1] * k, v[2] * k});
                    else s.pose.d.put(e.getKey(), new float[]{Mth.lerp(k, base[0], v[0]), Mth.lerp(k, base[1], v[1]), Mth.lerp(k, base[2], v[2])});
                }
                s.pose.lift = Mth.lerp(k, s.pose.lift, s.under.lift);
                w = Math.max(w, k);
            }
        }
        s.weight = w;
        return w > 1e-3f;
    }

    /** the vanilla pose has been set: ours over it (only for the body drawn in the world, not the first-person arm) */
    public static void pose(HumanoidModel<?> m, LivingEntity e) {
        if (!(e instanceof Player)) return;
        St s = STATES.get(e.getId());
        if (s == null || !s.drawing || s.weight <= 1e-3f) return;
        set(m.head, s, "head"); set(m.hat, s, "head");
        set(m.body, s, "body");
        set(m.rightArm, s, "right_arm"); set(m.leftArm, s, "left_arm");
        set(m.rightLeg, s, "right_leg"); set(m.leftLeg, s, "left_leg");
        if (m instanceof net.minecraft.client.model.PlayerModel<?> pm) {
            pm.jacket.copyFrom(pm.body);
            pm.rightSleeve.copyFrom(pm.rightArm); pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg); pm.leftPants.copyFrom(pm.leftLeg);
        }
    }
    private static void set(ModelPart p, St s, String bone) {
        float[] v = s.pose.d.get(bone);
        if (v == null) return;
        float w = s.weight;
        p.xRot = Mth.lerp(w, p.xRot, v[0]); p.yRot = Mth.lerp(w, p.yRot, v[1]); p.zRot = Mth.lerp(w, p.zRot, v[2]);
    }

    // ---- the whole body: turned (a roll) and lifted, round its middle, in its own facing
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        St s = STATES.get(p.getId());
        if (s == null) return;
        s.drawing = sample(s, e.getPartialTick());
        float[] r = s.pose.d.get("root");
        if (!s.drawing || r == null && Math.abs(s.pose.lift) < 1e-3f) { s.rooted = false; return; }
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        s.rooted = true;
        float yaw = Mth.rotLerp(e.getPartialTick(), p.yBodyRotO, p.yBodyRot);
        ps.translate(0, 0.9 + s.pose.lift * s.weight / 16f, 0);
        ps.mulPose(Axis.YP.rotationDegrees(180f - yaw));
        if (r != null) {
            // the clip's axes are the model's (x and y flipped from the world's)
            ps.mulPose(Axis.ZP.rotation(r[2] * s.weight));
            ps.mulPose(Axis.YP.rotation(-r[1] * s.weight));
            ps.mulPose(Axis.XP.rotation(-r[0] * s.weight));
        }
        ps.mulPose(Axis.YP.rotationDegrees(-(180f - yaw)));
        ps.translate(0, -0.9, 0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderPlayerEvent.Post e) {
        St s = STATES.get(e.getEntity().getId());
        if (s == null) return;
        if (s.rooted) e.getPoseStack().popPose();
        s.rooted = false;
        s.drawing = false;
    }

    /** a climber faces the body it hangs on; a faller lands and stops flailing */
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var lvl = Minecraft.getInstance().level;
        if (lvl == null) { STATES.clear(); return; }
        STATES.entrySet().removeIf(en -> {
            var ent = lvl.getEntity(en.getKey());
            if (!(ent instanceof Player p)) return true;
            St s = en.getValue();
            if (s.loop != null && "jogador_cair".equals(s.loop.name) && (p.onGround() || p.isInWater())) { s.lastLoop = s.loop; s.lastLoopEnd = now(0); s.loop = null; }
            if (s.target >= 0 && s.loop != null && lvl.getEntity(s.target) instanceof LivingEntity b) {
                Vec3 c = b.position().add(0, b.getBbHeight() * 0.5, 0);
                float yaw = (float) (Mth.atan2(c.z - p.getZ(), c.x - p.getX()) * Mth.RAD_TO_DEG) - 90f;
                p.yBodyRot = yaw; p.yBodyRotO = yaw;
            }
            return s.loop == null && s.shot == null && s.lastLoop == null && now(0) - s.shotAt > 2f;
        });
    }
}
