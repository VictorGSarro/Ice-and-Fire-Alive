package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.vladeezyy.rampart.client.model.AdvancedModelBox;
import dev.vladeezyy.rampart.client.model.TabulaModel;
import dev.vladeezyy.rampart.client.model.basic.BasicModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Procedural walking, the way a four-legged animal walks (a lateral-sequence walk):
 * - one clock (the gait phase) moves forward with the distance the body travels (and with how far it turns);
 * - every limb has its own place in the cycle: left hind 0, left fore 1/4, right hind 1/2, right fore 3/4;
 * - each limb stands for most of its cycle (stance: pinned in the world while the body passes over it) and swings for
 *   the rest (lift, carry forward, set down); left and right of the same end are half a cycle apart, so one always
 *   goes back while the other comes forward, and never both are up; the short hind legs step twice per wing step;
 * - a limb lands ahead of its home and is lifted once the body has carried it behind; the wing-hands land at their
 *   reach in front of the shoulder and are lifted when they are back at the middle of the body.
 * Limb poses are then solved with a 3D two-bone IK from the rest (ground) pose, ignoring Ice and Fire's walk cycle.
 * Limbs: 0 RR, 1 RL (rear legs), 2 FR, 3 FL (wing-hands). Model space: units, y down, head to -z, +x = left.
 */
final class Gait {
    private Gait() {}

    static final String[] ROOT = {"ThighR", "ThighL", "armR1", "armL1"};
    static final String[] MID = {"LegR", "LegL", "armR2", "armL2"};
    static final String[] CLAW = {null, null, "ClawR", "ClawL"};
    static final float FOOT_Y = 6.5f, FOOT_Z = 1.0f;       // rear foot tip in the shin's frame
    static final float[] ARC = {5f, 5f, 6.5f, 6.5f};   // swing height (units): the hind feet fold up high, the wing-hands lift and swing out (as the reference walk)
    static final float OUT_WING = 3f;                      // how far out to the side a wing-hand swings (units)
    static final int[] PAIR = {1, 0, 3, 2};                // the other limb of the same end
    static final float GROUND_Y = 24.016f;                 // model y of the ground plane
    // place of each limb in the cycle (lateral sequence); the gallop is the same walk taken to its extremes: each
    // limb reaches as far as it goes and stands a shorter share of the cycle
    static final float[] OFF_WALK = {0.5f, 0.0f, 0.75f, 0.25f};
    // share of the cycle each limb stands on the ground: the wing-hands 70% (a quick swing that keeps up with the
    // feet, also in the gallop); the hind feet 55% (a slow, full swing: lift, fold, reach, plant)
    static final float DUTY_WING = 0.7f, DUTY_LEG = 0.55f;
    static final float DUTY_WALK = DUTY_WING;

    /** rest contacts and stride, per model (type/age), in model units so it follows the dragon's size and type */
    static final class Rest {
        final float[] f = new float[4], r = new float[4], h = new float[4];
        float stride, turnR;                         // body travel per cycle; distance of the limbs from the turn centre
        final float[] center = new float[4];         // where each limb's stance is centred, ahead (+) of its home
        // each limb's own size: its shoulder/hip (forward), how far forward or back of it the limb reaches on the ground,
        // and its full straight length; short hind legs step more often than the long wing-arms (legMul per cycle)
        final float[] rootF = new float[4], reach = new float[4], straight = new float[4];
        final float[] rootR = new float[4], rootH = new float[4], longest = new float[4];   // shoulder/hip: side, height; limb at full stretch
        final float[] wingDown = new float[4];       // how far below the ground plane a wing-hand really reaches (units)
        int legMul = 1, legMulRun = 1;
        float strideRun;                             // gallop: wing-hands from their furthest reach ahead to furthest back
        final float[] centerRun = new float[4];
        // lowest point of the chest and of the belly (forward, height over the ground plane), tail joints, all in units
        float chestF, chestH, hipF, hipH, waistF;        // waist: where the chest bends up from the hips
        final float[] tailF = new float[6], tailH = new float[6], tailSeg = new float[6], tailDroop = new float[6];   // droop: rad below level, rest pose
    }
    static final Map<TabulaModel, Rest> RESTS = new WeakHashMap<>();

    static final class Feet {
        final double[][] cur = new double[4][3], prev = new double[4][3], from = new double[4][3], to = new double[4][3];
        final int[] t = new int[4], n = new int[4];
        final boolean[] swing = new boolean[4], tidy = new boolean[4], done = new boolean[4];   // done: stepped in this cycle
        final float[] plantYaw = new float[4];
        final boolean[] supported = {true, true, true, true};   // false: no ground found, the limb only hangs down
        final boolean[] landed = new boolean[4];                  // set down this tick (the body takes a small knock)
        final boolean[] overVoid = new boolean[4];                // a wing-hand with nothing at all it could reach under it
        final float[] slope = new float[4];                       // ground slope under a planted foot (rad, + = rising ahead)
        double phase, phaseO;                                     // place in the cycle, now and last tick
        boolean init; int still; Rest rest;
        Object hop, hopDone;                                      // the standing turn whose hop the feet are in / have landed from
        float hopFrom, hopTo;                                     // its headings (deg)
    }

    // ------------------------------------------------------------------ ticking (world)

    /** home of a limb (where it stands in the rest pose), in the world */
    static double[] home(Rest r, int i, double x, double z, double fx, double fz, double rx, double rz, float bpu) {
        float side = r.r[i] * (i >= 2 ? 0.8f : 1f);              // wing-hands are planted a little closer to the body
        return new double[]{x + (fx * r.f[i] + rx * side) * bpu, z + (fz * r.f[i] + rz * side) * bpu};
    }

    static void tick(EntityDragonBase d, Feet ft, float bpu, double bodyY) {
        Rest rest = ft.rest;
        if (rest == null) return;
        Level lvl = d.level();
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double x = d.getX(), z = d.getZ();
        double vx = d.getX() - d.xo, vz = d.getZ() - d.zo, speed = Math.sqrt(vx * vx + vz * vz);
        double turn = Mth.wrapDegrees(d.yBodyRot - d.yBodyRotO) * Mth.DEG_TO_RAD;   // rad/tick, > 0 turning right
        boolean run = dev.iafvivo.Stride.running(d);
        float[] off = OFF_WALK;
        double L = (run ? rest.strideRun : rest.stride) * bpu;           // blocks travelled per cycle
        double R = rest.turnR * bpu;
        double lin = speed, rot = Math.abs(turn) * R;                    // how fast the limbs are carried (blocks/tick)
        double carry = lin + rot;
        double mLin = carry > 1e-4 ? lin / carry : 1;                    // share of the step that is going ahead / turning
        ft.still = carry < 0.01 ? ft.still + 1 : 0;
        // the steps never come faster than a body this size can swing its legs: past that, each stride gets longer
        // (reaching further, the feet left further back) instead of the legs whirring
        double maxRate = run ? 0.09 : 0.065;                             // cycles per tick
        double L0 = Math.max(1e-3, L);
        L = Math.max(L0, Math.min(L0 * 1.8, carry / maxRate));         // never longer than the legs can stand (the feet slip past it)
        double stretch = L / L0;
        double dPhase = carry / L;
        ft.phaseO = ft.phase;
        ft.phase = (ft.phase + dPhase) % 1.0;
        for (int i = 0; i < 4; i++) System.arraycopy(ft.cur[i], 0, ft.prev[i], 0, 3);
        if (ft.init && hop(d, ft, lvl, x, z, fx, fz, rx, rz, bpu, bodyY)) return;
        for (int i = 0; i < 4; i++) {
            double[] hm = home(rest, i, x, z, fx, fz, rx, rz, bpu);
            double hx = hm[0], hz = hm[1];
            if (i >= 2 && run && carry > 0.01) {
                // running like a bird, the wings beat (Moves) and don't step: their spots go along with the body, ready to
                // be stood on again when it slows down
                ft.cur[i][0] = hx; ft.cur[i][2] = hz; ft.cur[i][1] = ground(lvl, hx, hz, bodyY, bpu);
                ft.swing[i] = false; ft.overVoid[i] = false; ft.supported[i] = true; ft.done[i] = false;
                continue;
            }
            int mul = i < 2 ? (run ? rest.legMulRun : rest.legMul) : 1;   // short hind legs: more steps per cycle
            float duty = i < 2 ? DUTY_LEG : DUTY_WING;
            float local = (float) ((ft.phase * mul + 1.0 - off[i]) % 1.0);   // a later place in the cycle steps later
            if (local < duty) ft.done[i] = false;                      // back in its stance part of the cycle
            if (!ft.init) {
                ft.cur[i][0] = hx; ft.cur[i][2] = hz; ft.cur[i][1] = ground(lvl, hx, hz, bodyY, bpu);
                ft.plantYaw[i] = d.yBodyRot;
                System.arraycopy(ft.cur[i], 0, ft.prev[i], 0, 3);
                continue;
            }
            if (ft.swing[i]) {
                ft.t[i]++;
                float k = Math.min(1f, ft.t[i] / (float) ft.n[i]);
                if (!ft.tidy[i] && k < 0.7f) target(d, ft, rest, i, hx, hz, x, z, fx, fz, rx, rz, vx, vz, speed, turn, mLin, duty, L / mul, R, run, bpu, bodyY);
                double lift;
                float e;
                if (i < 2) {
                    // a digitigrade step: the foot peels up and curls back a little (the leg folds), then swings
                    // forward high, reaches out and comes down; the height peaks early, while it is still folded
                    float kk = Mth.clamp((k - 0.22f) / 0.68f, 0f, 1f);
                    e = kk * kk * (3 - 2 * kk) - 0.12f * Mth.sin((float) Math.PI * Math.min(1f, k / 0.35f));
                    lift = Math.pow(Math.sin(Math.PI * Math.pow(k, 0.75)), 0.7) * (ARC[i] * (run ? 1.3 : 1) * bpu + Math.max(0, ft.to[i][1] - ft.from[i][1]));
                } else {
                    // wing-hands: lift first, then carry forward in an arc out to the side, then set down
                    float kk = Mth.clamp((k - 0.15f) / 0.75f, 0f, 1f);
                    e = kk * kk * (3 - 2 * kk);
                    lift = Math.pow(Math.sin(Math.PI * k), 0.6) * (ARC[i] * bpu + Math.max(0, ft.to[i][1] - ft.from[i][1]));
                }
                for (int a = 0; a < 3; a++) ft.cur[i][a] = Mth.lerp(e, ft.from[i][a], ft.to[i][a]);
                ft.cur[i][1] += lift;
                if (i >= 2) {
                    double out = Math.signum(rest.r[i]) * OUT_WING * bpu * Math.sin(Math.PI * k);
                    ft.cur[i][0] += rx * out; ft.cur[i][2] += rz * out;
                }
                if (ft.t[i] >= ft.n[i]) {
                    ft.swing[i] = false; System.arraycopy(ft.to[i], 0, ft.cur[i], 0, 3);
                    ft.plantYaw[i] = d.yBodyRot; ft.landed[i] = true;
                    if (i < 2) ft.slope[i] = slopeAt(lvl, ft.cur[i][0], ft.cur[i][2], ft.cur[i][1], fx, fz, bpu);
                }
                continue;
            }
            // its turn in the cycle has come: lift it and carry it to where it lands
            boolean due = carry >= 0.003 && local >= duty && !ft.done[i];
            double dx = ft.cur[i][0] - hx, dz = ft.cur[i][2] - hz, dist = Math.sqrt(dx * dx + dz * dz);
            double span = (Math.abs(rest.center[i]) + duty * rest.stride * 0.5 * stretch / mul) * bpu;
            boolean lost = Math.abs(ground(lvl, ft.cur[i][0], ft.cur[i][2], ft.cur[i][1], bpu) - ft.cur[i][1]) > 0.8;
            double behind = rest.rootF[i] - ((ft.cur[i][0] - x) * fx + (ft.cur[i][2] - z) * fz) / bpu;   // units behind its shoulder/hip
            // never leave a limb behind, never stretched further back than it reaches
            boolean urgent = dist > span * 1.5 + 0.3 || lost || behind > 0.95f * rest.reach[i] * stretch || ft.overVoid[i];
            // standing still: a limb left far from its home is brought back, one at a time, never both of a pair
            boolean tidy = ft.still > 20 && dist > Math.max(0.15, 0.25 * duty * L) && !ft.swing[PAIR[i]]
                    && !anySwing(ft);
            if (!(due || urgent || tidy) || (ft.swing[PAIR[i]] && !urgent)) continue;
            ft.from[i] = ft.cur[i].clone();
            ft.tidy[i] = tidy && !due && !urgent;
            if (due) ft.done[i] = true;
            int minN = i >= 2 ? 6 : 4;
            int n = dPhase > 1e-5 ? (int) Math.round((1 - duty) / (dPhase * mul)) : 10;
            ft.n[i] = Mth.clamp(ft.tidy[i] ? 10 : n, minN, 24);
            ft.t[i] = 0; ft.swing[i] = true;
            if (ft.tidy[i]) {
                ft.to[i][0] = hx; ft.to[i][2] = hz;
                double gd = i >= 2 ? groundDeep(lvl, hx, hz, bodyY, bpu) : ground(lvl, hx, hz, bodyY, bpu);
                ft.supported[i] = !Double.isNaN(gd);
                ft.to[i][1] = Double.isNaN(gd) ? bodyY - (i >= 2 ? 6 : 3) * bpu : gd;
            } else target(d, ft, rest, i, hx, hz, x, z, fx, fz, rx, rz, vx, vz, speed, turn, mLin, duty, L / mul, R, run, bpu, bodyY);
        }
        ft.init = true;
        // the walking (rider's side) hears of a wing-hand over nothing, and where it last stood with both on ground
        boolean hang = ft.overVoid[2] || ft.overVoid[3];
        dev.iafvivo.Stride.WING_VOID.put(d, hang);
        if (!hang) dev.iafvivo.Stride.SAFE.put(d, new double[]{x, z});
    }

    static final float[] TUCK = {3f, 3f, 2.5f, 2.5f};   // how far the feet draw up in a hop (units)

    /**
     * A hopping standing turn (Lock, a clip with an air time). Crouching, the feet hold where they stand while the body
     * winds into the turn over them; then all four push off, are carried up with the body and swing round ahead of it
     * (the wing-hands first), toward the heading it is turning to, and come down on their homes there. True while the
     * feet are held or off the ground (no stepping meanwhile).
     */
    static boolean hop(EntityDragonBase d, Feet ft, Level lvl, double x, double z, double fx, double fz, double rx, double rz,
                       float bpu, double bodyY) {
        dev.iafvivo.Lock.Turn tr = dev.iafvivo.Lock.standingTurn(d);
        float[] air = tr != null ? tr.clip.air : null;
        boolean up = ft.hop != null;
        if (!up && (air == null || tr == ft.hopDone)) return false;
        if (!up && tr.t < air[0]) return true;                     // crouching: the feet stay put, the body winds up
        boolean gone = up && tr != ft.hop;                         // the turn ended or was dropped mid-air: land now
        float k = gone ? 1f : Mth.clamp((tr.t - air[0]) / (air[1] - air[0]), 0f, 1f);
        if (!up) {
            ft.hop = tr;
            for (int i = 0; i < 4; i++) { ft.from[i] = ft.cur[i].clone(); ft.swing[i] = false; ft.tidy[i] = false; }
            ft.hopFrom = tr.start; ft.hopTo = tr.start + tr.total;
        }
        double lift = gone ? 0 : Math.max(0f, tr.clip.lift(tr.t)) * bpu;
        for (int i = 0; i < 4; i++) {
            // round along an arc about the body: the heading each limb is carried toward runs ahead of the body's own
            float ki = gone ? 1f : Mth.clamp(k / (i >= 2 ? 0.8f : 1f), 0f, 1f), e = ki * ki * (3 - 2 * ki);
            double h = (gone ? d.yBodyRot : Mth.lerp(e, ft.hopFrom, ft.hopTo)) * Mth.DEG_TO_RAD;
            double hfx = -Math.sin(h), hfz = Math.cos(h);
            double[] hm = home(ft.rest, i, x, z, hfx, hfz, -hfz, hfx, bpu);
            double s0 = ft.hopFrom * Mth.DEG_TO_RAD, sfx = -Math.sin(s0), sfz = Math.cos(s0);
            double[] h0 = home(ft.rest, i, x, z, sfx, sfz, -sfz, sfx, bpu);   // where it stood, against the start heading
            double gy = ground(lvl, hm[0], hm[1], bodyY, bpu);
            ft.cur[i][0] = hm[0] + (1 - e) * (ft.from[i][0] - h0[0]);
            ft.cur[i][2] = hm[1] + (1 - e) * (ft.from[i][2] - h0[1]);
            ft.cur[i][1] = Mth.lerp(e, ft.from[i][1], gy) + (k < 1f ? lift + TUCK[i] * bpu * Mth.sin((float) Math.PI * k) : 0);
            if (k >= 1f) {
                ft.cur[i][1] = gy; ft.plantYaw[i] = d.yBodyRot; ft.landed[i] = true; ft.done[i] = false; ft.supported[i] = true;
                if (i < 2) ft.slope[i] = slopeAt(lvl, ft.cur[i][0], ft.cur[i][2], gy, fx, fz, bpu);
            }
        }
        if (k >= 1f) { ft.hopDone = ft.hop; ft.hop = null; return false; }
        return true;
    }

    /** how steeply the ground rises ahead (+) or falls (-) under a foot, along the body's heading */
    static float slopeAt(Level lvl, double x, double z, double y, double fx, double fz, float bpu) {
        double dd = Math.max(0.3, 3 * bpu);
        double a = Alive.probe(lvl, x + fx * dd, z + fz * dd, y + 1.0, 2.0), b = Alive.probe(lvl, x - fx * dd, z - fz * dd, y + 1.0, 2.0);
        if (Double.isNaN(a)) a = y;
        if (Double.isNaN(b)) b = y;
        return (float) Mth.clamp(Math.atan2(a - b, 2 * dd), -0.8, 0.8);
    }

    // how each hind foot is tipped this frame (rad, + = toes down): set by pose() before the leg is solved
    static final float[] TOE_PITCH = new float[2];

    static boolean anySwing(Feet ft) { return ft.swing[0] || ft.swing[1] || ft.swing[2] || ft.swing[3]; }

    /**
     * Where a swinging limb lands: ahead of its home along the way the body moves (by its stance centre plus half a
     * stance), or, turning, round to the side the body turns to (a wing-hand reaches out sideways, not forward);
     * never further out or in than the limb can go sideways.
     */
    static void target(EntityDragonBase d, Feet ft, Rest rest, int i, double hx, double hz, double x, double z,
                       double fx, double fz, double rx, double rz, double vx, double vz, double speed, double turn,
                       double mLin, float duty, double L, double R, boolean run, float bpu, double bodyY) {
        double reach = (run ? rest.centerRun[i] : rest.center[i]) * bpu + duty * L * 0.5;
        double dirx = fx, dirz = fz;
        if (speed > 1e-3) { dirx = vx / speed; dirz = vz / speed; }
        double tx = hx + dirx * reach * mLin, tz = hz + dirz * reach * mLin;
        if (mLin < 1) {
            // turning: the home is swung round the body's centre by half of what one stance covers
            double ang = Math.signum(turn) * Math.min(0.5, duty * L * 0.5 / Math.max(0.1, R)) * (1 - mLin);
            double ox = hx - x, oz = hz - z, c = Math.cos(ang), sn = Math.sin(ang);
            // yaw > 0 turns right (clockwise seen from above): rotate the offset the same way
            double nx = ox * c - oz * sn, nz = ox * sn + oz * c;
            tx += (x + nx) - hx; tz += (z + nz) - hz;
        }
        // never further out (or in) than the limb can go sideways: no stretched or crossed legs
        float side = rest.r[i] * (i >= 2 ? 0.8f : 1f);
        double ox = tx - x, oz = tz - z, F = ox * fx + oz * fz, Rr = ox * rx + oz * rz;
        // and never further ahead or behind its shoulder/hip than the limb is long; going up a slope the ground comes
        // closer to the shoulder, so a wing-hand reaches further forward (and higher) onto it
        double upHill = 0;
        if (i >= 2) {
            double g0 = groundDeep(d.level(), tx, tz, bodyY, bpu);
            if (!Double.isNaN(g0)) upHill = Mth.clamp((g0 - bodyY) / Math.max(0.3, 8 * bpu), 0, 1);
        }
        F = Mth.clamp(F, (rest.rootF[i] - 0.9 * rest.reach[i]) * bpu, (rest.rootF[i] + (0.85 + 0.35 * upHill) * rest.reach[i]) * bpu);
        double lat = (0.3 * Math.abs(side) + 1.0) * bpu;
        Rr = side * bpu + Mth.clamp(Rr - side * bpu, -lat, lat);
        tx = x + fx * F + rx * Rr; tz = z + fz * F + rz * Rr;
        Level lvl = d.level();
        double gd = i >= 2 ? groundDeep(lvl, tx, tz, bodyY, bpu) : ground(lvl, tx, tz, bodyY, bpu);
        if (i >= 2) {
            // a wing-hand never goes down onto air: if nothing it could really reach is under that spot, it takes a
            // shorter step back toward where it stands now; if there is nothing anywhere, it says so (Stride backs off)
            ft.overVoid[i] = overVoid(lvl, rest, i, tx, tz, bodyY, bpu);
            if (ft.overVoid[i]) {
                for (double f : new double[]{0.25, 0.5, 0.75, 1.0}) {
                    double cx = Mth.lerp(f, tx, ft.cur[i][0]), cz = Mth.lerp(f, tz, ft.cur[i][2]);
                    if (!overVoid(lvl, rest, i, cx, cz, bodyY, bpu)) {
                        tx = cx; tz = cz; gd = groundDeep(lvl, tx, tz, bodyY, bpu); ft.overVoid[i] = false; break;
                    }
                }
            }
        }
        ft.supported[i] = !Double.isNaN(gd);
        ft.to[i][0] = tx; ft.to[i][2] = tz;
        ft.to[i][1] = Double.isNaN(gd) ? bodyY - (i >= 2 ? 6 : 3) * bpu : gd;   // nothing below: hang a little, don't dive
    }

    /** nothing solid in the column at (x,z), from a little above the body down to as far as the wing-hand reaches */
    static boolean overVoid(Level lvl, Rest r, int i, double x, double z, double bodyY, float bpu) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(bodyY + 3.0), Mth.floor(z));
        int bottom = Mth.floor(bodyY - 0.5 - r.wingDown[i] * bpu);
        for (; p.getY() >= bottom; p.move(0, -1, 0)) {
            var st = lvl.getBlockState(p);
            if (dev.iafvivo.Stride.footing(lvl, p, st) || !st.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    /** wing-hands going downhill: look much further down; with nothing in reach, stretch down as far as they can */
    static double groundDeep(Level lvl, double x, double z, double ref, float bpu) {
        double up = 0.5 + 16 * bpu, down = 1.0 + 32 * bpu;   // the body tips up to 85 degrees: the hands reach far up and down
        return Alive.probe(lvl, x, z, ref + up, up + down);       // NaN: no ground within reach
    }

    /** ground top under (x,z), searched around a reference height; falls back to the reference */
    static double ground(Level lvl, double x, double z, double ref, float bpu) {
        double up = 0.5 + 9 * bpu, down = 0.5 + 14 * bpu;       // what the legs can reach, by size/age
        double g = Alive.probe(lvl, x, z, ref + up, up + down);
        return Double.isNaN(g) ? ref : g;
    }

    /** a limb's position relative to its home: {forward, up} in blocks (interpolated) */
    static double[] offset(EntityDragonBase d, Feet f, int i, float bpu, float partial) {
        Rest r = f.rest;
        double yaw = Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot) * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double ex = Mth.lerp(partial, d.xo, d.getX()), ez = Mth.lerp(partial, d.zo, d.getZ()), ey = Mth.lerp(partial, d.yo, d.getY());
        float side = r.r[i] * (i >= 2 ? 0.8f : 1f);
        double hx = ex + (fx * r.f[i] + rx * side) * bpu, hz = ez + (fz * r.f[i] + rz * side) * bpu;
        double px = Mth.lerp(partial, f.prev[i][0], f.cur[i][0]), pz = Mth.lerp(partial, f.prev[i][2], f.cur[i][2]);
        double py = Mth.lerp(partial, f.prev[i][1], f.cur[i][1]);
        return new double[]{(px - hx) * fx + (pz - hz) * fz, py - ey};
    }

    /** 0 when planted; rises to 1 mid-swing and back to 0 at touch-down (smooth across frames) */
    static float lifted(Feet f, int i, float partial) {
        if (!f.swing[i] || f.n[i] <= 0) return 0f;
        float k = Mth.clamp((f.t[i] + partial) / f.n[i], 0f, 1f);
        return Mth.sin((float) Math.PI * k);
    }

    // ------------------------------------------------------------------ rendering (model)

    static Rest rest(TabulaModel m) {
        return RESTS.computeIfAbsent(m, k -> {
            Rest r = new Rest();
            for (int i = 0; i < 4; i++) {
                AdvancedModelBox mid = m.getCube(MID[i]);
                if (mid == null) return null;
                Vector3f e = world(mid, true).transformPosition(endLocal(m, i, true));
                r.f[i] = -e.z; r.r[i] = -e.x; r.h[i] = GROUND_Y - e.y;
            }
            // wing-hands reach forward to the head's distance plus ~20%; rear feet keep their own stride
            AdvancedModelBox head = m.getCube("Head");
            float headF = head != null ? -world(head, true).transformPosition(new Vector3f()).z : r.f[2] + 16f;
            // the wing-hands land at 70% of the way to the head and are lifted at the middle of the body; one stance
            // covers that much of the body's travel, so the cycle (stride) follows from it; hind feet stand centred
            float wf = (r.f[2] + r.f[3]) / 2, lf = (r.f[0] + r.f[1]) / 2;
            float front = Math.max(4f, 0.7f * (headF - wf)), back = Math.max(2f, 0.5f * (wf - lf));
            r.stride = Mth.clamp((front + back) / DUTY_WALK, 12f, 34f);
            float half = DUTY_WALK * r.stride * 0.5f;
            r.center[0] = r.center[1] = 0f;
            r.center[2] = r.center[3] = half - back;
            r.turnR = Math.max(4f, 0.5f * (wf - lf));
            for (int i = 0; i < 4; i++) {
                AdvancedModelBox root = m.getCube(ROOT[i]), mid = m.getCube(MID[i]);
                Vector3f rp = world(root, true).transformPosition(new Vector3f());
                Vector3f mp = world(mid, true).transformPosition(new Vector3f());
                Vector3f ep = world(mid, true).transformPosition(endLocal(m, i, true));
                r.rootF[i] = -rp.z; r.rootR[i] = -rp.x; r.rootH[i] = GROUND_Y - rp.y;
                r.straight[i] = rp.distance(mp) + mp.distance(ep);
                float longest = i >= 2 ? 1.1f * rp.distance(ep) : r.straight[i] + 2.5f;   // wings: as the IK allows; legs: + hip give
                r.longest[i] = longest;
                float hgt = GROUND_Y - rp.y;
                if (i >= 2) r.wingDown[i] = Math.max(2f, 0.95f * r.straight[i] - hgt + 10f);  // arm straight down, plus the body tipping forward
                float side = Math.abs(r.r[i] * (i >= 2 ? 0.8f : 1f) - (-rp.x));
                float flat = (float) Math.sqrt(Math.max(0f, longest * longest - hgt * hgt));
                r.reach[i] = Math.max(3f, (float) Math.sqrt(Math.max(0f, flat * flat - side * side)));
            }
            float legReach = Math.min(r.reach[0], r.reach[1]);
            r.legMul = Mth.clamp((int) Math.ceil(DUTY_LEG * r.stride / (1.6f * legReach)), 1, 3);
            // gallop: the wing-hands pull from as far ahead as they reach to as far back as they reach
            float wReach = Math.min(r.reach[2], r.reach[3]), wRoot = (r.rootF[2] + r.rootF[3]) / 2;
            float fr = wRoot + 0.85f * wReach - wf, bk = wf - (wRoot - 0.9f * wReach);
            r.strideRun = Mth.clamp((fr + bk) / DUTY_WING, r.stride, 60f);
            float halfRun = DUTY_WING * r.strideRun * 0.5f;
            r.centerRun[2] = r.centerRun[3] = fr - halfRun;
            // hind legs stretch out to their full reach, stepping as often as that needs
            r.legMulRun = Mth.clamp((int) Math.ceil(DUTY_LEG * r.strideRun / (1.75f * legReach)), 1, 4);
            float lRoot = (r.rootF[0] + r.rootF[1]) / 2;
            r.centerRun[0] = r.centerRun[1] = lRoot - lf;
            float[] c = lowest(m.getCube("BodyUpper")), b = lowest(m.getCube("BodyLower"));
            r.chestF = c[0]; r.chestH = c[1]; r.hipF = b[0]; r.hipH = b[1];
            AdvancedModelBox lowerBox = m.getCube("BodyLower");
            r.waistF = lowerBox != null ? -world(lowerBox, true).transformPosition(new Vector3f()).z : 0f;
            Vector3f prev = null;
            for (int i = 0; i < Alive.TAIL.length; i++) {
                AdvancedModelBox t = m.getCube(Alive.TAIL[i]);
                Vector3f j = t != null ? world(t, true).transformPosition(new Vector3f()) : null;
                if (j == null) { r.tailF[i] = i > 0 ? r.tailF[i - 1] - 8f : -10f; r.tailH[i] = i > 0 ? r.tailH[i - 1] : 10f; }
                else { r.tailF[i] = -j.z; r.tailH[i] = GROUND_Y - j.y; }
                if (i > 0) r.tailSeg[i - 1] = prev != null && j != null ? prev.distance(j) : 8f;
                prev = j;
            }
            r.tailSeg[5] = r.tailSeg[4] * 0.8f;
            for (int i = 0; i < 5; i++) r.tailDroop[i] = (float) Math.atan2(r.tailH[i] - r.tailH[i + 1], Math.max(0.5f, r.tailF[i] - r.tailF[i + 1]));
            r.tailDroop[5] = r.tailDroop[4];
            return r;
        });
    }

    /** {forward, height} (units) of the lowest corner of a box in the rest pose; {0, 8} if missing */
    static float[] lowest(AdvancedModelBox b) {
        if (b == null || b.cubeList.isEmpty()) return new float[]{0f, 8f};
        Matrix4f w = world(b, true);
        float bestY = -Float.MAX_VALUE, bestF = 0f;
        for (var box : b.cubeList)
            for (int k = 0; k < 8; k++) {
                Vector3f v = w.transformPosition(new Vector3f((k & 1) == 0 ? box.posX1 : box.posX2,
                        (k & 2) == 0 ? box.posY1 : box.posY2, (k & 4) == 0 ? box.posZ1 : box.posZ2));
                if (v.y > bestY) { bestY = v.y; bestF = -v.z; }
            }
        return new float[]{bestF, GROUND_Y - bestY};
    }

    /** put every limb back to its rest pose (drops Ice and Fire's walk cycle on the limbs) */
    static void resetLimbs(TabulaModel m) {
        for (String n : ROOT) { AdvancedModelBox b = m.getCube(n); if (b != null) resetTree(b); }
    }
    static void resetTree(AdvancedModelBox b) {
        b.rotateAngleX = b.defaultRotationX; b.rotateAngleY = b.defaultRotationY; b.rotateAngleZ = b.defaultRotationZ;
        b.rotationPointX = b.defaultPositionX; b.rotationPointY = b.defaultPositionY; b.rotationPointZ = b.defaultPositionZ;
        for (BasicModelPart c : b.childModels) if (c instanceof AdvancedModelBox a) resetTree(a);
    }

    /** world foot positions (blocks) -> model space -> IK */
    static void pose(TabulaModel m, EntityDragonBase d, Feet ft, float bpu, float partial, double bodyLiftBlocks) {
        Rest rest = ft.rest;
        double ex = Mth.lerp(partial, d.xo, d.getX()), ey = Mth.lerp(partial, d.yo, d.getY()), ez = Mth.lerp(partial, d.zo, d.getZ());
        double yaw = Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot) * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        for (int i = 0; i < 4; i++) {
            double wx = Mth.lerp(partial, ft.prev[i][0], ft.cur[i][0]) - ex;
            double wy = Mth.lerp(partial, ft.prev[i][1], ft.cur[i][1]) - ey;
            double wz = Mth.lerp(partial, ft.prev[i][2], ft.cur[i][2]) - ez;
            double F = wx * fx + wz * fz, R = wx * rx + wz * rz, U = wy;
            Vector3f target = new Vector3f((float) (-R / bpu), (float) (GROUND_Y - U / bpu - rest.h[i]), (float) (-F / bpu));
            if (i < 2) {
                // the foot rolls with the step: it peels off heel first (toes pointing down), curls forward through the
                // swing, reaches toes-up just before it lands, then sets flat; planted it lies along the ground
                if (ft.swing[i]) {
                    float k = Mth.clamp((ft.t[i] + partial) / Math.max(1f, ft.n[i]), 0f, 1f);
                    TOE_PITCH[i] = k < 0.3f ? 0.75f * k / 0.3f : k < 0.85f ? Mth.lerp((k - 0.3f) / 0.55f, 0.75f, -0.3f) : Mth.lerp((k - 0.85f) / 0.15f, -0.3f, -ft.slope[i]);
                } else TOE_PITCH[i] = -ft.slope[i];
            }
            solve(m, i, target);
        }
    }

    /** sitting: keep Ice and Fire's pose, only bring each limb end down/up to the ground right under it */
    static void sitOnGround(TabulaModel m, EntityDragonBase d, float bpu, float partial, boolean wings) {
        sitOnGround(m, d, bpu, partial, wings, false);
    }
    /** hind: the hind feet go onto the ground however high the body lifted them (an act moves the body, never the legs) */
    static void sitOnGround(TabulaModel m, EntityDragonBase d, float bpu, float partial, boolean wings, boolean hind) {
        sitOnGround(m, d, bpu, partial, wings, hind, false);
    }
    /** allDown: the wing-hands too go onto the ground however high they are (sitting) */
    static void sitOnGround(TabulaModel m, EntityDragonBase d, float bpu, float partial, boolean wings, boolean hind, boolean allDown) {
        double ex = Mth.lerp(partial, d.xo, d.getX()), ey = Mth.lerp(partial, d.yo, d.getY()), ez = Mth.lerp(partial, d.zo, d.getZ());
        double yaw = Mth.rotLerp(partial, d.yBodyRotO, d.yBodyRot) * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        for (int i = 0; i < (wings ? 4 : 2); i++) {
            AdvancedModelBox mid = m.getCube(MID[i]);
            if (mid == null) continue;
            Vector3f e = world(mid, false).transformPosition(endLocal(m, i, false));
            double F = -e.z * bpu, R = -e.x * bpu, U = (GROUND_Y - e.y) * bpu;
            boolean must = hind && (i < 2 || allDown);
            if (U > 4 * bpu && !must) continue;                         // lifted off the ground on purpose
            double wx = ex + fx * F + rx * R, wz = ez + fz * F + rz * R;
            double g = Alive.probe(d.level(), wx, wz, ey + U + 1.0, U + 3.0 + (must ? 4.0 : 0.0));
            if (Double.isNaN(g)) continue;
            float dh = (float) ((g - ey) - U);                         // >0: ground higher than the limb end
            if (Math.abs(dh) < 0.02) continue;
            solve(m, i, new Vector3f(e.x, e.y - dh / bpu, e.z));
        }
    }

    static Vector3f endLocal(TabulaModel m, int i, boolean def) {
        if (CLAW[i] == null) return new Vector3f(0, FOOT_Y, FOOT_Z);
        AdvancedModelBox c = m.getCube(CLAW[i]);
        if (c == null) return new Vector3f(0, 19f, 0);
        return def ? new Vector3f(c.defaultPositionX, c.defaultPositionY, c.defaultPositionZ)
                   : new Vector3f(c.rotationPointX, c.rotationPointY, c.rotationPointZ);
    }

    /** two-bone IK: bend the middle joint (its X axis) to get the distance, then swing the root to aim at the target */
    static void solve(TabulaModel m, int i, Vector3f targetModel) {
        AdvancedModelBox root = m.getCube(ROOT[i]), mid = m.getCube(MID[i]);
        if (root == null || mid == null) return;
        Matrix4f parent = root.getParent() == null ? new Matrix4f() : world(root.getParent(), false);
        Vector3f p = new Vector3f(root.rotationPointX, root.rotationPointY, root.rotationPointZ);
        Vector3f mp = new Vector3f(mid.rotationPointX, mid.rotationPointY, mid.rotationPointZ);
        Vector3f e = endLocal(m, i, false);
        if (i >= 2) {
            // a wing-hand never goes up past the shoulder: a high spot folds the arm (elbow up), it doesn't point a stick up
            Vector3f sh = new Matrix4f(parent).transformPosition(new Vector3f(p));
            float full = mp.length() + e.length();
            // up a slope it may go as high as the shoulder itself
            float up = Mth.clamp((GROUND_Y - targetModel.y) / 8f, 0f, 1f);
            float cap = sh.y + Mth.lerp(up, 0.3f, 0.0f) * full;
            if (targetModel.y < cap) targetModel = new Vector3f(targetModel.x, cap, targetModel.z);
        }
        Vector3f t = new Matrix4f(parent).invert().transformPosition(new Vector3f(targetModel));
        float want = t.distance(p);
        if (i >= 2) {   // wing-hands: never straighten the arm into a stick; a hand that can't reach hovers instead
            float len = reach(mp, mid, mid.rotateAngleX, e);
            // folds for near spots; on flat ground it never straightens into a stilt, but reaching down a drop it
            // stretches as far as the arm goes, straight if need be
            float down = Mth.clamp((targetModel.y - GROUND_Y) / 6f, 0f, 1f);
            want = Mth.clamp(want, 0.45f * len, Mth.lerp(down, 1.1f * len, 0.98f * (mp.length() + e.length())));
        }
        // 1) bend: pick the middle angle whose reach matches, staying close to the current bend
        float a0 = mid.rotateAngleX, best = a0, bestErr = Float.MAX_VALUE;
        for (int k = -44; k <= 44; k++) {
            float a = a0 + k * 0.05f;
            float err = Math.abs(reach(mp, mid, a, e) - want) + (i >= 2 ? 0.2f : 0.05f) * Math.abs(k * 0.05f);
            if (err < bestErr) { bestErr = err; best = a; }
        }
        mid.rotateAngleX = best;
        // 2) aim: shortest rotation of the whole limb from where it points now to the target
        Vector3f inMid = new Matrix3f().rotationZYX(mid.rotateAngleZ, mid.rotateAngleY, mid.rotateAngleX).transform(new Vector3f(e)).add(mp);
        Matrix3f r1 = new Matrix3f().rotationZYX(root.rotateAngleZ, root.rotateAngleY, root.rotateAngleX);
        Vector3f v = r1.transform(new Vector3f(inMid));
        Vector3f w = new Vector3f(t).sub(p);
        float reach = v.length();
        // 3) out of reach (a straight leg asked to go lower): the hip gives a little, hidden inside the body
        if (w.length() > reach + 0.05f && i < 2) {
            Vector3f extra = new Vector3f(w).normalize().mul(w.length() - reach);
            float drop = Mth.clamp(extra.y, 0f, 3.5f);           // the hip gives only a little (no dislocated legs)
            root.rotationPointY += drop; p.y += drop; w.y -= drop;
        }
        if (v.lengthSquared() < 1e-6f || w.lengthSquared() < 1e-6f) return;
        Matrix3f dr = new Matrix3f().rotation(new org.joml.Quaternionf().rotationTo(new Vector3f(v).normalize(), new Vector3f(w).normalize()));
        Matrix3f nr = dr.mul(r1);
        // keep the limb's roll about its own length as in the rest pose: the knee keeps pointing forward and the wing
        // membrane stays folded along the arm instead of fanning open and shut while it swings
        Vector3f a = new Vector3f(w).normalize();
        Vector3f want0 = new Matrix3f().rotationZYX(root.defaultRotationZ, root.defaultRotationY, root.defaultRotationX).transform(new Vector3f(1, 0, 0));
        Vector3f have = nr.transform(new Vector3f(1, 0, 0));
        want0.sub(new Vector3f(a).mul(a.dot(want0))); have.sub(new Vector3f(a).mul(a.dot(have)));
        if (want0.lengthSquared() > 1e-2f && have.lengthSquared() > 1e-2f) {
            want0.normalize(); have.normalize();
            float ang = (float) Math.atan2(new Vector3f(have).cross(want0).dot(a), have.dot(want0));
            nr = new Matrix3f().rotation(ang, a).mul(nr);
        }
        // R = Rz*Ry*Rx: y = asin(-r20), x = atan2(r21, r22), z = atan2(r10, r00)   (JOML mCR = column C, row R)
        float ry = (float) Math.asin(Mth.clamp(-nr.m02, -1f, 1f));
        float rxa = (float) Math.atan2(nr.m12, nr.m22);
        float rza = (float) Math.atan2(nr.m01, nr.m00);
        root.rotateAngleX = rxa; root.rotateAngleY = ry; root.rotateAngleZ = rza;
        if (i < 2) flatToes(m, i);
    }

    /** a hind foot stands on its sole: the toes keep their rest (flat) orientation whatever the shin does */
    static void flatToes(TabulaModel m, int i) {
        AdvancedModelBox mid = m.getCube(MID[i]);
        if (mid == null) return;
        Matrix3f midInv = new Matrix3f();
        world(mid, false).get3x3(midInv);
        midInv.invert();
        for (var child : mid.childModels) {
            if (!(child instanceof AdvancedModelBox c) || c.boxName == null || !c.boxName.startsWith("Toe")) continue;
            Matrix3f rest = new Matrix3f();
            world(c, true).get3x3(rest);
            rest = new Matrix3f().rotationX(TOE_PITCH[i]).mul(rest);    // tipped with the step / the slope
            Matrix3f nl = new Matrix3f(midInv).mul(rest);
            c.rotateAngleY = (float) Math.asin(Mth.clamp(-nl.m02, -1f, 1f));
            c.rotateAngleX = (float) Math.atan2(nl.m12, nl.m22);
            c.rotateAngleZ = (float) Math.atan2(nl.m01, nl.m00);
        }
    }

    static float reach(Vector3f mp, AdvancedModelBox mid, float ax, Vector3f e) {
        return new Matrix3f().rotationZYX(mid.rotateAngleZ, mid.rotateAngleY, ax).transform(new Vector3f(e)).add(mp).length();
    }

    /** model-space transform of a box (units), from its own pose or its default pose */
    static Matrix4f world(AdvancedModelBox b, boolean def) {
        List<AdvancedModelBox> chain = new ArrayList<>();
        for (AdvancedModelBox c = b; c != null; c = c.getParent()) chain.add(c);
        Matrix4f mtx = new Matrix4f();
        for (int k = chain.size() - 1; k >= 0; k--) {
            AdvancedModelBox c = chain.get(k);
            if (def) mtx.translate(c.defaultPositionX, c.defaultPositionY, c.defaultPositionZ)
                        .rotateZYX(c.defaultRotationZ, c.defaultRotationY, c.defaultRotationX);
            else mtx.translate(c.rotationPointX, c.rotationPointY, c.rotationPointZ)
                    .rotateZYX(c.rotateAngleZ, c.rotateAngleY, c.rotateAngleX);
        }
        return mtx;
    }
}
