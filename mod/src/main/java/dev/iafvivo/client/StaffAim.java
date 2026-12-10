package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import com.github.alexthe666.iceandfire.entity.EntityMutlipartPart;
import com.github.alexthe666.iceandfire.item.IafItemRegistry;
import dev.iafvivo.IafVivo;
import dev.iafvivo.Orders;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** the staff used into the air: the dragon of yours under the crosshair, however far (up to 128 blocks), gets the menu */
@EventBusSubscriber(modid = IafVivo.MODID, value = Dist.CLIENT)
public final class StaffAim {
    private StaffAim() {}

    static EntityDragonBase dragonOf(Entity e) {
        if (e instanceof EntityDragonBase d) return d;
        if (e instanceof EntityMutlipartPart p && p.getParent() instanceof EntityDragonBase d) return d;
        return null;
    }

    @SubscribeEvent
    public static void use(PlayerInteractEvent.RightClickItem e) {
        if (!e.getLevel().isClientSide || e.getItemStack().getItem() != IafItemRegistry.DRAGON_STAFF.get()) return;
        Player p = e.getEntity();
        if (p != Minecraft.getInstance().player) return;
        double r = Orders.STAFF_RANGE;
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f), end = eye.add(look.scale(r));
        var block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p, eye, end, p.getBoundingBox().expandTowards(look.scale(r)).inflate(2.0),
                x -> { EntityDragonBase d = dragonOf(x); return d != null && d.isAlive() && d.isOwnedBy(p); }, r * r);
        EntityDragonBase d = hit != null ? dragonOf(hit.getEntity()) : null;
        if (d == null) return;
        Net.toServer(new Orders.Aim(d.getId()));
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }
}
