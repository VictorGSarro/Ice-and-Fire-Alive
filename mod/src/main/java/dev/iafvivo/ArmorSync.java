package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;

/** the dragon's armour slots (and saddle) seen by everyone the moment they change, not only after a rejoin */
public final class ArmorSync {
    private ArmorSync() {}

    public record Slots(int dragon, List<ItemStack> items) implements CustomPacketPayload {
        public static final Type<Slots> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "dragon_slots"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Slots> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Slots::dragon, ItemStack.OPTIONAL_LIST_STREAM_CODEC, Slots::items, Slots::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static Slots of(EntityDragonBase d) {
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < d.dragonInventory.getContainerSize(); i++) l.add(d.dragonInventory.getItem(i).copy());
        return new Slots(d.getId(), l);
    }

    /** server: the inventory changed */
    public static void changed(EntityDragonBase d) {
        if (d.level().isClientSide || d.dragonInventory == null) return;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(d, of(d));
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Slots.TYPE, Slots.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                if (!(ctx.player().level().getEntity(p.dragon()) instanceof EntityDragonBase d) || d.dragonInventory == null) return;
                for (int i = 0; i < Math.min(p.items().size(), d.dragonInventory.getContainerSize()); i++) d.dragonInventory.setItem(i, p.items().get(i));
            }));
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        /** someone comes in sight of a dragon: they see its armour as it is */
        @SubscribeEvent
        public static void track(PlayerEvent.StartTracking e) {
            if (e.getTarget() instanceof EntityDragonBase d && e.getEntity() instanceof ServerPlayer sp && d.dragonInventory != null)
                PacketDistributor.sendToPlayer(sp, of(d));
        }
    }
}
