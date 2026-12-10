package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Stride;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** where it refused to step (an edge it won't go over), the next paths it plans go round */
@Mixin(value = EntityDragonBase.class, remap = false)
public abstract class DragonPassMixin {
    @Inject(method = "isBlockExplicitlyNotPassable(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("RETURN"), cancellable = true)
    private void iafvivo$avoid(BlockState st, BlockPos pos, BlockPos parent, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && Stride.avoided((EntityDragonBase) (Object) this, pos)) cir.setReturnValue(true);
    }
}
