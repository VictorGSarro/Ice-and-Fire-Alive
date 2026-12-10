package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.api.FoodUtils;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import dev.iafvivo.Acts;
import dev.iafvivo.Orders;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The staff opens the orders menu (instead of cycling stand / sit / follow); shift + right click with an empty hand
 * strokes the dragon (its inventory is in the staff's menu now); eating from the hand, refusing food when full, and
 * refusing anyone but its owner play their animations. The flute, used on it, is bound to it.
 */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonInteractMixin {
    @Inject(method = "mobInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"), cancellable = true)
    private void iafvivo$interact(Player p, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        EntityDragonBase d = (EntityDragonBase) (Object) this;
        ItemStack st = p.getItemInHand(hand);
        // the creative (purple) dragon meal: a day older at once, as the dragon meal was in Ice and Fire (it still tames, as before)
        if (!d.level().isClientSide && !d.isModelDead() && st.getItem() == IafItemRegistry.CREATIVE_DRAGON_MEAL.get() && (!d.isTame() || d.isOwnedBy(p)))
            dev.iafvivo.Feeding.growNow(d, 1);
        if (!d.isTame() || d.isModelDead()) return;
        boolean server = !d.level().isClientSide;
        if (!d.isOwnedBy(p)) {
            if (server && hand == InteractionHand.MAIN_HAND && !d.isSleeping() && !d.isVehicle()) Acts.play(d, Acts.REFUSE, 0, 60);
            return;
        }
        if (st.getItem() == IafItemRegistry.DRAGON_STAFF.get()) {
            if (server && p instanceof ServerPlayer sp) Orders.openMenu(d, sp);
            cir.setReturnValue(InteractionResult.sidedSuccess(!server));
            return;
        }
        if (st.getItem() == IafItemRegistry.DRAGON_FLUTE.get()) {                // binds the flute to this dragon
            if (server) dev.iafvivo.Calls.bind(st, d, p);
            cir.setReturnValue(InteractionResult.sidedSuccess(!server));
            return;
        }
        boolean asked = Acts.asking(d);
        if (server && d.isSleeping()) dev.iafvivo.Bond.disturbed(d);
        // stroking: shift + empty hand; or, while it is asking for it, any click with an empty hand (never its inventory or its back)
        if (st.isEmpty() && (p.isShiftKeyDown() || asked)) {
            if (hand == InteractionHand.MAIN_HAND && !d.isSleeping() && !d.isVehicle() && server) {
                Acts.play(d, Acts.STROKE, 0, asked ? 0 : 100);
                dev.iafvivo.Bond.stroked(d, asked);
                dev.iafvivo.Roars.strokedMate(d);
            }
            cir.setReturnValue(InteractionResult.sidedSuccess(!server));
            return;
        }
        // a dragon that dislikes (or hates) its owner may not let them on its back
        if (st.isEmpty() && hand == InteractionHand.MAIN_HAND && !d.isVehicle() && server && !dev.iafvivo.Bond.obeys(d)) {
            Acts.play(d, Acts.REFUSE, 0, 40);
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("iafvivo.bond.no_ride", d.getDisplayName()), true);
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }
        // food: eaten (or refused) here, counted toward its day (Feeding); dragon meals no longer grow it at once
        if (!st.isEmpty() && !d.isVehicle() && !d.isSleeping() && hand == InteractionHand.MAIN_HAND
                && (FoodUtils.getFoodPoints(st, true, d.dragonType.isPiscivore()) > 0 || st.getItem() == dev.iafvivo.Feeding.ROASTED.get()
                    || st.getItem() == IafItemRegistry.DRAGON_MEAL.get() || dev.iafvivo.Feeding.favourite(d).items().contains(st.getItem()))) {
            if (server && !dev.iafvivo.Feeding.feed(d, p, st)) return;
            cir.setReturnValue(InteractionResult.sidedSuccess(!server));
        }
    }
}
