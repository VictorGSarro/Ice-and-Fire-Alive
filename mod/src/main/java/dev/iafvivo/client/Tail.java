package dev.iafvivo.client;

import com.github.alexthe666.iceandfire.entity.EntityDragonBase;
import dev.iafvivo.Stride;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The tail as a physical chain in the world (BoD's AxialChain idea): seven points from the hips to the tip, each with
 * inertia and weight, kept at their lengths, held toward a straight line only a little (stiff at the root, loose at the
 * tip). Nothing is scripted: the hips' sway shakes the root and the wave runs down by itself; a turn leaves the tail
 * swinging out; it hangs, drags on the ground, slides along a wall, lies over a block - every point is pushed out of
 * whatever it touches. The chain is then read back as a bend per joint.
 */
final class Tail {
    private Tail() {}

    static final int N = Alive.TAIL.length;
    // pull toward the line of the piece before (bent by CURVE): even along the tail, so the whole of it moves and the
    // tip is not a loose whip; KEEP: how much of its swing each point keeps per tick (the tip settles sooner)
    static final float[] STIFF = {0.13f, 0.12f, 0.12f, 0.13f, 0.16f, 0.2f};       // soft through the middle, firmer at the tip
    static final float[] KEEP = {0.87f, 0.86f, 0.86f, 0.84f, 0.8f, 0.76f};
    static final float CALM = 0.6f;   // standing still: it loses most of its swing every tick and comes to rest
    // how far each joint may bend from its natural line (rad): it lies over a block, it never folds up around it
    static final float[] MAX_BEND = {0.45f, 0.45f, 0.45f, 0.42f, 0.4f, 0.38f};
    // its natural shape (rad, + = bends down): it already falls away from the hips, curves down through the middle,
    // then runs along the ground with the tip just lifted
    static final float[] CURVE = {0.08f, 0.08f, 0.05f, -0.05f, -0.08f, 0f};
    static final float DROP = 0.25f;        // it leaves the hips already falling (rad below level)
    static final float BASE_SWAY = 1.5f;    // the tail's root swings with the hips, a little more than they do

    static final class Chain {
        final double[][] p = new double[N + 1][3], o = new double[N + 1][3];
        final float[] yaw = new float[N], pitch = new float[N], yawO = new float[N], pitchO = new float[N];
        boolean init; int lashSide = 1;
    }

    /**
     * One tick. hipYaw: the hips' own sway (rad, + = turned right); bodyPitch (+ = nose down) and lift (blocks) as
     * drawn; lash: roaring or attacking, the tail is flung from side to side.
     */
    static void tick(EntityDragonBase d, Chain c, Gait.Rest r, float bpu, float bodyPitch, float lift, float hipYaw, boolean lash) {
        Level lvl = d.level();
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD + hipYaw;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), lx = fz, lz = -fx;          // hips' forward and left
        double F0 = r.tailF[0] * bpu;
        double rx = d.getX() + fx * F0, rz = d.getZ() + fz * F0;
        double ry = d.getY() + lift + r.tailH[0] * bpu - Math.sin(bodyPitch) * F0;
        // the line the tail leaves the hips on: turned with the hips' sway, following the body's tilt a little
        double base = DROP - 0.4 * bodyPitch, byaw = d.yBodyRot * Mth.DEG_TO_RAD + hipYaw * BASE_SWAY;
        double bfx = -Math.sin(byaw), bfz = Math.cos(byaw);
        double bx = -bfx * Math.cos(base), by = -Math.sin(base), bz = -bfz * Math.cos(base);
        double rad = Math.max(0.12, 1.6 * bpu);
        if (c.init && dist2(c.p[0], rx, ry, rz) > 9) c.init = false;                 // teleported: start again
        if (!c.init) {
            set(c.p[0], rx, ry, rz);
            double droop = base;
            for (int k = 0; k < N; k++) {
                double seg = len(r, k, bpu);
                droop += CURVE[k];
                set(c.p[k + 1], c.p[k][0] - fx * Math.cos(droop) * seg, c.p[k][1] - Math.sin(droop) * seg, c.p[k][2] - fz * Math.cos(droop) * seg);
            }
            for (int k = 0; k <= N; k++) System.arraycopy(c.p[k], 0, c.o[k], 0, 3);
            c.init = true;
        }
        // the root goes with the hips
        System.arraycopy(c.p[0], 0, c.o[0], 0, 3);
        set(c.p[0], rx, ry, rz);
        // inertia (a little damping) and weight
        double g = 0.25 * bpu;
        boolean calm = d.getDeltaMovement().horizontalDistance() < 0.01 && Math.abs(Mth.wrapDegrees(d.yBodyRot - d.yBodyRotO)) < 0.5f && !lash;
        for (int k = 1; k <= N; k++) {
            double[] p = c.p[k], o = c.o[k];
            double keep = KEEP[k - 1] * (calm ? CALM : 1f);
            double vx = (p[0] - o[0]) * keep, vy = (p[1] - o[1]) * keep, vz = (p[2] - o[2]) * keep;
            System.arraycopy(p, 0, o, 0, 3);
            p[0] += vx; p[1] += vy - g; p[2] += vz;
        }
        // roaring / attacking: flung from side to side, harder toward the tip
        if (lash && (d.level().getGameTime() % 9) == 0) {
            c.lashSide = -c.lashSide;
            for (int k = 2; k <= N; k++) {
                double kick = c.lashSide * 0.22 * len(r, k - 1, bpu) * k / N;
                c.p[k][0] += lx * kick; c.p[k][2] += lz * kick;
            }
        }
        // lengths, a soft pull toward the line of the piece before, and contact with the world
        for (int it = 0; it < 4; it++) {
            for (int k = 0; k < N; k++) {
                double seg = len(r, k, bpu);
                double[] a = c.p[k], b = c.p[k + 1];
                double dx, dy, dz;
                if (k == 0) { dx = bx; dy = by; dz = bz; }
                else {
                    double[] pr = c.p[k - 1];
                    dx = a[0] - pr[0]; dy = a[1] - pr[1]; dz = a[2] - pr[2];
                    double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (l < 1e-6) { dx = bx; dy = by; dz = bz; } else { dx /= l; dy /= l; dz /= l; }
                }
                // bent down (or up) by its natural curve
                double hz = Math.sqrt(dx * dx + dz * dz), el = Math.atan2(dy, hz) - CURVE[k];
                if (hz > 1e-6) { dx = dx / hz * Math.cos(el); dz = dz / hz * Math.cos(el); }
                dy = Math.sin(el);
                double s = STIFF[k];
                b[0] += (a[0] + dx * seg - b[0]) * s; b[1] += (a[1] + dy * seg - b[1]) * s; b[2] += (a[2] + dz * seg - b[2]) * s;
                double ex = b[0] - a[0], ey = b[1] - a[1], ez = b[2] - a[2], en = Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (en > 1e-6) {
                    ex /= en; ey /= en; ez /= en;
                    // never bent further than its joint allows: past the limit it is turned back onto the limit
                    double cos = Mth.clamp(ex * dx + ey * dy + ez * dz, -1, 1), ang = Math.acos(cos);
                    if (ang > MAX_BEND[k]) {
                        double t = MAX_BEND[k] / ang, sa = Math.sin(ang);
                        double w0 = Math.sin((1 - t) * ang) / sa, w1 = Math.sin(t * ang) / sa;
                        if (sa > 1e-4) { ex = dx * w0 + ex * w1; ey = dy * w0 + ey * w1; ez = dz * w0 + ez * w1; }
                        else { ex = dx; ey = dy; ez = dz; }
                    }
                    b[0] = a[0] + ex * seg; b[1] = a[1] + ey * seg; b[2] = a[2] + ez * seg;
                }
                if (pushOut(lvl, b, c.o[k + 1][1], rad)) {
                    // lying on something: it drags (friction takes most of its sliding)
                    double[] o = c.o[k + 1];
                    o[0] += (b[0] - o[0]) * 0.5; o[2] += (b[2] - o[2]) * 0.5;
                }
            }
        }
        // read the chain back as a bend per joint (yaw + = left, pitch + = up), relative to the rest pose
        double prevYaw = 0, prevDelta = -bodyPitch;
        for (int k = 0; k < N; k++) {
            c.yawO[k] = c.yaw[k]; c.pitchO[k] = c.pitch[k];
            double dx = c.p[k + 1][0] - c.p[k][0], dy = c.p[k + 1][1] - c.p[k][1], dz = c.p[k + 1][2] - c.p[k][2];
            double back = -(dx * fx + dz * fz), left = dx * lx + dz * lz, flat = Math.sqrt(back * back + left * left);
            double wYaw = Math.atan2(left, back);
            double droop = Math.atan2(-dy, flat);
            double delta = droop - r.tailDroop[k];
            c.yaw[k] = (float) Mth.clamp(wYaw - prevYaw, -0.9, 0.9);
            c.pitch[k] = (float) Mth.clamp(-(delta - prevDelta), -0.9, 0.9);
            prevYaw = wYaw; prevDelta = delta;
        }
    }

    static double len(Gait.Rest r, int k, float bpu) { return Math.max(0.15, r.tailSeg[k] * bpu); }
    static void set(double[] p, double x, double y, double z) { p[0] = x; p[1] = y; p[2] = z; }
    static double dist2(double[] p, double x, double y, double z) {
        double a = p[0] - x, b = p[1] - y, c = p[2] - z; return a * a + b * b + c * c;
    }

    /**
     * Push a point of the given radius out of any solid block it is in; true if it was pushed up (it rests on top).
     * A point that came down onto a block, or ran into a single step, lies on top of it; one that ran into a wall
     * (more blocks stacked on it) is pushed back out of its side and never climbs it.
     */
    static boolean pushOut(Level lvl, double[] p, double prevY, double rad) {
        boolean onTop = false;
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        for (int ix = Mth.floor(p[0] - rad); ix <= Mth.floor(p[0] + rad); ix++)
            for (int iy = Mth.floor(p[1] - rad); iy <= Mth.floor(p[1] + rad); iy++)
                for (int iz = Mth.floor(p[2] - rad); iz <= Mth.floor(p[2] + rad); iz++) {
                    bp.set(ix, iy, iz);
                    BlockState st = lvl.getBlockState(bp);
                    if (!Stride.footing(lvl, bp, st)) continue;
                    for (AABB box : st.getCollisionShape(lvl, bp).toAabbs()) {
                        AABB b = box.move(ix, iy, iz).inflate(rad);
                        if (!b.contains(p[0], p[1], p[2])) continue;
                        double up = b.maxY - p[1], down = p[1] - b.minY, west = p[0] - b.minX, east = b.maxX - p[0],
                               north = p[2] - b.minZ, south = b.maxZ - p[2];
                        double side = Math.min(Math.min(west, east), Math.min(north, south));
                        // anything it can lie over (top no more than about a block above it) it lies over; only a
                        // real wall pushes it aside
                        bp.set(ix, iy + 1, iz);
                        boolean wall = Stride.footing(lvl, bp, lvl.getBlockState(bp));   // more blocks on top: a wall, not a step
                        bp.set(ix, iy, iz);
                        boolean fromAbove = prevY >= b.maxY - rad * 0.5;
                        if (fromAbove || (!wall && (up <= 1.1 + rad || up <= side))) { p[1] = b.maxY; onTop = true; }
                        else if (side <= down) {
                            if (side == west) p[0] = b.minX; else if (side == east) p[0] = b.maxX;
                            else if (side == north) p[2] = b.minZ; else p[2] = b.maxZ;
                        } else p[1] = b.minY;
                    }
                }
        return onTop;
    }
}
