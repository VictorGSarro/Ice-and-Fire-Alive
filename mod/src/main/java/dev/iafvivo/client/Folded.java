package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Folded wings: the six membranes of a folded wing stack on each other, so while a wing is folded they are hidden and
 * only membranes 1 and 6 are drawn again (FoldedLayer), cut to the folded shape: a texture of their own next to the
 * skin, &lt;skin&gt;_asa.png (main jar). A skin without one keeps the usual membranes.
 * Folded is read off the drawn pose: the fingers close together (not fanned).
 */
public final class Folded {
    private Folded() {}
    static final Map<EntityDragonBase, boolean[]> FOLD = new WeakHashMap<>();
    private static final Map<ResourceLocation, Optional<ResourceLocation>> TEX = new HashMap<>();
    private static final Pattern SKIN = Pattern.compile("^(.*/)?([a-z]+_[1-5])(_sleeping)?\\.png$");
    static final String[] SIDES = {"R", "L"};

    /** after the pose is done: decides each wing and hides its membranes while folded */
    static void apply(TabulaModel m, EntityDragonBase d, boolean wingsOut) {
        boolean[] f = FOLD.computeIfAbsent(d, k -> new boolean[2]);
        ResourceLocation tex = d.isModelDead() ? null : asa(d);
        for (int i = 0; i < 2; i++) {
            String s = SIDES[i];
            AdvancedModelBox a2 = m.getCube("arm" + s + "2"), f1 = m.getCube("finger" + s + "1.1"), f4 = m.getCube("finger" + s + "4.1");
            if (tex == null || a2 == null || f1 == null || f4 == null) f[i] = false;
            else {
                // the fingers closed together = folded (the elbow says nothing: on the ground the wing-arm is a leg)
                float fan = angle(axis(f1), axis(f4));
                f[i] = !wingsOut && (f[i] ? fan < 75f : fan < 68f);
            }
            for (int k = 1; k <= 6; k++) {
                AdvancedModelBox b = m.getCube("membrane" + s + k);
                if (b != null) b.showModel = !f[i];
            }
        }
    }

    static boolean any(EntityDragonBase d) { boolean[] f = FOLD.get(d); return f != null && (f[0] || f[1]); }
    static boolean side(EntityDragonBase d, int i) { boolean[] f = FOLD.get(d); return f != null && f[i]; }

    private static final Matrix3f R = new Matrix3f();
    /** the long axis (y) of a box, in its parent's frame (Tabula: R = Rz Ry Rx) */
    private static Vector3f axis(AdvancedModelBox b) {
        R.rotationZYX(b.rotateAngleZ, b.rotateAngleY, b.rotateAngleX);
        return R.transform(new Vector3f(0, 1, 0));
    }
    private static float angle(Vector3f a, Vector3f b) { return (float) Math.toDegrees(a.angle(b)); }

    /** the folded-membrane texture of the skin this dragon wears, if the main jar has one */
    static ResourceLocation asa(EntityDragonBase d) {
        ResourceLocation main;
        try { main = com.github.alexthe666.iceandfire.enums.EnumDragonTextures.getTextureFromDragon(d); }
        catch (RuntimeException e) { return null; }
        if (main == null) return null;
        return TEX.computeIfAbsent(main, k -> {
            Matcher mt = SKIN.matcher(k.getPath());
            if (!mt.matches()) {
                org.slf4j.LoggerFactory.getLogger("iafvivo").warn("[IaF Vivo] skin {} not named like <colour>_<stage>.png: no folded wings for it", k);
                return Optional.empty();
            }
            ResourceLocation c = ResourceLocation.fromNamespaceAndPath(k.getNamespace(), (mt.group(1) == null ? "" : mt.group(1)) + mt.group(2) + "_asa.png");
            boolean has = Minecraft.getInstance().getResourceManager().getResource(c).isPresent();
            if (!has) org.slf4j.LoggerFactory.getLogger("iafvivo").warn("[IaF Vivo] no folded-wing texture {} (main jar older than v38?): wings stay as they are", c);
            else org.slf4j.LoggerFactory.getLogger("iafvivo").info("[IaF Vivo] folded-wing texture {} found", c);
            return has ? Optional.of(c) : Optional.empty();
        }).orElse(null);
    }

    /** resource packs reloaded: look again */
    public static void clear() { TEX.clear(); }

    @net.neoforged.fml.common.EventBusSubscriber(modid = dev.iafvivo.IafVivo.MODID, bus = net.neoforged.fml.common.EventBusSubscriber.Bus.MOD, value = net.neoforged.api.distmarker.Dist.CLIENT)
    public static final class Reload {
        @net.neoforged.bus.api.SubscribeEvent
        public static void reload(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) {
            e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> clear());
        }
    }
}
