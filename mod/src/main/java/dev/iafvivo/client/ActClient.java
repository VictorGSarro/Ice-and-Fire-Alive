package dev.iafvivo.client;

import dev.iafvivo.Acts;
import net.minecraft.client.Minecraft;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** acts the server plays (Acts.Play): started on the dragon's next drawn frame */
public final class ActClient {
    private ActClient() {}

    static final Map<Integer, Acts.Play> PENDING = new ConcurrentHashMap<>();

    /** dancing in the air with its partner: {partner id, wings: 0 flap, 1 glide, 2 dive} */
    static final Map<Integer, int[]> DANCE = new ConcurrentHashMap<>();
    static int[] dance(net.minecraft.world.entity.Entity d) { return DANCE.get(d.getId()); }

    public static void play(Acts.Play p) {
        if (p.act() == Acts.DANCE) { DANCE.put(p.dragon(), new int[]{p.target(), (int) p.hold()}); return; }
        if (p.act() == Acts.DANCE_OFF) { DANCE.remove(p.dragon()); return; }
        PENDING.put(p.dragon(), p);
        var lvl = Minecraft.getInstance().level;
        var e = lvl != null ? lvl.getEntity(p.dragon()) : null;
        if (e != null && Acts.locks(p.act())) Acts.lock(e, Acts.length(p.act(), p.hold()));   // the rider's side keeps still too
        if (e != null && p.act() == Acts.ASK) Acts.ask(e, p.hold());
        if (e != null && p.act() == Acts.SNIFF) Acts.sniff(e, p.hold());
        if (e != null && p.act() == Acts.STROKE) Acts.ask(e, 0);
    }

    /** standing on level ground (room to open the wings without the body bending over the terrain) */
    static boolean level(com.github.alexthe666.iceandfire.entity.EntityDragonBase d) {
        var lvl = d.level();
        double r = Math.max(1.0, d.getBbWidth() * 0.6);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) {
            int h = lvl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    net.minecraft.util.Mth.floor(d.getX() + i * r), net.minecraft.util.Mth.floor(d.getZ() + k * r));
            lo = Math.min(lo, h); hi = Math.max(hi, h);
        }
        return hi - lo <= 1;
    }

    /** start what was sent for this dragon */
    static void take(com.github.alexthe666.iceandfire.entity.EntityDragonBase d, Moves.St m) {
        Acts.Play p = PENDING.remove(d.getId());
        if (p == null) return;
        m.target = p.target();
        switch (p.act()) {
            case Acts.EAT -> Moves.start(m, new Clip[]{Clip.EAT}, null, 0.2f, 0);
            case Acts.STROKE -> Moves.start(m, new Clip[]{Clip.STROKE, Clip.HAPPY}, null, 0.25f, 0);
            case Acts.REFUSE -> Moves.start(m, new Clip[]{Clip.REFUSE}, null, 0.15f, 0);
            case Acts.FALL -> Moves.start(m, new Clip[]{Clip.IMPACT, Clip.DOWN, Clip.GET_UP}, new float[]{1.3f, p.hold(), 0f}, 0.06f, 2);
            case Acts.ASK, Acts.SNIFF -> {}
            case Acts.ROAR_FAR -> Moves.start(m, new Clip[]{Clip.ROAR_FAR}, null, 0.2f,
                    d.isFlying() || d.isHovering() ? 5 : level(d) ? 3 : 4);   // flying: the jaws only; on the ground head up, wings only on level ground
            case Acts.ROAR_GENTLE -> Moves.start(m, new Clip[]{Clip.ROAR_GENTLE}, null, 0.2f, 0);
            case Acts.ROAR_CHALLENGE -> Moves.start(m, new Clip[]{Clip.ROAR_CHALLENGE}, null, 0.15f, 0);
            case Acts.ROAR_FEAR -> Moves.start(m, new Clip[]{Clip.ROAR_FEAR}, null, 0.2f, 0);
            case Acts.NUZZLE -> Moves.start(m, new Clip[]{Clip.NUZZLE}, null, 0.15f, 0);
            case Acts.NUZZLE_R -> Moves.start(m, new Clip[]{Clip.NUZZLE_R}, null, 0.15f, 0);
            case Acts.NUZZLE_RUB -> Moves.start(m, new Clip[]{Clip.NUZZLE_RUB}, null, 0.15f, 0);
            case Acts.NUZZLE_RUB_R -> Moves.start(m, new Clip[]{Clip.NUZZLE_RUB_R}, null, 0.15f, 0);
            case Acts.SLEEP_TOP, Acts.SLEEP_SIDE, Acts.SLEEP_SIDE_R, Acts.SLEEP_UNDER, Acts.SLEEP_TUCK -> {      // asleep with its partner: the whole pose, kept while the server keeps sending it
                Clip c = switch (p.act()) { case Acts.SLEEP_TOP -> Clip.SLEEP_TOP; case Acts.SLEEP_SIDE -> Clip.SLEEP_SIDE; case Acts.SLEEP_UNDER -> Clip.SLEEP_UNDER;
                    case Acts.SLEEP_TUCK -> Clip.SLEEP_TUCK; default -> Clip.SLEEP_SIDE_R; };
                if (Moves.actClip(m) == c) m.segLen[m.segI] = m.segT + p.hold();
                else Moves.start(m, new Clip[]{c}, new float[]{p.hold()}, 1.5f, 7);   // 7: the whole pose but the tail (that one lies as it falls)
            }
            case Acts.DANCE_ROLL -> Moves.start(m, new Clip[]{Clip.ROLL_IN, Clip.ROLL_HELD, Clip.ROLL_OUT}, new float[]{0f, p.hold(), 0f}, 0.4f, 6);
            case Acts.DANCE_CLAWS -> Moves.start(m, new Clip[]{Clip.CLAWS_IN, Clip.CLAWS_HELD, Clip.CLAWS_OUT}, new float[]{0f, p.hold(), 0f}, 0.4f, 6);
            case Acts.DANCE_LET_GO -> {                                      // let go: out of the roll / the talons from here (never left on its back)
                Clip c = Moves.actClip(m);
                if (c == Clip.ROLL_HELD || c == Clip.CLAWS_HELD) m.segLen[m.segI] = m.segT;
            }
            case Acts.SLEEP_END -> {
                Clip c = Moves.actClip(m);
                if (c == Clip.SLEEP_TOP || c == Clip.SLEEP_SIDE || c == Clip.SLEEP_SIDE_R || c == Clip.SLEEP_UNDER || c == Clip.SLEEP_TUCK) m.segLen[m.segI] = m.segT + 1.2f;   // getting up out of it slowly
            }
            case Acts.BITE -> Moves.start(m, new Clip[]{Clip.BITE}, null, 0.1f, 0);
            case Acts.SHAKE -> Moves.start(m, new Clip[]{Clip.SHAKE_PREY}, null, 0.1f, 0);
            case Acts.TAIL -> Moves.start(m, new Clip[]{Clip.TAIL_WHIP}, null, 0.1f, 0);
            case Acts.WINGS -> Moves.start(m, new Clip[]{Clip.WING_BUFFET}, null, 0.1f, 0);
            case Acts.CLAWS -> Moves.start(m, new Clip[]{Clip.AIR_CLAWS}, null, 0.25f, 2);
            case Acts.BITE_AIR -> Moves.start(m, new Clip[]{Clip.BITE}, new float[]{1.0f}, 0.18f, 1);
            default -> Moves.start(m, new Clip[]{Clip.ROAR}, null, 0.2f, 0);
        }
    }
}
