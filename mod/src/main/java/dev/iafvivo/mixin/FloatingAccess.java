package dev.iafvivo.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** a player hanging on a climbed boss is off the ground but not flying: the server's count of floating ticks */
@Mixin(value = ServerGamePacketListenerImpl.class, remap = false)
public interface FloatingAccess {
    @Accessor("aboveGroundTickCount") void iafvivo$setFloating(int ticks);
}
