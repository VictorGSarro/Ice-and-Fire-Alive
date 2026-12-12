package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityCyclops;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.iafvivo.Body;
import dev.iafvivo.Boss;
import dev.iafvivo.Brute;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Num;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The cyclops drawn with Victor's model (rigs/ciclope.json, textures/entity/ciclope.png): it takes the place of Ice and
 * Fire's model inside Ice and Fire's own renderer, as with the dragons, so it is the same model alive, dying and dead,
 * and for any other mod that draws it. It walks like a very heavy man (the weight rolling from foot to foot, hips
 * dropping, the chest turning against the hips, the arms swinging late), and the ground shakes with each step. It
 * blinks, its pupil follows what it looks at, its chest turns with its head. It plays its own blows, its states
 * (reeling, limping on a failed knee, going down, getting up, shaking a climber off), and its knees bleed as they
 * are hurt. Sized to its hitbox, so what you see is what you hit.
 */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class CyclopsLook {
    private CyclopsLook() {}

    static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "textures/entity/ciclope.png");

    static final class St {
        final Anim.Pose pose = new Anim.Pose();
        String last; float lastWeight;
        final Anim.Pose fading = new Anim.Pose(), out = new Anim.Pose();
        float fadeFrom; float fadeT;
        float lastAge = Float.NaN, look = 1f, phys = 1f, ik = 1f;
        int step = Integer.MIN_VALUE;          // the last footfall (client tick)
        long stompSeen = -1, punchSeen = -1, fallSeen = -1;
    }
    private static final Map<EntityCyclops, St> STATES = new WeakHashMap<>();
    static St st(EntityCyclops c) { return STATES.computeIfAbsent(c, k -> new St()); }

    // ------------------------------------------------------------------------------------------- our model in theirs
    @EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Swap {
        @SubscribeEvent
        @SuppressWarnings({"unchecked", "rawtypes"})
        public static void layers(EntityRenderersEvent.AddLayers e) {
            dev.iafvivo.Safe.run("CyclopsLook.swap", () -> {
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("iceandfire", "cyclops");
                if (!BuiltInRegistries.ENTITY_TYPE.containsKey(id)) return;
                Rig rig = Rig.get("ciclope");
                if (rig == null) return;                                  // no rig: Ice and Fire's own cyclops
                EntityType t = BuiltInRegistries.ENTITY_TYPE.get(id);
                Object r = e.getRenderer(t);
                if (r == null) return;
                ((dev.iafvivo.mixin.RendererModelAccess) r).iafvivo$setModel(new Model(rig));
                ((dev.iafvivo.mixin.RendererShadowAccess) r).iafvivo$setShadow(2.4f);
            });
        }
    }

    /**
     * Ice and Fire's renderer turns it, scales it (2.25) and lifts it as for its own model; this one undoes the
     * scale and lift and sizes ours to the hitbox. Ice and Fire's texture is never used: ours is drawn.
     */
    static final class Model extends EntityModel<EntityCyclops> {
        final Rig rig;
        EntityCyclops cur;
        Model(Rig rig) { super(t -> RenderType.entityCutoutNoCull(SKIN)); this.rig = rig; }

        @Override
        public void setupAnim(EntityCyclops c, float limbSwing, float limbAmount, float age, float headYaw, float headPitch) {
            cur = c;
            float pt = Mth.clamp(age - c.tickCount, 0f, 1f);
            dev.iafvivo.Safe.run("CyclopsLook.pose", () -> pose(c, rig, st(c), pt));
        }

        @Override
        public void renderToBuffer(PoseStack ps, VertexConsumer vc, int light, int overlay, int color) {
            EntityCyclops c = cur;
            if (c == null) return;
            Body.RigData rd = Body.RigData.get("ciclope");
            float k = rd != null ? Body.scale(c, rd) : 2.25f;
            ps.pushPose();
            ps.translate(0f, 1.501f, 0f);
            ps.scale(k / 2.25f, k / 2.25f, k / 2.25f);
            ps.translate(0f, -1.501f + rig.ground / 16f, 0f);
            // its knees bleed as they are hurt: drawn apart, redder the worse they are
            Boss.ClientView v = Boss.CLIENT.get(c.getId());
            float kr = v != null ? v.kneeR() : 0f, kl = v != null ? v.kneeL() : 0f;
            if (kr < 0.02f && kl < 0.02f) rig.root.render(ps, vc, light, overlay, color);
            else {
                ModelPart r2 = rig.bones.get("rightleg2"), l2 = rig.bones.get("leftleg2");
                if (r2 != null) r2.getAllParts().forEach(p -> p.skipDraw = true);
                if (l2 != null) l2.getAllParts().forEach(p -> p.skipDraw = true);
                rig.root.render(ps, vc, light, overlay, color);
                rig.root.getAllParts().forEach(p -> p.skipDraw = true);
                if (r2 != null) { r2.getAllParts().forEach(p -> p.skipDraw = false); rig.root.render(ps, vc, light, overlay, tint(color, kr)); r2.getAllParts().forEach(p -> p.skipDraw = true); }
                if (l2 != null) { l2.getAllParts().forEach(p -> p.skipDraw = false); rig.root.render(ps, vc, light, overlay, tint(color, kl)); }
                rig.root.getAllParts().forEach(p -> p.skipDraw = false);
            }
            ps.popPose();
        }
    }

    static int tint(int color, float hurt) {
        float k = Mth.clamp(hurt, 0f, 1f);
        int a = color >>> 24, r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        g = Math.round(g * (1f - 0.7f * k)); b = Math.round(b * (1f - 0.75f * k)); r = Math.round(r * (1f - 0.15f * k));
        return a << 24 | r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------------------------------- the pose
    static Anim act(EntityCyclops c) {
        Object an = c.getAnimation();
        if (an == EntityCyclops.ANIMATION_ROAR) return Anim.get("ciclope_rugido");
        return null;
    }

    static final float FADE = 6f;            // ticks a clip takes to come in or go (it is heavy: nothing snaps)

    static void pose(EntityCyclops c, Rig rig, St s, float pt) {
        rig.reset();
        float age = c.tickCount + pt;
        long now = c.level().getGameTime();
        Boss.ClientView v = Boss.CLIENT.get(c.getId());
        int state = v == null ? Boss.NORMAL : Boss.stateOf(c);
        Brute.Sync b = Brute.CLIENT.get(c.getId());
        int move = b == null ? Brute.NONE : b.move();
        // ---- what it does: its state first, else its own move, else Ice and Fire's roar
        Anim clip = null; float t = 0f; boolean mir = false;
        if (v != null && state != Boss.NORMAL) {
            float rem = (v.left() - (now - v.at()) - pt) / 20f, el = (now - v.at() + pt) / 20f;
            if (rem > -0.2f) {
                if (state == Boss.DOWNED) {
                    String var = FALLS[Mth.clamp(v.fall(), 0, 2)];
                    Anim up = Anim.get("ciclope_levantar_" + var), fall = Anim.get("ciclope_cair_" + var);
                    float upLen = up != null ? up.length : 2f, fallLen = fall != null ? fall.length : 1.6f;
                    float total = (float) Num.chefe_caido_tempo + fallLen + upLen;
                    float e = total - rem;
                    if (rem <= upLen && up != null) { clip = up; t = upLen - rem; }
                    else if (fall != null && e < fallLen) { clip = fall; t = e; }
                    else { clip = Anim.get("ciclope_caido_" + var); t = e - fallLen; }
                } else if (state == Boss.STAGGERED) { clip = Anim.get(v.weak() ? "ciclope_cambaleando" : "ciclope_cambalear"); t = el; }
                else if (state == Boss.SHAKING) { clip = Anim.get("ciclope_sacudir"); t = el; }
            }
        }
        if (clip == null && move != Brute.NONE) {
            Anim a = Anim.get(Brute.clipName(move, b.arg()));
            float tt = (now - b.start() + pt) / 20f * Brute.ritmo();
            if (a != null && tt <= a.length) { clip = a; t = tt; mir = Brute.mirrored(move, b.arg()); }
        }
        if (clip == null) { clip = act(c); if (clip != null) t = (c.getAnimationTick() + pt) / 20f; }
        String name = clip == null ? null : clip.name + (mir ? "<" : "");
        if (!java.util.Objects.equals(name, s.last)) {
            s.fading.clear(); s.fading.d.putAll(s.pose.d); s.fading.lift = s.pose.lift;
            s.fadeFrom = s.lastWeight; s.fadeT = age;
            s.last = name;
        }
        float fadeK = Mth.clamp((age - s.fadeT) / FADE, 0f, 1f);
        fadeK = fadeK * fadeK * (3 - 2 * fadeK);
        // ---- layer 1: the base (standing, walking, running) and what it does over it
        Anim.Pose out = s.out;
        out.clear();
        CyclopsMotion.add(out, CyclopsMotion.base(c, age, pt), 1f);
        if (s.fadeFrom > 0f && fadeK < 1f) CyclopsMotion.over(out, s.fading, s.fadeFrom * (1f - fadeK));
        if (clip != null) {
            clip.sample(Math.max(0f, t), s.pose);
            if (mir) Brute.mirror(s.pose);
            CyclopsMotion.over(out, s.pose, fadeK);
            s.lastWeight = 1f;
        } else {
            s.pose.clear();
            if (fadeK >= 1f) s.lastWeight = 0f;
        }
        set(rig, out);
        // how much of each layer it gets now (eased: nothing switches on or off at once)
        boolean grabbing = move == Brute.GRAB || move == Brute.HEADGRAB;
        float lookT = state != Boss.NORMAL ? 0f : move == Brute.NONE || move == Brute.SNORT || move == Brute.FURY ? 1f
                : grabbing || move == Brute.EYE || move == Brute.BUTT || move == Brute.TURN ? 0.25f : 0.5f;
        float physT = state == Boss.DOWNED ? 0f : state == Boss.STAGGERED ? 0.35f : state == Boss.SHAKING ? 0.3f : move == Brute.NONE ? 1f : 0.5f;
        float ikT = state == Boss.DOWNED || move == Brute.BUTT ? 0f : state == Boss.SHAKING ? 0.6f : 1f;
        float dtk = Float.isNaN(s.lastAge) ? 1f : Mth.clamp(age - s.lastAge, 0f, 4f);
        s.lastAge = age;
        s.look = Alive.approach(s.look, lookT, 3f, dtk / 20f);
        s.phys = Alive.approach(s.phys, physT, 3f, dtk / 20f);
        s.ik = Alive.approach(s.ik, ikT, 4f, dtk / 20f);
        // ---- it looks where it looks: chest and head turn together, the pupil follows
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(pt, c.yHeadRotO, c.yHeadRot) - Mth.rotLerp(pt, c.yBodyRotO, c.yBodyRot));
        float pitch = Mth.lerp(pt, c.xRotO, c.getXRot());
        Entity look = lookAt(c);
        float eyeYaw = headYaw, eyePitch = pitch;
        if (look != null) {
            Vec3 eye = c.position().add(0, c.getBbHeight() * 0.88, 0), to = look.position().add(0, look.getBbHeight() * 0.7, 0).subtract(eye);
            float want = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90f;
            eyeYaw = Mth.wrapDegrees(want - Mth.rotLerp(pt, c.yBodyRotO, c.yBodyRot));
            eyePitch = (float) (-Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
        }
        float lw = s.look;
        float chest = Mth.clamp(eyeYaw, -50, 50) * 0.35f;
        add(rig, "UpperBody", 0, chest * Mth.DEG_TO_RAD * lw, 0);
        add(rig, "Head", Mth.clamp(eyePitch, -40, 40) * Mth.DEG_TO_RAD * 0.6f * lw, Mth.clamp(eyeYaw - chest, -55, 55) * Mth.DEG_TO_RAD * 0.85f * lw, 0);
        ModelPart pupil = rig.bones.get("Eye_1");
        if (pupil != null) {
            float headTurn = Mth.clamp(eyeYaw - chest, -55, 55) * 0.85f;
            pupil.x += -Mth.clamp((eyeYaw - chest - headTurn) / 20f, -1f, 1f) * 0.8f * lw;
            pupil.y += Mth.clamp((eyePitch - Mth.clamp(eyePitch, -40, 40) * 0.6f) / 25f, -1f, 1f) * 0.5f * lw;
        }
        // ---- layers 2 and 3: its weight on the move, and what hangs on it
        CyclopsMotion.secondary(c, rig, age, out.lift, s.phys, 1f);
        // ---- reaching for someone: the hand follows them until it closes
        if (move == Brute.GRAB && b.held() < 0 && clip != null) {
            float f = t / Math.max(0.1f, clip.length);
            float w = Mth.clamp((f - 0.06f) / 0.1f, 0f, 1f) * Mth.clamp((0.34f - f) / 0.06f, 0f, 1f);
            Entity tg = c.level().getEntity(b.target());
            if (w > 0f && tg != null) aimArm(c, rig, tg, pt, w);
        }
        // ---- layer 4: its feet on the ground under them
        CyclopsMotion.ground(c, rig, pt, s.ik);
        // ---- it blinks; blinded, its eye is gone
        ModelPart eye = rig.bones.get("Eye");
        if (eye != null && (c.tickCount + c.getId() * 7) % 70 < 3) eye.yScale = 0.12f;
        ModelPart ball = rig.bones.get("Eye_1");
        if (ball != null) ball.visible = !c.isBlinded();
        // ---- for the server-side geometry the client uses (climbing, reaching): this very pose
        Body.RigData rd = Body.RigData.get("ciclope");
        if (rd != null) {
            float[][] o = new float[rd.names.size()][];
            for (int i = 0; i < rd.named; i++) {
                ModelPart p = rig.bones.get(rd.names.get(i));
                o[i] = p == null ? null : new float[]{p.x, p.y, p.z, p.xRot, p.yRot, p.zRot};
            }
            for (int i = rd.named; i < o.length; i++) o[i] = null;
            Body.CLIENT_POSE.put(c.getId(), o);
        }
    }

    static final String[] FALLS = {"costas", "sentado", "brucos"};

    /** the pose (rest + change) on the model */
    static void set(Rig r, Anim.Pose pose) {
        for (var e : pose.d.entrySet()) {
            ModelPart p = r.bones.get(e.getKey());
            float[] rest = r.rest(e.getKey());
            if (p == null || rest == null) continue;
            float[] d = e.getValue();
            p.xRot = rest[3] + d[0]; p.yRot = rest[4] + d[1]; p.zRot = rest[5] + d[2];
        }
        ModelPart body = r.bones.get(r.firstBone);
        if (body != null) body.y -= pose.lift;
    }

    /** what it looks at: its target, else the nearest player close by */
    static Entity lookAt(EntityCyclops c) {
        Brute.Sync b = Brute.CLIENT.get(c.getId());
        if (b != null && b.target() >= 0) { Entity e = c.level().getEntity(b.target()); if (e != null && e.isAlive()) return e; }
        var p = Minecraft.getInstance().player;
        return p != null && p.distanceToSqr(c) < 24 * 24 && !p.isSpectator() ? p : null;
    }

    /** the right arm straight out toward someone (over the clip, by weight w) */
    static void aimArm(EntityCyclops c, Rig rig, Entity tg, float pt, float w) {
        ModelPart arm = rig.bones.get("rightarm"), fore = rig.bones.get("rightarm2");
        Vec3 sh = Body.joint(c, "rightarm", pt);
        if (arm == null || sh == null) return;
        Vec3 to = tg.position().add(0, tg.getBbHeight() * 0.5, 0).subtract(sh);
        float yaw = Mth.rotLerp(pt, c.yBodyRotO, c.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        double f = to.dot(fwd), r = to.dot(right), down = -to.y;
        float pitch = (float) Mth.atan2(f, down);                          // 0: straight down; pi/2: straight ahead
        float side = (float) Mth.atan2(r, Math.sqrt(f * f + down * down));
        arm.xRot = Mth.lerp(w, arm.xRot, -pitch);
        arm.zRot = Mth.lerp(w, arm.zRot, Mth.clamp(side, -0.8f, 0.8f));
        arm.yRot = Mth.lerp(w, arm.yRot, 0f);
        if (fore != null) fore.xRot = Mth.lerp(w, fore.xRot, -0.1f);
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

    // ------------------------------------------------------------------------------------------- the ground shakes
    static float shake;          // the camera's shake now (degrees, easing back)

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        shake *= 0.72f;
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        var me = mc.player;
        double range = Num.ciclope_tremor_alcance;
        for (EntityCyclops c : mc.level.getEntitiesOfClass(EntityCyclops.class, me.getBoundingBox().inflate(Math.max(range, 32)), x -> x.isAlive())) {
            St s = st(c);
            double dist = me.distanceTo(c);
            float near = (float) Math.max(0, 1 - dist / Math.max(1, range));
            long now = c.level().getGameTime();
            // a footfall: its cycle (driven by the ground it covers) puts a foot down
            Brute.Sync b = Brute.CLIENT.get(c.getId());
            int move = b == null ? Brute.NONE : b.move();
            Boss.ClientView v0 = Boss.CLIENT.get(c.getId());
            boolean rooted = v0 != null && Boss.stateOf(c) != Boss.NORMAL;
            int side = CyclopsMotion.tick(c, rooted, move != Brute.NONE);
            if (side != 0) {
                float kick = CyclopsMotion.m(c).kick;
                Vec3 foot = Body.joint(c, side > 0 ? "leftleg2" : "rightleg2", 1f);
                if (foot == null) foot = c.position();
                land(c, new Vec3(foot.x, c.getY(), foot.z), Math.round(10 * kick), 0.5f + 0.5f * kick);
                shake += (float) (Num.ciclope_tremor * near * (0.6f + 0.5f * kick));
            }
            // an idle growl now and then, deep in its chest
            if (move == Brute.NONE && !rooted && CyclopsMotion.m(c).spd < 0.1f && c.getRandom().nextInt(500) == 0) {
                c.level().playLocalSound(c.getX(), c.getY() + c.getBbHeight() * 0.8, c.getZ(), SoundEvents.RAVAGER_AMBIENT, SoundSource.HOSTILE, 1.4f, 0.4f, false);
                CyclopsMotion.m(c).jaw.v += 1.2f;
            }
            // its blows: the stomp and its weight dropped shake the ground, a punch or a sweep the air
            if (move != Brute.NONE) {
                Anim a = Anim.get(Brute.clipName(move, b.arg()));
                float f = a == null ? 0 : (now - b.start()) / 20f * Brute.ritmo() / a.length;
                if ((move == Brute.STOMP && f >= 0.5f || move == Brute.BUTT && f >= 0.42f) && s.stompSeen != b.start()) {
                    s.stompSeen = b.start();
                    Vec3 foot = Body.joint(c, move == Brute.STOMP ? "rightleg2" : "body", 1f);
                    land(c, foot == null ? c.position() : new Vec3(foot.x, c.getY(), foot.z), move == Brute.BUTT ? 90 : 50, 2f);
                    shake += (float) (Num.ciclope_tremor * (move == Brute.BUTT ? 6 : 4) * near);
                }
                if ((move == Brute.PUNCH || move == Brute.KICK || move == Brute.SWEEP) && f >= 0.45f && s.punchSeen != b.start()) {
                    s.punchSeen = b.start();
                    shake += (float) (Num.ciclope_tremor * 1.2 * near);
                    c.level().playLocalSound(c.getX(), c.getY() + c.getBbHeight() * 0.6, c.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.6f, 0.4f, false);
                }
            }
            // it went down: the ground takes all of it
            if (v0 != null && Boss.stateOf(c) == Boss.DOWNED) {
                Anim fall = Anim.get("ciclope_cair_" + FALLS[Mth.clamp(v0.fall(), 0, 2)]);
                float el = (now - v0.at()) / 20f;
                long key = v0.at();
                if (fall != null && el >= fall.length * 0.55f && s.fallSeen != key) {
                    s.fallSeen = key;
                    land(c, c.position(), 120, 2.5f);
                    shake += (float) (Num.ciclope_tremor * 7 * near);
                }
            }
            // its knees bleed
            Boss.ClientView v = Boss.CLIENT.get(c.getId());
            if (v != null) {
                bleed(c, "rightleg2", v.kneeR());
                bleed(c, "leftleg2", v.kneeL());
            }
        }
        shake = Math.min(shake, 8f);
    }

    static void land(EntityCyclops c, Vec3 at, int n, float vol) {
        var lvl = c.level();
        var state = lvl.getBlockState(net.minecraft.core.BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (!state.isAir()) for (int i = 0; i < n; i++)
            lvl.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x + (lvl.random.nextDouble() - 0.5) * 2.5, at.y + 0.1, at.z + (lvl.random.nextDouble() - 0.5) * 2.5, 0, 0.12, 0);
        lvl.playLocalSound(at.x, at.y, at.z, SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, vol, 0.45f, false);
        if (n > 20) lvl.playLocalSound(at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2f, 0.5f, false);
    }

    static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55f, 0.02f, 0.02f), 1.4f);
    static void bleed(LivingEntity c, String bone, float hurt) {
        if (hurt < 0.2f || c.getRandom().nextFloat() > hurt * 0.6f) return;
        Vec3 k = Body.joint(c, bone, 1f);
        if (k == null) return;
        c.level().addParticle(BLOOD, k.x + (c.getRandom().nextDouble() - 0.5) * 0.6, k.y + (c.getRandom().nextDouble() - 0.5) * 0.6, k.z + (c.getRandom().nextDouble() - 0.5) * 0.6, 0, -0.05, 0);
        if (c.getRandom().nextFloat() < hurt * 0.3f) c.level().addParticle(ParticleTypes.DRIPPING_LAVA, k.x, k.y, k.z, 0, 0, 0);
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (shake < 0.02f) return;
        float t = (float) (e.getPartialTick() + (Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0));
        e.setPitch(e.getPitch() + Mth.sin(t * 2.3f) * shake * 0.6f);
        e.setRoll(e.getRoll() + Mth.sin(t * 3.1f + 1f) * shake * 0.5f);
    }
}
