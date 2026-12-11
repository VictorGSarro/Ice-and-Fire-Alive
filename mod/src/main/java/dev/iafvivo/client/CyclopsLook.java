package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.iafvivo.Boss;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Num;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The cyclops drawn with Victor's model (rigs/ciclope.json, textures/entity/ciclope.png) in place of Ice and Fire's.
 * It walks and breathes on its own (procedural, from how fast it moves), looks where it looks, and plays the
 * editor's clips: Ice and Fire's attacks (stomp, kick, roar, grabbing a player to eat) timed to the very tick the
 * blow lands, and the boss states (reeling, going down, lying there, getting up, shaking a climber off).
 * Sized to Ice and Fire's hitbox, so what you see is what you hit.
 */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class CyclopsLook {
    private CyclopsLook() {}

    static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "textures/entity/ciclope.png");

    static final class St {
        final Anim.Pose pose = new Anim.Pose();
        String last; float lastWeight; float since;            // the clip playing, for blending out of it
        final Anim.Pose fading = new Anim.Pose();
        float fadeFrom; Anim fadeClip; float fadeT;
    }
    private static final Map<EntityCyclops, St> STATES = new WeakHashMap<>();

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void draw(RenderLivingEvent.Pre<?, ?> e) {
        if (!(e.getEntity() instanceof EntityCyclops c)) return;
        Rig rig = Rig.get("ciclope");
        if (rig == null) return;                                // no rig: Ice and Fire's own cyclops
        e.setCanceled(true);
        if (c.isInvisible()) return;
        dev.iafvivo.Safe.run("CyclopsLook.draw", () -> render(c, rig, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), e.getPartialTick()));
    }

    static void render(EntityCyclops c, Rig rig, PoseStack ps, net.minecraft.client.renderer.MultiBufferSource buf, int light, float pt) {
        St s = STATES.computeIfAbsent(c, k -> new St());
        pose(c, rig, s, pt);
        ps.pushPose();
        float bodyYaw = Mth.rotLerp(pt, c.yBodyRotO, c.yBodyRot);
        ps.mulPose(Axis.YP.rotationDegrees(180f - bodyYaw));
        if (c.deathTime > 0) {
            float f = Mth.sqrt(Math.min(1f, ((float) c.deathTime + pt - 1f) / 20f * 1.6f));
            ps.mulPose(Axis.ZP.rotationDegrees(f * 90f));
        }
        float height = Math.max(1f, rig.top - rig.ground) / 16f;
        float k = (float) (c.getBbHeight() / height * Num.ciclope_tamanho);
        ps.scale(-k, -k, k);
        ps.translate(0f, -1.501f, 0f);
        ps.translate(0f, rig.ground / 16f, 0f);
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        rig.root.render(ps, vc, light, LivingEntityRenderer.getOverlayCoords(c, 0f));
        ps.popPose();
    }

    // ------------------------------------------------------------------------------------------- the pose
    static Anim act(EntityCyclops c) {
        Object an = c.getAnimation();
        if (an == null || an == dev.vladeezyy.rampart.animation.IAnimatedEntity.NO_ANIMATION) return null;
        if (an == EntityCyclops.ANIMATION_STOMP) return Anim.get("ciclope_pisao");
        if (an == EntityCyclops.ANIMATION_KICK) return Anim.get("ciclope_chute");
        if (an == EntityCyclops.ANIMATION_ROAR) return Anim.get("ciclope_rugido");
        if (an == EntityCyclops.ANIMATION_EATPLAYER) return Anim.get("ciclope_agarrar");
        return null;
    }

    static void pose(EntityCyclops c, Rig rig, St s, float pt) {
        rig.reset();
        float age = c.tickCount + pt;
        // ---- walking and breathing on its own
        float pos = c.walkAnimation.position(pt), spd = Math.min(1f, c.walkAnimation.speed(pt));
        float ph = pos * 0.42f;
        float swing = Mth.sin(ph) * 0.55f * spd;
        add(rig, "rightleg", swing, 0, 0); add(rig, "leftleg", -swing, 0, 0);
        add(rig, "rightleg2", Math.max(0, -Mth.cos(ph)) * 0.6f * spd, 0, 0); add(rig, "leftleg2", Math.max(0, Mth.cos(ph)) * 0.6f * spd, 0, 0);
        add(rig, "rightarm", -swing * 0.7f, 0, 0); add(rig, "leftarm", swing * 0.7f, 0, 0);
        add(rig, "rightarm2", -0.15f * spd, 0, 0); add(rig, "leftarm2", -0.15f * spd, 0, 0);
        add(rig, "UpperBody", 0.03f * Mth.sin(age * 0.07f) + 0.06f * spd, Mth.sin(ph) * 0.08f * spd, 0);
        add(rig, "rightarm", 0, 0, 0.03f * Mth.sin(age * 0.07f)); add(rig, "leftarm", 0, 0, -0.03f * Mth.sin(age * 0.07f));
        ModelPart body = rig.bones.get(rig.firstBone);
        if (body != null) body.y += -Math.abs(Mth.cos(ph)) * 1.2f * spd;
        // ---- it looks where it looks
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(pt, c.yHeadRotO, c.yHeadRot) - Mth.rotLerp(pt, c.yBodyRotO, c.yBodyRot));
        float pitch = Mth.lerp(pt, c.xRotO, c.getXRot());
        add(rig, "Head", Mth.clamp(pitch, -40, 40) * Mth.DEG_TO_RAD * 0.7f, Mth.clamp(headYaw, -60, 60) * Mth.DEG_TO_RAD * 0.8f, 0);

        // ---- a clip over it: the boss's state first, else Ice and Fire's attack
        Anim clip = null; float t = 0f;
        Boss.ClientView v = Boss.CLIENT.get(c.getId());
        long now = c.level().getGameTime();
        if (v != null && v.state() != Boss.NORMAL) {
            float rem = (v.left() - (now - v.at()) - pt) / 20f;
            if (rem > -0.2f) {
                if (v.state() == Boss.DOWNED) {
                    float total = (float) Num.chefe_caido_tempo + 2.6f;
                    Anim up = Anim.get("ciclope_levantar"), fall = Anim.get("ciclope_cair");
                    float upLen = up != null ? up.length : 1.6f;
                    float el = total - rem;
                    if (rem <= upLen && up != null) { clip = up; t = upLen - rem; }
                    else if (fall != null && el < fall.length) { clip = fall; t = el; }
                    else { clip = Anim.get("ciclope_caido"); t = el; }
                } else if (v.state() == Boss.STAGGERED) { clip = Anim.get("ciclope_cambalear"); t = 1.2f - rem; }
                else if (v.state() == Boss.SHAKING) { clip = Anim.get("ciclope_sacudir"); t = (now - v.at() + pt) / 20f; }
            }
        }
        if (clip == null) { clip = act(c); if (clip != null) t = (c.getAnimationTick() + pt) / 20f; }
        String name = clip == null ? null : clip.name;
        if (!java.util.Objects.equals(name, s.last)) {
            // blend out of what was playing (the last pose sampled)
            s.fading.clear(); s.fading.d.putAll(s.pose.d); s.fading.lift = s.pose.lift;
            s.fadeFrom = s.lastWeight; s.fadeT = age;
            s.last = name;
        }
        float fadeK = Mth.clamp((age - s.fadeT) / 3f, 0f, 1f);       // three ticks
        if (clip != null) {
            clip.sample(Math.max(0f, t), s.pose);
            float w = fadeK;
            apply(rig, s.pose, w, s.fading, s.fadeFrom * (1f - fadeK));
            s.lastWeight = 1f;
        } else {
            s.pose.clear();
            if (s.fadeFrom > 0f && fadeK < 1f) apply(rig, s.fading, s.fadeFrom * (1f - fadeK), null, 0f);
            else s.lastWeight = 0f;
            if (fadeK >= 1f) s.lastWeight = 0f;
        }
        // blinded: its eye is gone
        ModelPart eye = rig.bones.get("Eye_1");
        if (eye != null) eye.visible = !c.isBlinded();
    }

    static void add(Rig r, String bone, float x, float y, float z) {
        ModelPart p = r.bones.get(bone);
        if (p != null) { p.xRot += x; p.yRot += y; p.zRot += z; }
    }

    /** the clip's pose (rest + change) over what is there, by weight w; the pose it left fading out under it */
    static void apply(Rig r, Anim.Pose pose, float w, Anim.Pose old, float wOld) {
        if (old != null && wOld > 1e-3f) apply(r, old, wOld, null, 0f);
        for (var e : pose.d.entrySet()) {
            ModelPart p = r.bones.get(e.getKey());
            float[] rest = r.rest(e.getKey());
            if (p == null || rest == null) continue;
            float[] d = e.getValue();
            p.xRot = Mth.lerp(w, p.xRot, rest[3] + d[0]);
            p.yRot = Mth.lerp(w, p.yRot, rest[4] + d[1]);
            p.zRot = Mth.lerp(w, p.zRot, rest[5] + d[2]);
        }
        ModelPart body = r.bones.get(r.firstBone);
        if (body != null) body.y -= pose.lift * w;
    }
}
