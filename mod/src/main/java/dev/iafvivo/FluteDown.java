package dev.iafvivo;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flauta com o dragao no ar: o Ice and Fire desligava o voo na hora e ele despencava (e se feria na queda).
 * Agora ele fica pairando e desce suave ate o chao, e so entao pousa.
 */
public final class FluteDown {
   /** [vx, vy, vz, tick limite] por dragao descendo (so no servidor) */
   private static final Map<EntityDragonBase, double[]> DOWN = Collections.synchronizedMap(new WeakHashMap<>());
   /** abaixo disso a queda normal ja nao machuca */
   static final double LOW = 3.0;

   private FluteDown() {
   }

   /** inicio de onHearFlute: true = cancela o "desligar o voo" do Ice and Fire */
   public static boolean hear(EntityDragonBase d, Player p) {
      if (!(d.isFlying() || d.isHovering()) || d.isVehicle() || !d.isTame() || !d.isOwnedBy(p) || d.isInWater()) {
         return false;
      }
      if (Flight.groundBelow(d, 64) <= LOW) {
         return false;
      }
      if (d.level().isClientSide) {
         // o cliente tambem roda a flauta: nao deixa ele desligar o voo localmente, quem manda e o servidor
         return true;
      }
      Vec3 v = d.getDeltaMovement();
      DOWN.put(d, new double[]{v.x, v.y, v.z, (double)(d.level().getGameTime() + 600L)});
      d.setFlying(false);
      d.setHovering(true);
      d.fallDistance = 0.0F;
      return true;
   }

   public static boolean descending(EntityDragonBase d) {
      return DOWN.containsKey(d);
   }

   /** inicio do travel do dragao: true = este tick o movimento e nosso */
   public static boolean travel(EntityDragonBase d, CallbackInfo ci) {
      double[] s = DOWN.get(d);
      if (s == null) {
         return false;
      }
      if (d.level().isClientSide || !d.isAlive() || d.isModelDead() || d.isVehicle() || Grapple.locked(d) || Grapple.tumbling(d) >= 0L
         || Acts.stunned(d) || d.level().getGameTime() > (long)s[3]) {
         DOWN.remove(d);
         return false;
      }
      d.fallDistance = 0.0F;
      double h = Flight.groundBelow(d, 64);
      if (d.onGround() || d.isInWater() || h < 0.35) {
         DOWN.remove(d);
         d.setFlying(false);
         d.setHovering(false);
         d.setDeltaMovement(s[0] * 0.3, 0.0, s[2] * 0.3);
         return false;
      }
      d.setFlying(false);
      d.setHovering(true);
      d.hoverTicks = 0;
      // rapido no alto, freando perto do chao
      double down = Math.max(0.06, Math.min(0.45, h * 0.05));
      double k = 0.12;
      s[0] += (0.0 - s[0]) * k;
      s[1] += (-down - s[1]) * k;
      s[2] += (0.0 - s[2]) * k;
      Vec3 v = new Vec3(s[0], s[1], s[2]);
      d.move(MoverType.SELF, v);
      d.setDeltaMovement(v);
      d.calculateEntityAnimation(false);
      ci.cancel();
      return true;
   }
}
