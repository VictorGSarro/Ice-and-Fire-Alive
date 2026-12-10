package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.pathfinding.raycoms.pathjobs.AbstractPathJob;
import dev.iafvivo.Stride;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import java.lang.ref.WeakReference;

/**
 * The path a dragon plans only drops as far down as its wing-hands reach (the same limit its steps keep to), so it
 * goes round a drop it won't step off instead of walking up to the edge and stopping there.
 */
@Mixin(value = AbstractPathJob.class, remap = false)
public abstract class PathDropMixin {
    @Shadow protected WeakReference<LivingEntity> entity;

    @ModifyConstant(method = "checkDrop", constant = @Constant(intValue = 4))
    private int iafvivo$drop(int max) {
        LivingEntity e = entity != null ? entity.get() : null;
        if (!(e instanceof EntityDragonBase d)) return max;
        // a drop of (i - 1) blocks is taken when i <= this
        return Math.max(2, Math.min(10, 1 + (int) Math.floor(Stride.reachDown(d) * 0.8)));
    }
}
