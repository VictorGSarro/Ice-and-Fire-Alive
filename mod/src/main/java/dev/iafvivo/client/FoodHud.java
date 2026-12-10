package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.client.gui.GuiDragon;
import dev.iafvivo.Feeding;
import dev.iafvivo.IafVivo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.ArrayList;
import java.util.List;

/** in the dragon's inventory, under its armour slots: its favourite food (a slot to look at, not to use) and its day */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class FoodHud {
    private FoodHud() {}
    static Feeding.Info last;

    public static void info(Feeding.Info i) { last = i; }

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post e) {
        if (!(e.getScreen() instanceof GuiDragon s) || last == null) return;
        GuiGraphics g = e.getGuiGraphics();
        int x = s.getGuiLeft() + 152, y = s.getGuiTop() + 53;
        // a slot like the others
        g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        g.fill(x, y, x + 17, y + 1, 0xFF373737); g.fill(x, y, x + 1, y + 17, 0xFF373737);
        g.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF); g.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
        Feeding.Fav f = Feeding.byKey(last.fav());
        ItemStack icon = new ItemStack(f.icon());
        g.renderItem(icon, x + 1, y + 1);
        // the day: how much it ate of what it needs (gold while it keeps double days)
        float k = last.need() <= 0 ? 0 : Math.min(1f, last.eaten() / (float) last.need());
        g.fill(x, y + 19, x + 18, y + 22, 0xFF2A2A2A);
        g.fill(x + 1, y + 20, x + 1 + Math.round(16 * k), y + 21, k >= 1f ? 0xFF55DD55 : 0xFFDD9933);
        for (int b = 0; b < last.bonus(); b++) g.fill(x + 1 + b * 4, y + 23, x + 4 + b * 4, y + 25, 0xFFFFD040);
        int mx = e.getMouseX(), my = e.getMouseY();
        if (mx >= x && mx < x + 18 && my >= y && my < y + 26) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.translatable("iafvivo.food.fav", icon.getHoverName(), Component.translatable("iafvivo.food.fav." + f.key())));
            tip.add(Component.translatable("iafvivo.food.today", last.eaten(), last.need()));
            tip.add(Component.translatable(last.eaten() >= last.need() ? "iafvivo.food.will_grow" : "iafvivo.food.wont_grow"));
            if (last.bonus() > 0) tip.add(Component.translatable("iafvivo.food.double", last.bonus()));
            g.renderComponentTooltip(Minecraft.getInstance().font, tip, mx, my);
        }
    }
}
