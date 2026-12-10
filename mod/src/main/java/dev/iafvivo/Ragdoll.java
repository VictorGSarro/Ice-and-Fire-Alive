package dev.iafvivo;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** a creature seized and shaken goes limp: it flops in the jaws, then tumbles through the air where it's thrown */
public final class Ragdoll {
    private Ragdoll() {}

    public record Flop(int entity, int ticks, boolean held) implements CustomPacketPayload {
        public static final Type<Flop> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "ragdoll"));
        public static final StreamCodec<ByteBuf, Flop> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Flop::entity, ByteBufCodecs.VAR_INT, Flop::ticks, ByteBufCodecs.BOOL, Flop::held, Flop::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void send(Entity e, int ticks, boolean held) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(e, new Flop(e.getId(), ticks, held));
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Flop.TYPE, Flop.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.iafvivo.client.Floppy.start(p)));
        }
    }
}
