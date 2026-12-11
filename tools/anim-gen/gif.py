import json, sys, math, numpy as np, render
import matplotlib; matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.patches import Polygon
from matplotlib.animation import FuncAnimation, PillowWriter
def proj(v, yaw=-40, pitch=14):
    a = math.radians(yaw); b = math.radians(pitch)
    R1 = np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
    R2 = np.array([[1, 0, 0], [0, math.cos(b), -math.sin(b)], [0, math.sin(b), math.cos(b)]])
    return v @ (R2 @ R1).T
def frame_polys(bones, lift):
    out = []
    for n, b in render.boxes(bones, lift):
        p = proj(b)
        for f in render.FACES:
            q = p[list(f)]; out.append((q[:, 2].mean(), q[:, :2], render.color(n)))
    out.sort(key=lambda x: -x[0])
    return out
def ground_poly():
    g = np.array([[x, 0, z] for x, z in ((-60, -60), (60, -60), (60, 70), (-60, 70))], float)
    return proj(g)[:, :2]
def make(path, out, fps=15, name=None):
    f = json.load(open(path)); fr = f['frames']
    L = f['length']; dt = 1 / fps; times = [i * dt for i in range(int(L / dt) + 1)]
    # frames are dense already: nearest
    def at(t):
        i = min(range(len(fr)), key=lambda k: abs(fr[k]['time'] - t)); return fr[i]['bones'], fr[i].get('lift', 0)
    allp = np.concatenate([np.concatenate([p for _, p, _ in frame_polys(*at(t))]) for t in times[::5]])
    lo, hi = allp.min(0) - 4, allp.max(0) + 4
    fig = plt.figure(figsize=(5.2, 5.2 * (hi[1] - lo[1]) / (hi[0] - lo[0]) + 0.3), dpi=80)
    ax = fig.add_axes([0, 0, 1, 1]); ax.set_xlim(lo[0], hi[0]); ax.set_ylim(lo[1], hi[1]); ax.axis('off'); ax.set_aspect('equal')
    fig.patch.set_facecolor('#1b1e24')
    title = ax.text(lo[0] + 2, hi[1] - 3, '', color='#ddd', fontsize=9, va='top')
    patches = []
    def draw(k):
        for p in patches: p.remove()
        patches.clear()
        g = Polygon(ground_poly(), closed=True, fc='#2a303a', ec='#3a4250', lw=0.5); ax.add_patch(g); patches.append(g)
        for _, q, c in frame_polys(*at(times[k])):
            pp = Polygon(q, closed=True, fc=c, ec='#2a0d0b', lw=0.2); ax.add_patch(pp); patches.append(pp)
        title.set_text('%s  %.2f s' % (name or f['name'], times[k]))
        return patches
    anim = FuncAnimation(fig, draw, frames=len(times), blit=False)
    anim.save(out, writer=PillowWriter(fps=fps)); plt.close(fig)
if __name__ == '__main__':
    make(sys.argv[1], sys.argv[2])
