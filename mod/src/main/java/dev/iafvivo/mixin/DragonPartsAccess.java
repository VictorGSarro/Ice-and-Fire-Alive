package dev.iafvivo.mixin;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityDragonPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = EntityDragonBase.class, remap = false)
public interface DragonPartsAccess {
    @Accessor("headPart") EntityDragonPart iafvivo$head();
    @Accessor("neckPart") EntityDragonPart iafvivo$neck();
    @Accessor("rightWingUpperPart") EntityDragonPart iafvivo$rightWingUpper();
    @Accessor("rightWingLowerPart") EntityDragonPart iafvivo$rightWingLower();
    @Accessor("leftWingUpperPart") EntityDragonPart iafvivo$leftWingUpper();
    @Accessor("leftWingLowerPart") EntityDragonPart iafvivo$leftWingLower();
    @Accessor("tail1Part") EntityDragonPart iafvivo$tail1();
    @Accessor("tail2Part") EntityDragonPart iafvivo$tail2();
    @Accessor("tail3Part") EntityDragonPart iafvivo$tail3();
    @Accessor("tail4Part") EntityDragonPart iafvivo$tail4();
}
