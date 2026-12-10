package com.github.alexthe666.iceandfire.client.texture;

import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.enums.EnumDragonTextures;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EquipmentSlot;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * GoT build: the dragon armour is painted straight into the dragon's skin texture (one draw, nothing to
 * depth-fight with shaders). Called from RenderDragonBase.getTextureLocation. Armour textures (512x256) are
 * scaled to the skin size (1024x512). The original armour layer still runs and draws the same pixels on top.
 */
public final class GotArmorSkin {
    private GotArmorSkin() {}

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();
    private static int counter = 0;

    public static ResourceLocation wrap(ResourceLocation orig, EntityDragonBase e) {
        if (e == null || orig == null) return orig;
        try {
            StringBuilder key = new StringBuilder(orig.toString());
            boolean any = false;
            for (EquipmentSlot s : SLOTS) {
                int o = e.getArmorOrdinal(e.getItemBySlot(s));
                key.append('_').append(o);
                if (o != 0) any = true;
            }
            if (!any) return orig;
            String k = key.toString();
            ResourceLocation done = CACHE.get(k);
            if (done != null) return done;
            ResourceLocation out = build(e, orig);
            CACHE.put(k, out);
            return out;
        } catch (Throwable t) {
            return orig;
        }
    }

    private static ResourceLocation build(EntityDragonBase e, ResourceLocation orig) {
        try {
            List<ResourceLocation> layers = new ArrayList<>();
            layers.add(EnumDragonTextures.getTextureFromDragon(e));
            if (e.isMale() && !e.isSkeletal()) {
                EnumDragonTextures en = EnumDragonTextures.getDragonEnum(e);
                layers.add(e.dragonType == DragonType.FIRE ? en.FIRE_MALE_OVERLAY
                        : e.dragonType == DragonType.ICE ? en.ICE_MALE_OVERLAY : en.LIGHTNING_MALE_OVERLAY);
            }
            for (EquipmentSlot s : SLOTS) {
                EnumDragonTextures.Armor a = EnumDragonTextures.Armor.getArmorForDragon(e, s);
                if (a == null || a == EnumDragonTextures.Armor.EMPTY) continue;
                layers.add(e.dragonType == DragonType.FIRE ? a.FIRETEXTURE
                        : e.dragonType == DragonType.ICE ? a.ICETEXTURE : a.LIGHTNINGTEXTURE);
            }
            ResourceManager rm = Minecraft.getInstance().getResourceManager();
            NativeImage img = read(rm, layers.get(0));
            if (img == null) return orig;
            int W = img.getWidth(), H = img.getHeight();
            for (int li = 1; li < layers.size(); li++) {
                NativeImage over = read(rm, layers.get(li));
                if (over == null) continue;
                int w = over.getWidth(), h = over.getHeight();
                for (int y = 0; y < H; y++) {
                    int sy = y * h / H;
                    for (int x = 0; x < W; x++) {
                        int c = over.getPixelRGBA(x * w / W, sy);
                        int alpha = (c >>> 24) & 0xFF;
                        if (alpha == 0) continue;
                        if (alpha == 255) { img.setPixelRGBA(x, y, c); continue; }
                        int b = img.getPixelRGBA(x, y);
                        img.setPixelRGBA(x, y, mix(b, c, alpha));
                    }
                }
                over.close();
            }
            ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("iceandfire", "got_armored_skin_" + (counter++));
            Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(img));
            return rl;
        } catch (Throwable t) {
            return orig;
        }
    }

    private static int mix(int b, int c, int a) {
        int r = 0;
        for (int sh = 0; sh < 24; sh += 8) {
            int cb = (b >>> sh) & 0xFF, cc = (c >>> sh) & 0xFF;
            r |= ((cb * (255 - a) + cc * a) / 255) << sh;
        }
        int ab = (b >>> 24) & 0xFF;
        return r | (Math.max(ab, a) << 24);
    }

    private static NativeImage read(ResourceManager rm, ResourceLocation rl) {
        if (rl == null) return null;
        Optional<Resource> r = rm.getResource(rl);
        if (r.isEmpty()) return null;
        try (InputStream in = r.get().open()) {
            return NativeImage.read(in);
        } catch (Exception ex) {
            return null;
        }
    }
}
