package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.iafvivo.Orders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * The staff's radial menu (as in Ark): a ring of orders around the cursor. Left click picks; on the settings
 * (wander, temper, distance) left click goes to the next choice and right click back, and the menu stays open.
 */
public final class StaffScreen extends Screen {
    private final int dragon;
    private final String name;
    private int command, wander, temper, follow;
    private boolean home;
    private int bond, bondTier = -1;
    private int hover = -1;
    private float open;

    private static final int SIT = 0, FOLLOW = 1, WANDER = 2, DIST = 3, MODE = 4, TEMPER = 5, HOME = 6, NEST = 7, INV = 8, N = 9;

    StaffScreen(Orders.Menu m) {
        super(Component.translatable("iafvivo.staff.title"));
        dragon = m.dragon(); name = m.name(); bond = m.bond() >> 3; bondTier = m.bond() & 7; command = m.command(); home = m.home(); wander = m.wander(); temper = m.temper(); follow = m.follow();
    }

    public static void open(Orders.Menu m) { Minecraft.getInstance().setScreen(new StaffScreen(m)); }

    @Override public boolean isPauseScreen() { return false; }

    private EntityDragonBase target() {
        var lvl = Minecraft.getInstance().level;
        return lvl != null && lvl.getEntity(dragon) instanceof EntityDragonBase d && d.isAlive() ? d : null;
    }

    @Override public void tick() {
        var lvl = Minecraft.getInstance().level;
        EntityDragonBase d = target();
        // it may be far beyond sight (its flute): only a dragon this client sees and that is gone closes the menu
        if (lvl != null && d == null && lvl.getEntity(dragon) != null) onClose();
    }

    private float rIn() { return Math.min(width, height) * 0.13f; }
    private float rOut() { return Math.min(width, height) * 0.40f; }

    private int at(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0, r = Math.sqrt(dx * dx + dy * dy);
        if (r < rIn() * 0.8 || r > rOut() * 1.25) return -1;
        double a = Math.atan2(dx, -dy);                                   // 0 at the top, clockwise
        if (a < 0) a += Math.PI * 2;
        return (int) Math.floor((a / (Math.PI * 2)) * N + 0.5) % N;
    }

    private boolean active(int i) {
        return switch (i) {
            case SIT -> command == 1;
            case FOLLOW -> command == 2;
            case WANDER -> command == 0;
            case HOME -> home;
            default -> false;
        };
    }
    private boolean enabled(int i) { return i != NEST || home; }

    private Component label(int i) {
        return Component.translatable(switch (i) {
            case SIT -> "iafvivo.staff.sit";
            case FOLLOW -> "iafvivo.staff.follow";
            case WANDER -> "iafvivo.staff.wander";
            case DIST -> "iafvivo.staff.distance";
            case MODE -> "iafvivo.staff.wander_mode";
            case TEMPER -> "iafvivo.staff.temper";
            case HOME -> home ? "iafvivo.staff.home_remove" : "iafvivo.staff.home_set";
            case NEST -> "iafvivo.staff.nest";
            default -> "iafvivo.staff.inventory";
        });
    }
    private Component value(int i) {
        return switch (i) {
            case DIST -> Component.translatable("iafvivo.staff.follow." + follow);
            case MODE -> Component.translatable("iafvivo.staff.wander." + wander);
            case TEMPER -> Component.translatable("iafvivo.staff.temper." + temper);
            case FOLLOW -> Component.translatable("iafvivo.staff.follow." + follow);
            case WANDER -> Component.translatable("iafvivo.staff.wander." + wander);
            default -> null;
        };
    }

    private static void wedge(Matrix4f m, float cx, float cy, float r0, float r1, double a0, double a1, int col) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int steps = 12;
        for (int k = 0; k < steps; k++) {
            double s = a0 + (a1 - a0) * k / steps, e = a0 + (a1 - a0) * (k + 1) / steps;
            float sx = (float) Math.sin(s), sy = (float) -Math.cos(s), ex = (float) Math.sin(e), ey = (float) -Math.cos(e);
            b.addVertex(m, cx + sx * r0, cy + sy * r0, 0).setColor(col);
            b.addVertex(m, cx + ex * r1, cy + ey * r1, 0).setColor(col);
            b.addVertex(m, cx + sx * r1, cy + sy * r1, 0).setColor(col);
            b.addVertex(m, cx + sx * r0, cy + sy * r0, 0).setColor(col);
            b.addVertex(m, cx + ex * r0, cy + ey * r0, 0).setColor(col);
            b.addVertex(m, cx + ex * r1, cy + ey * r1, 0).setColor(col);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        open = Math.min(1f, open + partial * 0.0f + 0.12f);
        hover = at(mx, my);
        float cx = width / 2f, cy = height / 2f;
        float k = 0.85f + 0.15f * open;
        float r0 = rIn() * k, r1 = rOut() * k;
        Matrix4f m = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        double step = Math.PI * 2 / N, gap = 0.025;
        for (int i = 0; i < N; i++) {
            double a0 = (i - 0.5) * step + gap, a1 = (i + 0.5) * step - gap;
            int base = !enabled(i) ? 0x70202020 : active(i) ? 0xB0305A3A : 0x9A141414;
            if (i == hover && enabled(i)) base = active(i) ? 0xD0408050 : 0xC8584020;
            wedge(m, cx, cy, r0, r1, a0, a1, base);
            if (active(i)) wedge(m, cx, cy, r1 - 3, r1, a0, a1, 0xF070C080);
        }
        wedge(m, cx, cy, 0, r0 - 4, 0, Math.PI * 2, 0x90101010);
        RenderSystem.disableBlend();

        var font = Minecraft.getInstance().font;
        // the words small (scaled), so nine choices fit round the ring without running into each other
        float ts = Mth.clamp((r1 - r0) / 70f, 0.55f, 0.8f);
        for (int i = 0; i < N; i++) {
            double a = i * step;
            float rr = (r0 + r1) / 2f;
            float x = (float) (cx + Math.sin(a) * rr), y = (float) (cy - Math.cos(a) * rr);
            int col = !enabled(i) ? 0xFF777777 : i == hover ? 0xFFFFE9A0 : 0xFFEDEDED;
            Component l = label(i), v = value(i);
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(ts, ts, 1f);
            if (v == null) g.drawCenteredString(font, l, 0, -4, col);
            else {
                g.drawCenteredString(font, l, 0, -10, col);
                g.drawCenteredString(font, v, 0, 2, i == hover ? 0xFFFFD060 : 0xFFB8C8B8);
            }
            g.pose().popPose();
        }
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        float cs = Mth.clamp(r0 / 60f, 0.55f, 0.85f);
        g.pose().scale(cs, cs, 1f);
        g.drawCenteredString(font, name.isEmpty() ? title : Component.literal(name), 0, -14, 0xFFFFFFFF);
        if (bondTier >= 0) g.drawCenteredString(font, Component.translatable("iafvivo.bond." + bondTier).append(" (" + bond + ")"), 0, -3, BOND_COL[bondTier]);
        Component hint = hover >= DIST && hover <= TEMPER ? Component.translatable("iafvivo.staff.hint_cycle") : Component.translatable("iafvivo.staff.hint");
        g.drawCenteredString(font, hint, 0, 8, 0xFF9A9A9A);
        g.pose().popPose();
    }
    static final int[] BOND_COL = {0xFFE04040, 0xFFE09040, 0xFFD0D0D0, 0xFF80D080, 0xFFFF80C0};

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}

    private void send(int action, int value) { Net.toServer(new Orders.Order(dragon, action, value)); }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = at(mx, my);
        if (i < 0) { if (button == 0) onClose(); return true; }
        if (!enabled(i)) return true;
        int dir = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1;
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
        switch (i) {
            case SIT -> { send(Orders.A_COMMAND, 1); onClose(); }
            case FOLLOW -> { send(Orders.A_COMMAND, 2); onClose(); }
            case WANDER -> { send(Orders.A_COMMAND, 0); onClose(); }
            case DIST -> { follow = Math.floorMod(follow + dir, 3); send(Orders.A_FOLLOW, follow); }
            case MODE -> { wander = Math.floorMod(wander + dir, 3); send(Orders.A_WANDER, wander); }
            case TEMPER -> { temper = Math.floorMod(temper + dir, 3); send(Orders.A_TEMPER, temper); }
            case HOME -> { send(Orders.A_HOME, 0); onClose(); }
            case NEST -> { send(Orders.A_NEST, 0); onClose(); }
            default -> { send(Orders.A_INVENTORY, 0); onClose(); }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (Minecraft.getInstance().options.keyInventory.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
