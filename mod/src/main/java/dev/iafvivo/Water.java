package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.DragonType;
import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Fire and lightning dragons will have nothing to do with water: they never land on it or walk into it, and one
 * that ends up in it takes off. Ice dragons are left alone.
 */
public final class Water {
    private Water() {}

    /** an ice dragon: water is fine */
    static boolean ok(EntityDragonBase d) { return d.dragonType == DragonType.ICE; }

    /** the top of the column at x, z is water */
    static boolean wet(EntityDragonBase d, int x, int z) {
        int g = d.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return d.level().getFluidState(new BlockPos(x, g - 1, z)).is(FluidTags.WATER);
    }

    static void check(EntityDragonBase d) {
        if (ok(d) || !d.isAlive() || d.isModelDead() || d.isPassenger() || d.getControllingPassenger() instanceof Player
                || d.isSleeping() || Grapple.locked(d) || Dance.dancing(d) || !d.isAllowedToTriggerFlight()
                || d.isTame() && d.isOrderedToSit()) return;
        double yaw = Math.toRadians(d.getYRot());
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        if (d.isInWater()) {                                   // fell in: up and out, ahead
            d.setHovering(true);
            Goals.flyTo(d, d.position().add(fwd.scale(24)).add(0, 10, 0));
            return;
        }
        if (Goals.air(d) && Flight.groundBelow(d, 16) < 6 && wet(d, d.getBlockX(), d.getBlockZ())) {
            // low over water (coming down to land): it keeps flying on, a little higher, until there is dry ground below
            d.setFlying(true);
            d.flightManager.setFlightTarget(d.position().add(fwd.scale(24)).add(0, 6, 0));
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || d.tickCount % 5 != 2) return;
            Safe.run("Water.tick", () -> check(d));
        }
    }
}
