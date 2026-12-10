package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Saddle;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** the saddle is no armour: Ice and Fire neither draws armour plates for it nor counts armour points */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class SaddleOrdinalMixin {
    @Inject(method = "getArmorOrdinal(Lnet/minecraft/world/item/ItemStack;)I", at = @At("HEAD"), cancellable = true)
    private void iafvivo$saddle(ItemStack st, CallbackInfoReturnable<Integer> cir) {
        if (st.getItem() instanceof Saddle.SaddleItem) cir.setReturnValue(0);
    }
}
