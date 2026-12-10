package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Pouso montado: o voo montado e decidido no cliente, mas o servidor guardava as flags de voo antigas.
 * Ao mexer o dragao depois do pouso, o servidor alternava voando/pairando pelo W e mandava de volta ao
 * cliente, que entendia isso como uma nova decolagem. Aqui o pouso e avisado ao servidor, decolagens
 * falsas logo depois do pouso sao barradas e a pausa de pouso acaba assim que o montador se mexe.
 */
public final class Landed {
   /** ticks depois do pouso em que uma volta ao ar sem o pulo apertado e tratada como falsa */
   static final long WINDOW = 40L;
   /** [tick do pouso, ultimo envio, pousado(1)/no ar(0), ultimo tick com pulo apertado] */
   private static final Map<EntityDragonBase, long[]> M = Collections.synchronizedMap(new WeakHashMap<>());

   private Landed() {
   }

   private static long[] rec(EntityDragonBase d) {
      return M.computeIfAbsent(d, k -> new long[]{Long.MIN_VALUE / 4L, Long.MIN_VALUE / 4L, 0L, Long.MIN_VALUE / 4L});
   }

   private static void send(EntityDragonBase d, long[] r, long now) {
      r[1] = now;
      dev.iafvivo.client.Net.toServer(new Ride.Key(Ride.K_LANDED));
   }

   /** inicio de Flight.travel (cliente que controla): true = nao voar neste tick */
   public static boolean relaunch(EntityDragonBase d) {
      Flight.St st = Flight.state(d);
      if (st.airTicks != 0 || st.takeoff >= 0.0F) {
         return false;
      }
      long[] r = M.get(d);
      if (r == null || r[2] != 1L) {
         return false;
      }
      long now = d.level().getGameTime();
      if (now - r[0] >= WINDOW || d.isGoingUp() || now - r[3] < 10L || d.isInWater() || Grapple.locked(d)) {
         return false;
      }
      d.setFlying(false);
      d.setHovering(false);
      if (now - r[1] >= 5L) {
         send(d, r, now);
      }
      return true;
   }

   /** fim de Flight.travel: se as flags cairam, o dragao acabou de pousar */
   public static void afterTravel(EntityDragonBase d) {
      long[] r = rec(d);
      if (!d.isFlying() && !d.isHovering()) {
         if (r[2] != 1L) {
            long now = d.level().getGameTime();
            r[0] = now;
            r[2] = 1L;
            send(d, r, now);
         }
      } else {
         r[2] = 0L;
      }
   }

   /** chamado todo tick de animacao no cliente */
   public static void noteUp(EntityDragonBase d) {
      if (d.isGoingUp()) {
         rec(d)[3] = d.level().getGameTime();
      }
   }

   public static boolean input(EntityDragonBase d) {
      return d.getControllingPassenger() instanceof Player p && (p.zza != 0.0F || p.xxa != 0.0F);
   }

   /** substitui Flight.settling: a pausa de pouso acaba assim que o montador se mexe */
   public static boolean settling(EntityDragonBase d) {
      Flight.St st = Flight.state(d);
      long now = d.level().getGameTime();
      if (now >= st.landedUntil) {
         return false;
      }
      if (input(d)) {
         st.landedUntil = now;
         return false;
      }
      return true;
   }

   /** servidor: Ride.Key(K_LANDED) = o dragao montado pousou */
   public static void key(IPayloadContext ctx, Ride.Key p) {
      if (p.key() == Ride.K_LANDED && ctx.player() instanceof ServerPlayer sp && sp.getVehicle() instanceof EntityDragonBase d
         && d.getControllingPassenger() == sp && !Grapple.locked(d)) {
         d.setFlying(false);
         d.setHovering(false);
         d.spacebarTicks = 0;
      }
   }
}
