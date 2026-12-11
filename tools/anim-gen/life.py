"""Building blocks for lifelike clips: key curves, limbs that plant and step (IK), springs for follow-through."""
import json, math, copy, numpy as np, render, kin

CUBE = {c['n']: c for c in render.CUBES}
D = math.pi / 180
A = '/home/user/repo/mod/src/main/resources/assets/iafvivo/anims/'
OUT = '/home/user/repo/anim/para-aprovar/'

def clipframe(n, i):
    f = json.load(open(A + n + '.json'))['frames'][i]; return copy.deepcopy(f['bones']), f.get('lift', 0.0)

# ---------------------------------------------------------------- curves
def ss(x): x = min(1, max(0, x)); return x * x * (3 - 2 * x)
def ease(x, over=0.0):
    """0 -> 1, with an overshoot that settles (over > 0)"""
    x = min(1, max(0, x))
    if over <= 0: return ss(x)
    c3 = over + 1; return 1 + c3 * (x - 1) ** 3 + over * (x - 1) ** 2
def K(keys):
    """scalar key curve: [(t, v), ...] with smooth (Catmull-Rom) in-betweens, flat outside"""
    keys = sorted(keys)
    def f(t):
        if t <= keys[0][0]: return keys[0][1]
        if t >= keys[-1][0]: return keys[-1][1]
        for i in range(len(keys) - 1):
            if keys[i][0] <= t <= keys[i + 1][0]:
                t0, v0 = keys[i]; t1, v1 = keys[i + 1]
                vp = keys[i - 1][1] if i > 0 else v0; vn = keys[i + 2][1] if i + 2 < len(keys) else v1
                s = (t - t0) / max(1e-6, t1 - t0)
                m0 = (v1 - vp) * 0.5 if i > 0 else 0.0; m1 = (vn - v0) * 0.5 if i + 2 < len(keys) else 0.0
                h00 = 2 * s ** 3 - 3 * s ** 2 + 1; h10 = s ** 3 - 2 * s ** 2 + s; h01 = -2 * s ** 3 + 3 * s ** 2; h11 = s ** 3 - s ** 2
                return h00 * v0 + h10 * m0 + h01 * v1 + h11 * m1
    return f

def mixpose(a, b, e):
    """e: dict bone -> weight (or a number); a, b: (bones, lift)"""
    (pa, la), (pb, lb) = a, b; out = {}
    for n in set(pa) | set(pb):
        w = e(n) if callable(e) else e
        va = pa.get(n, [0, 0, 0]); vb = pb.get(n, [0, 0, 0])
        out[n] = [va[i] + (vb[i] - va[i]) * w for i in range(3)]
    w = e('lift') if callable(e) else e
    return out, la + (lb - la) * w

def add(b, n, v):
    o = b.get(n, [0, 0, 0]); b[n] = [o[0] + v[0], o[1] + v[1], o[2] + v[2]]

# ---------------------------------------------------------------- fast FK of one chain
def rot(r):
    return render.rz(r[2] * D) @ render.ry(r[1] * D) @ render.rx(r[0] * D)
def chainM(bones, lift, path):
    M = np.eye(4)
    for n in path:
        c = CUBE[n]; d = bones.get(n, [0, 0, 0])
        T = np.eye(4); T[:3, :3] = rot([c['rot'][i] + d[i] for i in range(3)]); T[:3, 3] = c['pos']
        if n == 'BodyUpper': T[1, 3] -= lift
        M = M @ T
    return M
def tov(w): return np.array([-w[0], 24.016 - w[1], w[2]])
LIMBS = {
    'footR': (['BodyUpper', 'BodyLower', 'ThighR', 'LegR'], [0, 6.5, 1.0], [('ThighR', 0), ('ThighR', 1), ('ThighR', 2), ('LegR', 0)]),
    'footL': (['BodyUpper', 'BodyLower', 'ThighL', 'LegL'], [0, 6.5, 1.0], [('ThighL', 0), ('ThighL', 1), ('ThighL', 2), ('LegL', 0)]),
    'handR': (['BodyUpper', 'armR1', 'armR2'], CUBE['ClawR']['pos'], [('armR1', 0), ('armR1', 1), ('armR1', 2), ('armR2', 2)]),
    'handL': (['BodyUpper', 'armL1', 'armL2'], CUBE['ClawL']['pos'], [('armL1', 0), ('armL1', 1), ('armL1', 2), ('armL2', 2)]),
}
def endpos(bones, lift, limb):
    path, loc, _ = LIMBS[limb]
    return tov(chainM(bones, lift, path) @ np.array(list(loc) + [1.0]))

def ik(bones, lift, limb, target, reg=0.0006):
    """turns the limb's joints so its end reaches target (view space), staying near the pose it had"""
    path, loc, vars = LIMBS[limb]
    b = bones; ref = {n: list(b.get(n, [0, 0, 0])) for n, _ in vars}
    def cost(bb):
        e = tov(chainM(bb, lift, path) @ np.array(list(loc) + [1.0]))
        return float(((e - target) ** 2).sum()) + reg * sum((bb.get(n, [0, 0, 0])[a] - ref[n][a]) ** 2 for n, a in vars)
    cur = cost(b); step = 8.0
    while step > 0.05:
        moved = False
        for n, a in vars:
            for sg in (1, -1):
                tb = dict(b); v = list(tb.get(n, [0, 0, 0])); v[a] += sg * step; tb[n] = v
                c = cost(tb)
                if c < cur - 1e-9: cur = c; b = tb; moved = True; break
        if not moved: step *= 0.5
    return b

def step(p0, p1, t0, t1, h):
    """a foot (hand) put down at p0 until t0, lifted in an arc of height h, put down at p1 by t1"""
    p0 = np.array(p0); p1 = np.array(p1)
    def f(t):
        s = (t - t0) / max(1e-6, t1 - t0)
        if s <= 0: return p0
        if s >= 1: return p1
        e = ss(s); p = p0 + (p1 - p0) * e
        p = p.copy(); p[1] += h * math.sin(math.pi * min(1, s * 1.15))   # up early, a firm set-down
        return p
    return f

# ---------------------------------------------------------------- follow-through
def springs(frames, chains, dt):
    """each chain's bones lag the driven motion (the farther out, the more), and swing past it a little"""
    for ch, k0, z in chains:
        for i, n in enumerate(ch):
            k = k0 / (1 + 0.45 * i); zeta = z
            x = None; v = [0, 0, 0]
            for fr in frames:
                tgt = fr[0].get(n, [0, 0, 0])
                if x is None: x = list(tgt); fr[0][n] = list(x); continue
                for a in range(3):
                    acc = k * k * (tgt[a] - x[a]) - 2 * zeta * k * v[a]
                    v[a] += acc * dt; x[a] += v[a] * dt
                fr[0][n] = list(x)
    return frames

def write(name, length, frames, dt, note):
    fr = [{'time': round(i * dt, 3), 'bones': {k: [round(x, 2) for x in v] for k, v in b.items() if any(abs(x) > 0.01 for x in v)}, 'lift': round(l, 2)}
          for i, (b, l) in enumerate(frames)]
    js = {'format': 'iafvivo-anim-1', 'name': name, 'loop': False, 'smooth': True, 'length': length,
          'note': 'graus, mudanca sobre a pose de descanso. ' + note, 'frames': fr}
    json.dump(js, open(OUT + name + '.json', 'w'), indent=1)
    return js
