package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.platform.InputConstants;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Ride;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Set;

/**
 * On a dragon's back: the hotbar gives way to the dragon's bars (health, hunger, stamina), the number keys and the
 * scroll wheel do nothing, E opens the dragon's inventory, and getting off is its own key (left Alt by default).
 */
public final class RideClient {
    private RideClient() {}

    static final KeyMapping DISMOUNT = new KeyMapping("key.iafvivo.dismount", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, "key.categories.iafvivo");

    /** only on a dragon's back (so they share keys with the hotbar without a clash) */
    static final net.neoforged.neoforge.client.settings.IKeyConflictContext RIDING = new net.neoforged.neoforge.client.settings.IKeyConflictContext() {
        @Override public boolean isActive() { return riding() != null && Minecraft.getInstance().screen == null; }
        @Override public boolean conflicts(net.neoforged.neoforge.client.settings.IKeyConflictContext other) { return other == this; }
    };
    /** the four roars: far, gentle, challenge, fear (1 to 4 by default, rebindable) */
    static final KeyMapping[] ROARS = {
            new KeyMapping("key.iafvivo.roar_far", RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_1, "key.categories.iafvivo"),
            new KeyMapping("key.iafvivo.roar_gentle", RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_2, "key.categories.iafvivo"),
            new KeyMapping("key.iafvivo.roar_challenge", RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_3, "key.categories.iafvivo"),
            new KeyMapping("key.iafvivo.roar_fear", RIDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_4, "key.categories.iafvivo")};

    static EntityDragonBase riding() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof EntityDragonBase d ? d : null;
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Keys {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(DISMOUNT); for (KeyMapping k : ROARS) e.register(k); }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        // before Minecraft reads the keys (else it takes the number keys for the hotbar first)
        public static void tick(ClientTickEvent.Pre e) {
            var mc = Minecraft.getInstance();
            EntityDragonBase d = riding();
            if (d == null) { while (DISMOUNT.consumeClick()) {} for (KeyMapping k : ROARS) while (k.consumeClick()) {} return; }
            while (DISMOUNT.consumeClick()) Net.toServer(new Ride.Key(Ride.K_DISMOUNT));
            // the roars (their own keys, 1-4 by default); the hotbar is put away: its keys do nothing up here
            for (int i = 0; i < ROARS.length; i++) while (ROARS[i].consumeClick()) Net.toServer(new dev.iafvivo.Roars.Roar(i));
            for (int i = 0; i < mc.options.keyHotbarSlots.length; i++) while (mc.options.keyHotbarSlots[i].consumeClick()) {}
            // only the dragon's commands: no dropping, swapping hands or picking blocks from its back
            while (mc.options.keyDrop.consumeClick()) {}
            while (mc.options.keySwapOffhand.consumeClick()) {}
            while (mc.options.keyPickItem.consumeClick()) {}
        }

        /** in a duel in the air the riders aren't drawn (thrown about with the bodies, they only get in the way) */
        @SubscribeEvent
        public static void hideRider(net.neoforged.neoforge.client.event.RenderLivingEvent.Pre<?, ?> e) {
            if (e.getEntity() instanceof net.minecraft.world.entity.player.Player p && p.getVehicle() instanceof EntityDragonBase d && dev.iafvivo.Grapple.locked(d))
                e.setCanceled(true);
        }

        @SubscribeEvent
        public static void scroll(InputEvent.MouseScrollingEvent e) {
            if (riding() != null && Minecraft.getInstance().screen == null) e.setCanceled(true);
        }

        /** E: the dragon's inventory instead of the player's */
        @SubscribeEvent
        public static void open(ScreenEvent.Opening e) {
            if (e.getNewScreen() instanceof InventoryScreen && riding() != null) {
                e.setCanceled(true);
                Net.toServer(new Ride.Key(Ride.K_INVENTORY));
            }
        }

        static final Set<ResourceLocation> HIDDEN = Set.of(VanillaGuiLayers.HOTBAR, VanillaGuiLayers.SELECTED_ITEM_NAME, VanillaGuiLayers.VEHICLE_HEALTH,
                VanillaGuiLayers.JUMP_METER, VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL);

        @SubscribeEvent
        public static void hide(RenderGuiLayerEvent.Pre e) {
            if (!HIDDEN.contains(e.getName()) || riding() == null) return;
            e.setCanceled(true);
            if (e.getName().equals(VanillaGuiLayers.HOTBAR)) draw(e.getGuiGraphics(), riding());
        }
    }

    static void small(GuiGraphics g, Component c, float cx, float y, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(0.6f, 0.6f, 1f);
        g.drawCenteredString(Minecraft.getInstance().font, c, 0, 0, color);
        g.pose().popPose();
    }

    /**
     * Locked on one of two dragons in a hold: both their names (a rider's face by a ridden one's name; nothing by a
     * wild one), the one locked on marked; the arrow keys switch, attacking close by clings on to it
     */
    static void targets(GuiGraphics g, EntityDragonBase d, int x, int y, int w) {
        EntityDragonBase[] two = Aim.pair(d);
        if (two == null) return;
        int gy = y - 16;
        g.fill(x - 2, gy - 9, x + w + 2, gy + 7, 0x99000000);
        // two of the same name (two wild fire dragons): [A] and [B], so it is clear which is which
        boolean same = two[0].getDisplayName().getString().equals(two[1].getDisplayName().getString());
        name(g, two[0], same ? " [A]" : "", x + w / 4f, gy - 6, two[0] == Aim.locked);
        name(g, two[1], same ? " [B]" : "", x + 3 * w / 4f, gy - 6, two[1] == Aim.locked);
        small(g, Component.translatable("iafvivo.hud.keys_targets", Aim.PICK_LEFT.getTranslatedKeyMessage(), Aim.PICK_RIGHT.getTranslatedKeyMessage(),
                Minecraft.getInstance().options.keyAttack.getTranslatedKeyMessage()), x + w / 2f, gy + 1, 0xFFFFE080);
    }
    static void name(GuiGraphics g, EntityDragonBase t, String tag, float cx, float y, boolean picked) {
        var font = Minecraft.getInstance().font;
        Component base = t.getDisplayName().copy().append(tag);
        Component n = picked ? Component.literal("» ").append(base).append(" «") : base;
        float tw = font.width(n) * 0.6f;
        small(g, n, cx, y, picked ? 0xFFFFE080 : 0xFFBBBBBB);
        if (!t.getPassengers().isEmpty() && t.getPassengers().get(0) instanceof net.minecraft.client.player.AbstractClientPlayer pl)
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, pl.getSkin(), Math.round(cx - tw / 2f - 7), Math.round(y - 0.5f), 6);
        // your dragon's pair: a little heart after its name
        if (t.getId() == Ride.clientMate) g.blitSprite(HEART, Math.round(cx + tw / 2f + 1), Math.round(y - 0.5f), 6, 6);
    }
    static final ResourceLocation HEART = ResourceLocation.withDefaultNamespace("hud/heart/full");

    /** the dragon's bars where the hotbar was: health across, hunger and stamina side by side under it */
    static void draw(GuiGraphics g, EntityDragonBase d) {
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        int w = 182, x = g.guiWidth() / 2 - w / 2, y = g.guiHeight() - 22;
        g.fill(x - 2, y - 2, x + w + 2, y + 20, 0x88000000);
        float hp = d.getMaxHealth() > 0 ? d.getHealth() / d.getMaxHealth() : 0f;
        boolean ours = Ride.clientDragon == d.getId();
        float hunger = (ours ? Ride.clientHunger : d.getHunger()) / 100f, st = ours ? Ride.clientStamina / 100f : 1f;
        bar(g, x, y, w, 6, hp, 0xFF5A1010, 0xFFD83030);
        int half = (w - 4) / 2;
        bar(g, x, y + 9, half, 5, hunger, 0xFF4A3010, 0xFFE08A28);
        bar(g, x + half + 4, y + 9, half, 5, st, 0xFF3A3A10, st > 0.25f ? 0xFFE8D040 : 0xFFE05020);
        var font = mc.font;
        Entity held = dev.iafvivo.Grapple.helping(d);
        if (held != null) {
            // clinging on as the third: whom it holds, and the keys
            int gy = y - 16;
            g.fill(x - 2, gy - 9, x + w + 2, gy + 7, 0x99000000);
            small(g, Component.translatable("iafvivo.hud.helping", held.getDisplayName()), x + w / 2f, gy - 6, 0xFFFFFFFF);
            Component keys = Component.translatable("iafvivo.hud.keys_help", mc.options.keyAttack.getTranslatedKeyMessage(), mc.options.keyUse.getTranslatedKeyMessage());
            if (Controls.holdMode == 1) keys = keys.copy().append("   —   ").append(Component.translatable("iafvivo.hud.mode_bite"));
            small(g, keys, x + w / 2f, gy + 1, 0xFFFFE080);
        } else if (!dev.iafvivo.Grapple.locked(d)) targets(g, d, x, y, w);
        if (dev.iafvivo.Grapple.locked(d) && held == null) {
            // who is winning: grip against grip, health against health; the marker leans to the stronger side
            int gy = y - 16;
            g.fill(x - 2, gy - 9, x + w + 2, gy + 7, 0x99000000);
            var other = dev.iafvivo.Grapple.partner(d);
            Component label;
            Component keys;
            if (dev.iafvivo.Grapple.charging(d)) {
                label = Component.translatable("iafvivo.hud.charging");
                keys = Component.translatable("iafvivo.hud.keys_charge");
                bar(g, x, gy, w, 4, 1f, 0xFF303030, 0xFFE0A030);
            } else if (dev.iafvivo.Grapple.climbing(d)) {
                // how high (100 over the ground is where they charge)
                float from = dev.iafvivo.Grapple.clientClimbFrom, top = dev.iafvivo.Grapple.clientTop;
                float up = top - from > 1f ? Math.max(0f, Math.min(1f, (float) (d.getY() + d.getBbHeight() * 0.5 - from) / (top - from))) : 1f;
                label = Component.translatable("iafvivo.hud.climbing");
                keys = Component.translatable("iafvivo.hud.keys_circle", Aim.LOCK.getTranslatedKeyMessage())
                        .append("   •   ").append(Component.translatable("iafvivo.hud.altitude"));
                bar(g, x, gy, w, 4, up, 0xFF303030, 0xFF909090);
            } else {
                keys = Component.translatable("iafvivo.hud.keys_hold", mc.options.keyAttack.getTranslatedKeyMessage(), mc.options.keyUse.getTranslatedKeyMessage());
                if (Controls.holdMode != 0) keys = keys.copy().append("   —   ").append(Component.translatable(Controls.holdMode == 1 ? "iafvivo.hud.mode_bite" : "iafvivo.hud.mode_free"));
                float myHp = d.getHealth() / Math.max(1f, d.getMaxHealth());
                float otHp = other instanceof net.minecraft.world.entity.LivingEntity l ? l.getHealth() / Math.max(1f, l.getMaxHealth()) : 0.5f;
                float grip = dev.iafvivo.Grapple.clientGrip >= 0 ? (dev.iafvivo.Grapple.clientGrip - dev.iafvivo.Grapple.clientOtherGrip) / 100f : 0f;
                float score = Math.max(-1f, Math.min(1f, grip * 0.6f + (myHp - otHp) * 0.6f));
                g.fill(x, gy, x + w / 2, gy + 4, 0xFF2E6B2E);
                g.fill(x + w / 2, gy, x + w, gy + 4, 0xFF7A2626);
                int mx = x + w / 2 + Math.round(score * w / 2f);
                g.fill(mx - 1, gy - 2, mx + 2, gy + 6, 0xFFFFFFFF);
                label = Component.translatable(score > 0.15f ? "iafvivo.hud.winning" : score < -0.15f ? "iafvivo.hud.losing" : "iafvivo.hud.even");
            }
            g.pose().pushPose();
            g.pose().translate(x + w / 2f, gy - 8, 0);
            g.pose().scale(0.6f, 0.6f, 1f);
            g.drawCenteredString(font, label, 0, 0, 0xFFFFFFFF);
            g.pose().popPose();
            // which buttons do what right now
            g.fill(x - 2, gy - 21, x + w + 2, gy - 10, 0x99000000);
            g.pose().pushPose();
            g.pose().translate(x + w / 2f, gy - 19, 0);
            g.pose().scale(0.6f, 0.6f, 1f);
            g.drawCenteredString(font, keys, 0, 0, 0xFFFFE080);
            g.pose().popPose();
        }
        g.pose().pushPose();
        g.pose().translate(x, y - 1, 0);
        g.pose().scale(0.6f, 0.6f, 1f);
        String hpTxt = Math.round(d.getHealth()) + "/" + Math.round(d.getMaxHealth());
        g.drawString(font, d.getDisplayName(), 2, -9, 0xFFFFFFFF);
        g.drawString(font, hpTxt, (int) (w / 0.6f) - font.width(hpTxt) - 2, -9, 0xFFFFC0C0);
        g.drawString(font, Component.translatable("iafvivo.hud.hunger"), 2, 25, 0xFFFFD8A0);
        g.drawString(font, Component.translatable("iafvivo.hud.stamina"), (int) ((half + 4) / 0.6f) + 2, 25, 0xFFFFF0A0);
        g.pose().popPose();
    }
    static void bar(GuiGraphics g, int x, int y, int w, int h, float f, int bg, int fg) {
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + Math.round(w * Math.max(0f, Math.min(1f, f))), y + h, fg);
        g.fill(x, y, x + w, y + 1, 0x30FFFFFF);
    }
}
