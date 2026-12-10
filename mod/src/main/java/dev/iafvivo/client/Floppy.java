package dev.iafvivo.client;

import com.mojang.math.Axis;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Ragdoll;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** ragdoll: in the jaws it hangs and flops with the shaking; thrown, it tumbles head over heels until it lands */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class Floppy {
    private Floppy() {}

    record Flop(long start, long until, boolean held, float seed) {}
    /** flung: broken until it is gone (or a good while after landing) */
    static final Map<Integer, long[]> BROKEN = new ConcurrentHashMap<>();   // {since, landed at}
    static final Map<Integer, Flop> FLOPS = new ConcurrentHashMap<>();

    public static void start(Ragdoll.Flop p) {
        var lvl = Minecraft.getInstance().level;
        if (lvl == null) return;
        long now = lvl.getGameTime();
        FLOPS.put(p.entity(), new Flop(now, now + p.ticks(), p.held(), (float) Math.random() * 6f));
        if (!p.held()) BROKEN.put(p.entity(), new long[]{now, Long.MAX_VALUE});
    }

    @SubscribeEvent
    public static void pre(RenderLivingEvent.Pre<?, ?> e) {
        LivingEntity en = e.getEntity();
        Flop f = FLOPS.get(en.getId());
        if (f == null) return;
        long now = en.level().getGameTime();
        if (now > f.until() || (!f.held() && now - f.start() > 6 && en.onGround())) { FLOPS.remove(en.getId()); return; }
        float t = (now - f.start()) + e.getPartialTick();
        float h = en.getBbHeight() * 0.5f;
        var ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(0, h, 0);
        if (f.held()) {
            // hanging limp, thrown about by the shaking
            ps.mulPose(Axis.ZP.rotationDegrees(70f * Mth.sin(t * 0.9f + f.seed())));
            ps.mulPose(Axis.XP.rotationDegrees(55f + 30f * Mth.sin(t * 1.3f + f.seed())));
            ps.mulPose(Axis.YP.rotationDegrees(25f * Mth.sin(t * 0.7f)));
        } else {
            // flung: tumbling over and over
            ps.mulPose(Axis.ZP.rotationDegrees(t * 23f + f.seed() * 20f));
            ps.mulPose(Axis.XP.rotationDegrees(t * 17f));
        }
        ps.translate(0, -h, 0);
        en.walkAnimation.setSpeed(1.5f);          // legs flailing
        FLOPPING.set(Boolean.TRUE);
    }

    private static final Map<Class<?>, java.lang.reflect.Field[]> PARTS = new ConcurrentHashMap<>();
    static java.lang.reflect.Field[] parts(Class<?> c) {
        return PARTS.computeIfAbsent(c, k -> {
            java.util.List<java.lang.reflect.Field> l = new java.util.ArrayList<>();
            for (Class<?> x = k; x != null && x != Object.class; x = x.getSuperclass())
                for (var f : x.getDeclaredFields())
                    if (net.minecraft.client.model.geom.ModelPart.class.isAssignableFrom(f.getType()) && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        try { f.setAccessible(true); l.add(f); } catch (Exception ignored) {}
                    }
            return l.toArray(new java.lang.reflect.Field[0]);
        });
    }

    /** after the pose is set: every part of the body wrenched to a fixed, random-looking angle (limp, broken) */
    public static void breakBody(LivingEntity e, net.minecraft.client.model.EntityModel<?> model, float partial) {
        long[] b = BROKEN.get(e.getId());
        if (b == null) return;
        long now = e.level().getGameTime();
        if (e.onGround() && b[1] == Long.MAX_VALUE && now - b[0] > 6) b[1] = now;
        if (now - b[1] > 200 || now - b[0] > 600) { BROKEN.remove(e.getId()); return; }
        float k = Math.min(1f, (now - b[0] + partial) / 6f);
        java.util.Set<net.minecraft.client.model.geom.ModelPart> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        int n = 0;
        for (var f : parts(model.getClass())) {
            try {
                var root = (net.minecraft.client.model.geom.ModelPart) f.get(model);
                if (root == null) continue;
                for (var part : root.getAllParts().toList()) {
                    if (!seen.add(part)) continue;
                    float h = (float) Math.sin(e.getId() * 12.9898 + n * 78.233) * 43758.5453f;
                    h -= (float) Math.floor(h);
                    float h2 = (float) Math.sin(e.getId() * 4.1 + n * 17.3) * 9631.7f; h2 -= (float) Math.floor(h2);
                    // on top of this frame's pose (put back after drawing: the model is shared by its whole kind)
                    float[] base = {part.xRot, part.yRot, part.zRot};
                    CHANGED.get().add(new Object[]{part, part.xRot, part.yRot, part.zRot});
                    part.xRot = base[0] + k * (h - 0.5f) * 2.6f;
                    part.zRot = base[2] + k * (h2 - 0.5f) * 2.2f;
                    part.yRot = base[1] + k * (h * h2 - 0.25f) * 1.6f;
                    n++;
                }
            } catch (Exception ignored) {}
        }
    }

    /** the parts changed for this one creature, put back after it is drawn (the model is shared by all of its kind) */
    static final ThreadLocal<java.util.List<Object[]>> CHANGED = ThreadLocal.withInitial(java.util.ArrayList::new);
    public static void restore() {
        var l = CHANGED.get();
        if (l.isEmpty()) return;
        for (Object[] o : l) { var p = (net.minecraft.client.model.geom.ModelPart) o[0]; p.xRot = (float) o[1]; p.yRot = (float) o[2]; p.zRot = (float) o[3]; }
        l.clear();
    }

    private static final ThreadLocal<Boolean> FLOPPING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @SubscribeEvent
    public static void post(RenderLivingEvent.Post<?, ?> e) {
        if (FLOPPING.get()) { FLOPPING.set(Boolean.FALSE); e.getPoseStack().popPose(); }
    }
}
