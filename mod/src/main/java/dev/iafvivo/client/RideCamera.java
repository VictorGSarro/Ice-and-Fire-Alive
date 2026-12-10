package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.IafVivo;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;

/** Third person while riding an Ice and Fire dragon: pull the camera back so the whole dragon fits. */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class RideCamera {
    private RideCamera() {}

    @SubscribeEvent
    public static void distance(CalculateDetachedCameraDistanceEvent e) {
        var p = Minecraft.getInstance().player;
        if (p == null || !(p.getVehicle() instanceof EntityDragonBase d)) return;
        float size = d.getRenderSize() / 3f;
        float want = 4f + size * 3.2f;
        if (want > e.getDistance()) e.setDistance(want);
    }
}
