package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Landed;
import java.util.Map;
import java.util.WeakHashMap;

/** Animacao de pouso: se o montador se mexe durante ela, as patas voltam ao passo procedural na hora. */
final class LandFix {
   /** quanto da animacao de pouso ainda vale enquanto ela some (1 -> 0) */
   private static final Map<Moves.St, float[]> CUT = new WeakHashMap<>();
   static final float FADE = 0.2F;

   private LandFix() {
   }

   /** fim de Moves.tick: held = "segurar o andar" original (pouso tocando no chao) */
   static boolean hold(boolean held, EntityDragonBase d, Moves.St m, boolean airNow) {
      Landed.noteUp(d);
      if (!held) {
         CUT.remove(m);
         return false;
      }
      float[] c = CUT.get(m);
      if (c == null && Moves.flown(d) && Landed.input(d)) {
         c = new float[]{1.0F};
         CUT.put(m, c);
      }
      return c == null;
   }

   /** Moves.air, no chao: peso da pose de pouso, sumindo em FADE segundos depois do corte */
   static float fade(float w, Moves.St m, float dt) {
      float[] c = CUT.get(m);
      if (c == null) {
         return w;
      }
      c[0] = Math.max(0.0F, c[0] - dt / FADE);
      if (c[0] <= 0.0F) {
         m.one = null;
         CUT.remove(m);
         return 0.0F;
      }
      float x = c[0];
      return w * x * x * (3.0F - 2.0F * x);
   }
}
