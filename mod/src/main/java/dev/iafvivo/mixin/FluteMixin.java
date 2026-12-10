package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.item.ItemDragonFlute;
import com.github.alexthe666.iceandfire.misc.IafSoundRegistry;
import dev.iafvivo.Calls;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/** a flute bound to a dragon calls only that one (Calls); an unbound one works as Ice and Fire's and says how to bind it */
@Mixin(value = ItemDragonFlute.class, remap = false)
public abstract class FluteMixin {
    @Inject(method = "use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResultHolder;",
            at = @At("HEAD"), cancellable = true)
    private void iafvivo$bound(Level level, Player p, InteractionHand hand, CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        ItemStack st = p.getItemInHand(hand);
        UUID id = Calls.bound(st);
        if (id == null) return;
        p.getCooldowns().addCooldown(st.getItem(), 60);
        if (!level.isClientSide && p instanceof ServerPlayer sp) {
            if (!p.isShiftKeyDown()) level.playSound(null, p.getX(), p.getY(), p.getZ(), IafSoundRegistry.DRAGONFLUTE, SoundSource.NEUTRAL, 1f, 1.75f);
            Calls.flute(sp, st, id);
        }
        cir.setReturnValue(InteractionResultHolder.sidedSuccess(st, level.isClientSide));
    }

    @Inject(method = "use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResultHolder;",
            at = @At("RETURN"))
    private void iafvivo$hint(Level level, Player p, InteractionHand hand, CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (!level.isClientSide && Calls.bound(p.getItemInHand(hand)) == null) p.displayClientMessage(Component.translatable("iafvivo.flute.unbound"), true);
    }
}
