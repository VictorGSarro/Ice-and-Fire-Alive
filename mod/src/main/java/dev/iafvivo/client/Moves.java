package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * The editor's animations mixed with the procedural dragon:
 * - in the air they take the place of Ice and Fire's: the wing beat, hovering, gliding, the dive, the take off and
 *   the landing (the banking, climbing pitch, glide sway and the look stay procedural, on top);
 * - walking, the body's nod and the neck's bob come from the walk, kept in step with the feet (Gait's phase); running
 *   is a bird's flap-run: the hind legs step (Gait), the wings beat half open, the chest is held up;
 * - standing about and sitting, the breathing, looking about and the tail on the ground; now and then, sitting, a
 *   yawn (when sleepy) or a snort and a shake of the head.
 */
final class Moves {
    /** gliding, flapping, diving, hovering: how long one takes to blend into the next (s); long and soft, no snapping */
    static final float AIR_FADE = 0.8f;
    private Moves() {}

    static final class St {
        Clip bridge; float bridgeT;               // the wings going from one way of flying to the next (glide to flap, into a dive...)
        Clip cur, one, cand;                      // the air clip played now; the one asked for (it must hold before it takes over)
        float airW, oneT, candT;
        final java.util.Map<Clip, Float> t = new java.util.HashMap<>();
        // every air clip still showing, with its weight: a change eases out of whatever is on screen (never a jump back)
        final java.util.Map<Clip, Float> airMix = new java.util.LinkedHashMap<>();
        final java.util.Map<Clip, Clip.Pose> airPose = new java.util.HashMap<>();
        boolean wasAir; int groundTicks; long lastTick = Long.MIN_VALUE;
        float walkW, runW, idleW, idleT, sitW, sitT, occW, occT;
        Clip occ; long nextOcc; int said;
        final Clip.Pose a = new Clip.Pose(), b = new Clip.Pose(), c = new Clip.Pose();
        // an act (eating, stroked, refusing, the roar, the fall): clips one after another over everything else
        Clip[] seq; float[] segLen; int segI; float segT, segFade = 1f, fadeIn = 0.2f, actW, lie;
        int mode;                                 // 0: the whole body standing still, else neck and tail; 1: neck and tail (and chest); 2: the whole body always; 3: neck, tail and wings; 4: neck and tail only; 5: the jaws only
        int target = -1;                          // what it faces while it acts (roared at, sniffed)
        Clip prevSeg; float prevT;
        final Lie.Cache lieCache = new Lie.Cache();
    }

    /** start an act: the clips in turn (each for its length, or for the given time when it loops) */
    static void start(St m, Clip[] clips, float[] lens, float fadeIn, int mode) {
        java.util.List<Clip> c = new java.util.ArrayList<>(); java.util.List<Float> l = new java.util.ArrayList<>();
        for (int i = 0; i < clips.length; i++) if (clips[i] != null) { c.add(clips[i]); l.add(lens != null && lens[i] > 0 ? lens[i] : clips[i].length); }
        if (c.isEmpty()) return;
        m.seq = c.toArray(new Clip[0]);
        m.segLen = new float[l.size()]; for (int i = 0; i < l.size(); i++) m.segLen[i] = l.get(i);
        m.segI = 0; m.segT = 0f; m.segFade = 1f; m.prevSeg = null; m.fadeIn = fadeIn; m.mode = mode;
    }
    static boolean acting(St m) { return m.seq != null; }
    static Clip actClip(St m) { return m.seq != null && m.segI < m.seq.length ? m.seq[m.segI] : null; }

    private static float smooth(float x) { x = Mth.clamp(x, 0f, 1f); return x * x * (3 - 2 * x); }

    /**
     * The act over everything (last of all the layers): the whole body, or (sitting, in the air, moving) only as a
     * change of the neck, jaw and tail. Sets how flat on the ground it lies (lie) for the bend onto the terrain.
     */
    /** how: 0 hybrid (the clip's motion added onto the living pose, the legs left to the feet), 1 neck and tail only, 2 the whole pose (mode 7: lying, all but the tail) */
    static void act(TabulaModel model, St m, int how, float dt) {
        boolean upper = how != 2 && m.mode != 6;       // (relative to its first frame; the dance in the air starts some of its clips rolled over)
        if (m.seq == null) { m.lie = 0f; m.actW = 0f; return; }
        m.segT += dt;
        while (m.segI < m.seq.length && m.segT >= m.segLen[m.segI]) {
            m.prevSeg = m.seq[m.segI]; m.prevT = m.prevSeg.loop ? m.segLen[m.segI] : m.prevSeg.length;
            m.segT -= m.segLen[m.segI]; m.segI++; m.segFade = 0f;
        }
        if (m.segI >= m.seq.length) { m.seq = null; m.lie = 0f; m.actW = 0f; return; }
        Clip c = m.seq[m.segI];
        boolean last = m.segI == m.seq.length - 1;
        float w = Math.min(m.segI == 0 ? Mth.clamp(m.segT / m.fadeIn, 0f, 1f) : 1f,
                last ? Mth.clamp((m.segLen[m.segI] - m.segT) / endFade(m, c), 0f, 1f) : 1f);
        m.segFade = Math.min(1f, m.segFade + dt / (m.mode == 6 ? 0.5f : 0.25f));
        c.sample(model, m.segT, m.a, upper);
        Clip.Pose out = m.a;
        if (m.prevSeg != null && m.segFade < 1f) {
            m.prevSeg.sample(model, m.prevT, m.b, upper);
            Clip.mix(m.b, m.a, smooth(m.segFade), m.c); out = m.c;
        }
        m.actW = w;
        // modes: 1 neck, jaw, tail and the chest; 3 neck, jaw, tail and the wings; 4 neck, jaw and tail only
        if (m.mode == 6) {
            // in the air, the whole clip: the legs and talons just as it has them, the rest on top of the flight (the wings keep beating)
            Clip.set(model, out, w, Moves::leg);
            Clip.add(model, out, w, n -> !leg(n));
        }
        else if (how == 1 && m.mode == 5) Clip.add(model, out, w, n -> n.equals("Jaw"));
        else if (how == 1) Clip.add(model, out, w, n -> neck(n) || n.equals("Jaw") || n.startsWith("Tail") || (m.mode == 1 && n.equals("BodyUpper"))
                || (m.mode == 3 && wing(n)));
        else if (how == 0) {
            // hybrid: everything but the legs, as a change on what the living pose has (the feet are fitted after)
            Clip.add(model, out, w, n -> !(n.startsWith("Thigh") || n.startsWith("Leg") || n.startsWith("Toe") || n.startsWith("Foot")));
            AdvancedModelBox body = model.getCube("BodyUpper");
            if (body != null) body.rotationPointY -= out.lift * w;
        }
        else if (m.mode == 7) put(model, out, w, n -> !(n.startsWith("Tail") || n.equals("Club")));
        else {
            // the whole pose, but the tail only mostly: some of its own living sway and weight stays in it
            put(model, out, w, n -> !(n.startsWith("Tail") || n.equals("Club")));
            Clip.set(model, out, w * (float) dev.iafvivo.Num.anim_cauda_clip, n -> n.startsWith("Tail") || n.equals("Club"));
        }
        float lie = c == Clip.IMPACT ? smooth((m.segT - 0.15f) / 0.25f) : c == Clip.DOWN ? 1f : c == Clip.GET_UP ? 1f - smooth((m.segT - 0.2f) / 0.9f) : 0f;
        m.lie = how != 2 ? 0f : lie * w;
    }

    /** how long the end of an act fades back into the living pose (s): slow out of lying down and out of the air's moves */
    static float endFade(St m, Clip c) {
        if (m.mode == 7) return 1.2f;
        if (m.mode == 6) return 0.6f;
        if (c == Clip.AIR_CLAWS) return 0.5f;
        return 0.35f;
    }
    static boolean leg(String n) { return n.startsWith("Thigh") || n.startsWith("Leg") || n.startsWith("Toe") || n.startsWith("Foot"); }
    static boolean wing(String n) { return n.startsWith("arm") || n.startsWith("finger"); }
    static boolean neck(String n) { return n.startsWith("Neck") || n.equals("Head"); }
    static boolean torso(String n) { return n.equals("BodyUpper") || n.equals("BodyLower"); }

    /** how fast the wings beat: the bigger the dragon, the slower */
    static float beatRate(EntityDragonBase d) {
        float r = Mth.clamp(1.2f - 0.07f * dev.iafvivo.Stride.size(d), 0.65f, 1.15f);
        var st = dev.iafvivo.Flight.state(d);
        if (st.boosting || dev.iafvivo.Grapple.locked(d)) r *= 1.5f;      // climbing hard, or holding a pair up
        if (d.getDeltaMovement().y > 0.1) r *= 1.2f;
        return r;
    }

    /** ridden here: the take off and the landing are timed by Flight, with the dragon's own movement */
    static boolean flown(EntityDragonBase d) {
        return d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player && d.isControlledByLocalInstance();
    }

    /** once a tick: take off and landing start; true while the landing plays (the feet are the animation's then) */
    static boolean tick(EntityDragonBase d, St m, boolean airNow, long tick) {
        if (tick != m.lastTick) {
            m.lastTick = tick;
            boolean flown = flown(d);
            if (!flown && airNow && !m.wasAir && m.groundTicks > 0 && Clip.TAKE_OFF != null) { m.one = Clip.TAKE_OFF; m.oneT = dev.iafvivo.Flight.TAKEOFF_LEAP; }
            if (!airNow && m.wasAir && (flown || d.onGround() || Alive.groundNear(d)) && !d.isInWater() && Clip.LAND != null) {
                float at = dev.iafvivo.Flight.state(d).land;
                m.one = Clip.LAND; m.oneT = flown && at >= 0f ? at : 0.55f;
            }
            m.groundTicks = airNow ? 0 : Math.min(m.groundTicks + 1, 40);
            m.wasAir = airNow;
        }
        return LandFix.hold(m.one == Clip.LAND && !airNow, d, m, airNow);   // the rider steering ends the landing pose
    }

    /** the air (and the landing): a pose set over Ice and Fire's, before the procedural layers go on top */
    static void air(TabulaModel model, EntityDragonBase d, St m, boolean airNow, float dt) {
        float oneW = 0f;
        var fl = dev.iafvivo.Flight.state(d);
        if (airNow && flown(d) && fl.takeoff >= 0f && Clip.TAKE_OFF != null) {
            // ridden take off: in step with the climb (crouch, spring, beats)
            m.one = Clip.TAKE_OFF; m.oneT = fl.takeoff; oneW = 1f;
        } else if (airNow && flown(d) && fl.land >= 0f && Clip.LAND != null) {
            // ridden landing: the flare and the touch down, in step with the descent
            m.one = Clip.LAND; m.oneT = fl.land; oneW = Mth.clamp(fl.land / 0.15f, 0f, 1f);
        } else if (m.one != null) {
            m.oneT += dt * (m.one == Clip.TAKE_OFF || m.one == Clip.LAND ? fl.rate() : 1f);
            if (m.oneT >= m.one.length) m.one = null;
            else oneW = Mth.clamp(Math.min((m.oneT - (m.one == Clip.LAND ? 0.55f : 0.45f)) / 0.15f, (m.one.length - m.oneT) / 0.35f), 0f, 1f);
            if (m.one != null && m.one == Clip.LAND && !airNow && flown(d)) oneW = Mth.clamp((m.one.length - m.oneT) / 0.35f, 0f, 1f);
        }
        m.airW = Alive.approach(m.airW, airNow ? 1f : 0f, 6f, dt);
        if (!airNow && m.one == null) { m.cur = null; m.cand = null; m.bridge = null; m.airMix.clear(); return; }
        Clip.Pose out = m.a;
        if (airNow) {
            boolean ridden = d.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player;
            int[] dance = ActClient.dance(d);
            Clip want = dance != null ? (dance[1] == 2 ? Clip.DIVE : dance[1] == 1 ? Clip.GLIDE : Clip.FLAP)
                    : dev.iafvivo.Grapple.locked(d) ? Clip.FLAP : dev.iafvivo.Flight.diving(d) ? Clip.DIVE : ridden && fl.gliding ? Clip.GLIDE
                    : d.isHovering() && !d.isFlying() ? Clip.HOVER : Clip.FLAP;
            if (want == null) return;
            if (m.cur == null) { m.cur = want; m.cand = want; m.airMix.clear(); m.airMix.put(want, 1f); }
            // a new pose has to be asked for a moment (0.2 s) before it starts: a state that flicks for a tick or two
            // (glide → flap → glide) never shows
            if (want != m.cand) { m.cand = want; m.candT = 0f; } else m.candT += dt;
            if (m.cand != m.cur && m.candT >= 0.25f) {
                Clip br = bridge(m.cur, m.cand);
                if (br != null) { m.bridge = br; m.bridgeT = 0f; m.t.put(m.cand, 0f); }   // the new one goes on from where the change ends
                m.cur = m.cand;
            }
            m.airMix.putIfAbsent(m.cur, 0f);
            // each clip fades in or out from where it is (AIR_FADE end to end); all of them showing are averaged
            float rate = beatRate(d), total = 0f;
            boolean first = true;
            for (var it = m.airMix.entrySet().iterator(); it.hasNext(); ) {
                var en = it.next(); Clip c = en.getKey();
                float wt = c == m.cur ? Math.min(1f, en.getValue() + dt / AIR_FADE) : Math.max(0f, en.getValue() - dt / AIR_FADE);
                if (wt <= 0f) { it.remove(); continue; }
                en.setValue(wt);
                float tc = m.t.getOrDefault(c, 0f) + dt * (c == Clip.FLAP || c == Clip.HOVER ? rate : 1f);
                m.t.put(c, tc % c.length);
                float sw = smooth(wt);
                if (sw < 1e-4f) continue;
                Clip.Pose p = m.airPose.computeIfAbsent(c, k -> new Clip.Pose());
                c.sample(model, tc, p, false);
                total += sw;
                if (first) { Clip.mix(p, p, 0f, m.a); first = false; }
                else Clip.mix(m.a, p, sw / total, m.a);
            }
            if (first) return;
            if (m.bridge != null) {
                m.bridgeT += dt;
                if (m.bridgeT >= m.bridge.length) m.bridge = null;
                else {
                    float bw = smooth(Math.min(m.bridgeT / 0.15f, (m.bridge.length - m.bridgeT) / 0.3f));
                    m.bridge.sample(model, m.bridgeT, m.b, false);
                    Clip.mix(out, m.b, bw, out);
                }
            }
            if (m.one != null && oneW > 0f) {
                m.one.sample(model, m.oneT, m.b, false);
                Clip.mix(out, m.b, oneW, out);
            }
            put(model, out, Math.max(m.airW, oneW));
        } else {
            m.one.sample(model, m.oneT, m.b, false);
            put(model, m.b, LandFix.fade(oneW, m, dt));
        }
    }

    static Clip bridge(Clip from, Clip to) {
        if (from == Clip.GLIDE && to == Clip.FLAP) return Clip.GLIDE_TO_FLAP;
        if (from == Clip.FLAP && to == Clip.GLIDE) return Clip.FLAP_TO_GLIDE;
        if (from == Clip.DIVE && (to == Clip.FLAP || to == Clip.GLIDE || to == Clip.HOVER)) return Clip.DIVE_OUT;
        if ((from == Clip.FLAP || from == Clip.GLIDE) && to == Clip.DIVE) return Clip.DIVE_IN;
        return null;
    }

    private static void put(TabulaModel model, Clip.Pose p, float w) { put(model, p, w, n -> true); }
    private static void put(TabulaModel model, Clip.Pose p, float w, java.util.function.Predicate<String> which) {
        Clip.set(model, p, w, which);
        AdvancedModelBox body = model.getCube("BodyUpper");
        if (body != null) body.rotationPointY = Mth.lerp(w, body.rotationPointY, body.defaultPositionY - p.lift);
    }

    /**
     * On its feet, before the legs are fitted to the ground: the walk's nod and bob, the flap-run's raised chest,
     * standing about. Returns nothing; the wings of the run are put on afterwards (runWings).
     */
    static void feet(TabulaModel model, EntityDragonBase d, St m, Gait.Feet ft, boolean idle, float partial, float dt) {
        boolean moving = ft.still == 0;
        boolean run = dev.iafvivo.Stride.running(d);
        m.walkW = Alive.approach(m.walkW, moving && !run ? 1f : 0f, 5f, dt);
        m.runW = Alive.approach(m.runW, moving && run ? 1f : 0f, 5f, dt);
        m.idleW = Alive.approach(m.idleW, idle ? 1f : 0f, idle ? 0.8f : 3f, dt);
        AdvancedModelBox body = model.getCube("BodyUpper");
        double dp = ft.phase - ft.phaseO; if (dp < 0) dp += 1.0;
        double phase = (ft.phaseO + dp * partial) % 1.0;                 // between ticks, so the layers glide instead of stepping
        if (m.walkW > 0.01f && Clip.WALK != null) {
            Clip.WALK.sample(model, (float) phase * Clip.WALK.length, m.a, false);
            for (var e : m.a.d.entrySet()) { float[] v = e.getValue(); v[1] = 0f; v[2] = 0f; }   // only the nod and bob: the turn and roll come from the feet
            Clip.add(model, m.a, m.walkW, n -> n.equals("BodyUpper") || neck(n));
        }
        if (m.runW > 0.01f && Clip.RUN != null && ft.rest != null) {
            float ph = (float) ((phase * ft.rest.legMulRun) % 1.0);
            Clip.RUN.sample(model, ph * Clip.RUN.length, m.c, false);
            Clip.add(model, m.c, m.runW, n -> neck(n) || n.equals("BodyLower"));
            float[] bu = m.c.d.get("BodyUpper");
            if (body != null && bu != null) {
                float px = bu[0] * m.runW;
                body.rotateAngleX += px; body.rotateAngleZ += bu[2] * m.runW;
                body.rotationPointY += -m.c.lift * m.runW - body.defaultPositionZ * Mth.sin(px);   // the chest up, about the hips
            }
        }
        if (m.idleW > 0.01f && Clip.IDLE != null) {
            m.idleT += dt;
            Clip.IDLE.sample(model, m.idleT, m.b, false);
            Clip.add(model, m.b, m.idleW, n -> torso(n) || neck(n));
            if (body != null) body.rotationPointY -= m.b.lift * m.idleW;
        } else if (m.idleW <= 0.01f) m.idleT = 0f;
    }

    /** after the legs: running, the wings beat (they don't step) */
    static void runWings(TabulaModel model, St m) {
        if (m.runW > 0.01f && Clip.RUN != null) Clip.set(model, m.c, m.runW, Moves::wing);
    }

    /** sitting: breathing, looking about, the tail on the ground; now and then a yawn or a shake of the head */
    static void sit(TabulaModel model, EntityDragonBase d, St m, boolean sitting, boolean tired, long tick, java.util.Random rnd, float dt) {
        m.sitW = Alive.approach(m.sitW, sitting ? 1f : 0f, sitting ? 1.2f : 4f, dt);
        if (m.sitW <= 0.01f || Clip.SIT == null) { m.nextOcc = tick + 300 + rnd.nextInt(600); m.occ = null; return; }
        if (m.occ == null && m.sitW > 0.9f && tick >= m.nextOcc) {
            m.nextOcc = tick + 600 + rnd.nextInt(800);
            m.occ = tired ? Clip.YAWN : rnd.nextFloat() < 0.6f ? Clip.SHAKE : null;
            m.occT = 0f; m.said = 0;
        }
        if (m.occ != null) {
            m.occT += dt;
            if (m.occT >= m.occ.length) m.occ = null;
        }
        m.occW = m.occ == null ? 0f : Mth.clamp(Math.min(m.occT / 0.2f, (m.occ.length - m.occT) / 0.3f), 0f, 1f);
        m.sitT += dt;
        AdvancedModelBox body = model.getCube("BodyUpper");
        java.util.function.Predicate<String> bones = n -> n.equals("BodyUpper") || neck(n) || n.equals("Jaw") || n.startsWith("Tail");
        Clip.SIT.sample(model, m.sitT, m.a, true);
        float base = m.sitW * (1f - 0.7f * m.occW);
        Clip.add(model, m.a, base, bones);
        if (body != null) body.rotationPointY -= m.a.lift * base;
        if (m.occ != null) {
            m.occ.sample(model, m.occT, m.b, true);
            Clip.add(model, m.b, m.occW * m.sitW, bones);
            if (body != null) body.rotationPointY -= m.b.lift * m.occW * m.sitW;
            // the sound of it: a deep breath out; the shake, like a wolf shaking off water
            var lvl = d.level();
            if (m.occ == Clip.SHAKE) {
                if (m.said == 0 && m.occT >= 0.5f) { m.said = 1; lvl.playLocalSound(d.getX(), d.getY(), d.getZ(), SoundEvents.HORSE_BREATHE, SoundSource.NEUTRAL, 1.4f, 0.5f, false); }
                if (m.said == 1 && m.occT >= 0.7f) { m.said = 2; lvl.playLocalSound(d.getX(), d.getY(), d.getZ(), SoundEvents.WOLF_SHAKE, SoundSource.NEUTRAL, 1.6f, 0.55f, false); }
            } else if (m.said == 0 && m.occT >= 1.3f) { m.said = 1; lvl.playLocalSound(d.getX(), d.getY(), d.getZ(), SoundEvents.HORSE_BREATHE, SoundSource.NEUTRAL, 1.0f, 0.42f, false); }
        }
    }
}
