"""Draw the dragon model in a pose (iafvivo-anim-1 deltas) from the side, front and top, like the editor does."""
import json, math, sys
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.patches import Polygon

M = json.load(open('/home/user/repo/editor/model.json'))
CUBES = M['cubes']
D = math.pi / 180

def rx(a): c, s = math.cos(a), math.sin(a); return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
def ry(a): c, s = math.cos(a), math.sin(a); return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
def rz(a): c, s = math.cos(a), math.sin(a); return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])

def world(bones, lift):
    W = {}
    for c in CUBES:
        d = bones.get(c['n'], [0, 0, 0])
        r = [(c['rot'][i] + d[i]) * D for i in range(3)]
        R = rz(r[2]) @ ry(r[1]) @ rx(r[0])
        T = np.eye(4); T[:3, :3] = R; T[:3, 3] = c['pos']
        if c['n'] == 'BodyUpper': T[1, 3] -= lift
        W[c['n']] = (W[c['p']] @ T) if c['p'] else T
    return W

def boxes(bones, lift):
    """each cube's 8 corners in view space (x, up, z)"""
    W = world(bones, lift); out = []
    for c in CUBES:
        o, dm = c['off'], c['dim']
        if dm[0] * dm[1] + dm[1] * dm[2] + dm[0] * dm[2] == 0: continue
        pts = np.array([[o[0] + dm[0] * i, o[1] + dm[1] * j, o[2] + dm[2] * k, 1] for i in (0, 1) for j in (0, 1) for k in (0, 1)])
        w = (W[c['n']] @ pts.T).T[:, :3]
        v = np.stack([-w[:, 0], 24.016 - w[:, 1], w[:, 2]], 1)
        out.append((c['n'], v))
    return out

FACES = [(0, 1, 3, 2), (4, 5, 7, 6), (0, 1, 5, 4), (2, 3, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5)]
def color(n):
    if n.startswith('membrane'): return '#c9574a'
    if n.startswith(('Tail', 'Club', 'spk', 'spike', 'TailTip')): return '#8a2f28'
    if n.startswith(('Thigh', 'Leg', 'Toe')): return '#6b2621'
    if n.startswith(('arm', 'finger', 'Claw')): return '#5b1f1b'
    if n.startswith(('Neck', 'Head', 'Jaw', 'Horn', 'Teeth')): return '#a53a30'
    return '#b04236'

VIEWS = {'side': (2, 1, 0, -1), 'front': (0, 1, 2, 1), 'top': (0, 2, 1, -1)}   # (h axis, v axis, depth axis, depth sign)
def draw(ax, bones, lift, view, title=''):
    h, v, dp, sg = VIEWS[view]
    polys = []
    for n, b in boxes(bones, lift):
        for f in FACES:
            p = b[list(f)]
            polys.append((sg * p[:, dp].mean(), p[:, [h, v]], color(n)))
    polys.sort(key=lambda x: x[0])
    for _, p, c in polys:
        ax.add_patch(Polygon(p * ([-1, 1] if view == 'side' else [1, 1]), closed=True, fc=c, ec='#2a0d0b', lw=0.15))
    if view != 'top': ax.axhline(0, color='#3a4250', lw=0.8)
    ax.set_aspect('equal'); ax.autoscale_view(); ax.set_xticks([]); ax.set_yticks([])
    ax.set_title(title, fontsize=7)
    allp = np.concatenate([p for _, p, _ in polys]) * ([-1, 1] if view == 'side' else [1, 1])
    lo, hi = allp.min(0), allp.max(0); cx, cy = (lo + hi) / 2; r = max(hi[0] - lo[0], (hi[1] - lo[1]) * 1.6) / 2 + 3
    ax.set_xlim(cx - r, cx + r); ax.set_ylim(min(lo[1], 0) - 2, min(lo[1], 0) - 2 + r * 2 / 1.6)

def lowest(bones, lift):
    return min(b[:, 1].min() for _, b in boxes(bones, lift))

def sheet(frames, path, views=('side', 'front'), cols=6, labels=None):
    rows = math.ceil(len(frames) / cols) * len(views)
    fig, axs = plt.subplots(rows, cols, figsize=(cols * 3.6, rows * 2.4), squeeze=False)
    for a in axs.flat: a.axis('off')
    for i, (bo, lf) in enumerate(frames):
        r0 = (i // cols) * len(views)
        for j, vw in enumerate(views):
            a = axs[r0 + j][i % cols]; a.axis('on')
            draw(a, bo, lf, vw, (labels[i] if labels else str(i)) + ' ' + vw + ' y%.1f' % lowest(bo, lf))
    fig.tight_layout(pad=0.2); fig.savefig(path, dpi=80); plt.close(fig)

if __name__ == '__main__':
    f = json.load(open(sys.argv[1])); n = int(sys.argv[3]) if len(sys.argv) > 3 else 12
    fr = f['frames']; idx = [round(i * (len(fr) - 1) / max(1, n - 1)) for i in range(n)]
    sheet([(fr[i]['bones'], fr[i].get('lift', 0)) for i in idx], sys.argv[2], labels=['%.2fs' % fr[i]['time'] for i in idx])
