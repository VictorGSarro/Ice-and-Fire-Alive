package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Debug: the wild-dragon remover. Right click: the wild dragon in the crosshair (up to 128 blocks) is gone;
 * shift + right click: every wild dragon within 128 blocks. Tamed dragons are never touched.
 */
public final class Despawner extends Item {
    public static final DeferredHolder<Item, Item> ITEM = Saddle.ITEMS.register("dragon_despawner", () -> new Despawner());

    Despawner() { super(new Item.Properties().stacksTo(1)); }
    static void init() {}

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack st = p.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(st);
        int gone = 0;
        AABB around = p.getBoundingBox().inflate(128);
        if (p.isShiftKeyDown()) {
            for (EntityDragonBase d : level.getEntitiesOfClass(EntityDragonBase.class, around, x -> !x.isTame())) { d.discard(); gone++; }
        } else {
            Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
            EntityDragonBase best = null; double bestT = Double.MAX_VALUE;
            for (EntityDragonBase d : level.getEntitiesOfClass(EntityDragonBase.class, around, x -> !x.isTame())) {
                var hit = d.getBoundingBox().inflate(d.getBbWidth() * 0.5).clip(eye, eye.add(look.scale(128)));
                if (hit.isPresent() && hit.get().distanceTo(eye) < bestT) { bestT = hit.get().distanceTo(eye); best = d; }
            }
            if (best != null) { best.discard(); gone = 1; }
        }
        p.displayClientMessage(Component.translatable("iafvivo.despawner.done", gone), true);
        return InteractionResultHolder.success(st);
    }
}
