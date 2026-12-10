package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Stamina (0..100, kept on the dragon, decided on the server): running, climbing hard and fighting spend it; walking,
 * standing and resting give it back (slowly when starving). Out of it, no gallop, no climbing boost, no attacks.
 * The rider's screen gets it (with hunger) a few times a second for the dragon's own bars.
 */
public final class Ride {
    private Ride() {}

    private static final java.util.Map<EntityDragonBase, double[]> LAST = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** either side: on the client only the rider's own dragon is known (else full) */
    public static float staminaAny(EntityDragonBase d) {
        if (d.level().isClientSide) return clientDragon == d.getId() ? clientStamina : 100f;
        return stamina(d);
    }
    public static float stamina(EntityDragonBase d) {
        var t = Orders.tag(d);
        return t.contains("stamina") ? t.getFloat("stamina") : 100f;
    }
    static void setStamina(EntityDragonBase d, float v) { Orders.tag(d).putFloat("stamina", Math.max(0f, Math.min(100f, v))); }
    /** spend stamina if there is enough */
    public static boolean spend(EntityDragonBase d, float v) {
        float s = stamina(d);
        if (s < v) return false;
        setStamina(d, s - v);
        return true;
    }
    public static void drain(EntityDragonBase d, float v) { setStamina(d, stamina(d) - v); }

    /** client: the ridden dragon's stamina and hunger as the server last sent them */
    public static float clientStamina = 100f, clientHunger = 100f;
    public static int clientDragon = -1;
    /** client: the ridden dragon's partner (its pair), or -1 */
    public static int clientMate = -1;

    public record State(int dragon, float stamina, int hunger, int mate) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "ride_state"));
        public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, State::dragon, ByteBufCodecs.FLOAT, State::stamina, ByteBufCodecs.VAR_INT, State::hunger, ByteBufCodecs.VAR_INT, State::mate, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static final int K_DISMOUNT = 0, K_INVENTORY = 1;
    public static final int K_LANDED = 2;    // client to server: the ridden dragon touched down
    /** rider -> server: get off (their own key), or open the dragon's inventory (E) */
    public record Key(int key) implements CustomPacketPayload {
        public static final Type<Key> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IafVivo.MODID, "ride_key"));
        public static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Key::key, Key::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IafVivo.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Net {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            var r = e.registrar("1");
            r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                clientDragon = p.dragon(); clientStamina = p.stamina(); clientHunger = p.hunger(); clientMate = p.mate();
            }));
            r.playToServer(Key.TYPE, Key.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
                Landed.key(ctx, p);                 // 2: the ridden dragon landed
                if (!(ctx.player() instanceof ServerPlayer sp) || !(sp.getVehicle() instanceof EntityDragonBase d)) return;
                if (p.key() == K_DISMOUNT) { if (!Grapple.locked(d)) sp.stopRiding(); }
                else if (p.key() == K_INVENTORY && d.isOwnedBy(sp)) { d.openInventory(sp); Feeding.sync(d, sp); }
            }));
        }
    }

    @EventBusSubscriber(modid = IafVivo.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void tick(EntityTickEvent.Post e) { dev.iafvivo.Safe.run("Ride.tick", () -> tick$(e)); }
        static void tick$(EntityTickEvent.Post e) {
            if (!(e.getEntity() instanceof EntityDragonBase d) || d.level().isClientSide || !d.isAlive()) return;
            float s = stamina(d);
            boolean air = d.isFlying() || d.isHovering();
            // how it really moved this tick (a ridden dragon is moved by its rider's client: its motion isn't here)
            double[] last = LAST.get(d);
            double mx = last == null ? 0 : d.getX() - last[0], my = last == null ? 0 : d.getY() - last[1], mz = last == null ? 0 : d.getZ() - last[2];
            LAST.put(d, new double[]{d.getX(), d.getY(), d.getZ()});
            double hs = Math.sqrt(mx * mx + mz * mz);
            float per = 0f;                                         // per second
            if (Grapple.inHold(d) || Grapple.helping(d) != null) per = -1f;                            // holding on costs a little (bites cost their own)
            else if (Grapple.locked(d)) per = 1f;                       // circling up: it gets its breath back
            else if (air) {
                // flying costs nothing by itself: only climbing hard (boost) spends; diving and gliding give it back
                double vy = my;
                per = d.isGoingUp() ? -7f : vy < -0.15 ? 5f : (vy <= 0.08 && hs > 0.25) ? 3f : 0.5f;
            }
            else if (d.isInWater()) per = -1f;
            else if (hs > 0.26) per = -4f;                          // galloping
            else per = d.isSleeping() ? 10f : hs > 0.05 ? 4f : 6f;  // walking and standing get it back
            if (per > 0 && d.getHunger() <= 0) per *= 0.3f;
            float n = Math.max(0f, Math.min(100f, s + per / 20f));
            if (n != s) setStamina(d, n);
            if (d.tickCount % 4 == 0 && d.getControllingPassenger() instanceof ServerPlayer sp)
                PacketDistributor.sendToPlayer(sp, new State(d.getId(), n, d.getHunger(), Roars.mate(d) instanceof EntityDragonBase m ? m.getId() : -1));
        }
    }
}
