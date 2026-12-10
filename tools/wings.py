"""Rework the dragon wings (all poses of the 3 dragon types + their textures).
Open  : bat/wyvern silhouette - first finger almost in line with the forearm (straight leading edge, wrist claw as the
        thumb bump), fingers fanned 28 deg apart, a scalloped trailing edge between finger tips.
Folded: fingers packed along the forearm (4 deg apart), membranes stacked flat on top of each other.
Every pose is remapped by how open it was (0 = ground pose, 1 = flying pose), so flapping animations keep their motion.
Membranes are put in separate layers (0.2 units apart) so overlapping ones never z-fight.
usage: python3 -I wings.py IN.jar OUT.jar"""
import sys, io, re, json, math, zipfile
import numpy as np
from PIL import Image
from scipy import ndimage

IN, OUT = sys.argv[1:3]
TYPES = ['firedragon', 'icedragon', 'lightningdragon']
OPEN = {1: 12, 2: 42, 3: 72, 4: 102, 5: 102}   # membrane 5 leaves from finger 4 itself
WIDEN = 1.2   # IaF Vivo draws membranes 1-5 this much wider when the wing is fully open      # finger k (.1 segment) / membrane5 X rotation, wing open
import os
FOLD = {int(k): v for k, v in json.loads(os.environ.get('FOLD', '{"1":166,"2":170,"3":174,"4":178,"5":176}')).items()}  # wing folded
LAYER = {1: 0.4, 2: 0.2, 3: 0.0, 4: -0.2, 5: -0.4}  # membrane plane, units along the wing's x (mirrored on the left)
SPREAD = 28.0

zi = zipfile.ZipFile(IN)

def load_tbl(b):
    z = zipfile.ZipFile(io.BytesIO(b)); return {n: z.read(n) for n in z.namelist()}
def save_tbl(files):
    o = io.BytesIO()
    with zipfile.ZipFile(o, 'w', zipfile.ZIP_DEFLATED) as z:
        for n, d in files.items(): z.writestr(n, d)
    return o.getvalue()
def index(m):
    D = {}
    def w(cs):
        for c in cs: D[c['name']] = c; w(c.get('children', []))
    w(m['cubes']); return D

def ref(t, pose):
    return index(json.loads(load_tbl(zi.read(f'assets/iceandfire/models/tabula/{t}/{t}_{pose}.tbl'))['model.json']))
REF = {t: (ref(t, 'ground'), ref(t, 'flying')) for t in TYPES}

def fname(side, k): return f'finger{side}{k}.1'

def rework(t, m):
    g, f = REF[t]; C = index(m); n = 0
    for side, sgn in (('R', 1), ('L', -1)):
        ts = {}
        for k in (1, 2, 3, 4):
            c = C.get(fname(side, k))
            if c is None: continue
            a0, a1 = g[fname(side, k)]['rotation'][0], f[fname(side, k)]['rotation'][0]
            tk = (c['rotation'][0] - a0) / (a1 - a0) if abs(a1 - a0) > 1e-6 else 0.0
            tk = max(-0.15, min(1.15, tk)); ts[k] = tk
            c['rotation'][0] = FOLD[k] + tk * (OPEN[k] - FOLD[k]); n += 1
        for k in (1, 2, 3, 4, 5):
            mc = C.get(f'membrane{side}{k}')
            if mc is None: continue
            if k < 5:
                tk = ts.get(k, 0.0)
                mc['rotation'][0] = 0.0
                parent_x = C[fname(side, k)]['position'][0]
            else:
                tk = ts.get(4, 0.0)
                mc['rotation'][0] = FOLD[5] + tk * (OPEN[5] - FOLD[5])
                parent_x = 0.0
            mc['rotation'][1] = 0.0   # folded width is handled in IaF Vivo (membranes shrink like an accordion)
            mc['position'][0] = sgn * LAYER[k] - parent_x - mc['offset'][0]
            n += 1
    return n

# ---------------- textures: membranes cut exactly between the real finger tips of the open wing
from PIL import ImageDraw

def rot(a, y, z):
    a = math.radians(a); return (y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a))

def finger_line(g, side, k):
    """base, knuckle, tip of finger k in the hand (armR2) frame, (y, z), wing open"""
    f1, f2 = g[fname(side, k)], (g.get(f'finger{side}{k}.2') or g[f'finger{side}.2'])
    a = OPEN[k]; P = (f1['position'][1], f1['position'][2])
    ky, kz = rot(a, f2['position'][1], f2['position'][2])
    K = (P[0] + ky, P[1] + kz)
    L2 = f2['offset'][1] + f2['dimensions'][1]
    ty, tz = rot(a + f2['rotation'][0], L2, 0)
    return P, K, (K[0] + ty, K[1] + tz)

def to_membrane(g, side, k, pt):
    """hand-frame point -> (u, v) on membrane k's face: u = across (from its finger), v = along (from its root)"""
    m = g[f'membrane{side}{k}']
    if k < 5:
        f1 = g[fname(side, k)]; base, a = (f1['position'][1], f1['position'][2]), OPEN[k]
        y, z = pt[0] - base[0], pt[1] - base[1]
        ly, lz = rot(-a, y, z)
        ly -= m['position'][1]; lz -= m['position'][2]
    else:
        y, z = pt[0] - m['position'][1], pt[1] - m['position'][2]
        ly, lz = rot(-OPEN[5], y, z)
    return lz - m['offset'][2], ly - m['offset'][1]

def bezier(p0, p2, depth, n=24):
    mx, my = (p0[0] + p2[0]) / 2, (p0[1] + p2[1]) / 2
    dx, dy = p2[0] - p0[0], p2[1] - p0[1]; L = math.hypot(dx, dy) or 1
    nx, ny = -dy / L, dx / L
    if nx * (0 - mx) + ny * (0 - my) < 0: nx, ny = -nx, -ny     # bow toward the root (concave edge)
    c = (mx + nx * depth * L, my + ny * depth * L)
    return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * c[0] + t * t * p2[0],
             (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * c[1] + t * t * p2[1]) for t in [i / n for i in range(n + 1)]]

SHAPES = {}
def shape(t, side, k):
    key = (t, side, k)
    if key in SHAPES: return SHAPES[key]
    g = REF[t][0]
    if k == 4:
        poly = []                                   # membrane 4 is hidden: membrane 5 joins finger 4 to the arm
    elif k < 4:
        P, K, T = finger_line(g, side, k)
        P2, K2, T2 = finger_line(g, side, k + 1)
        poly = [to_membrane(g, side, k, q) for q in (P, K, T)]
        poly += bezier(poly[-1], to_membrane(g, side, k, T2), 0.22)[1:]
        poly += [to_membrane(g, side, k, K2), to_membrane(g, side, k, P2)]
    else:
        # membrane 5: only the triangle between finger 4 and the forearm (nothing past the arm line);
        # trailing edge from finger 4's tip down to the elbow, where the armpit membrane carries on to the body
        m5 = g[f'membrane{side}5']
        P4, K4, T4 = finger_line(g, side, 4)
        base = (m5['position'][1], m5['position'][2])
        elbow = (0.0, 0.0)
        poly = [to_membrane(g, side, 5, q) for q in (base, K4, T4)]
        poly += bezier(poly[-1], to_membrane(g, side, 5, elbow), 0.18)[1:]
    SHAPES[key] = poly; return poly

def outline(W, H, S, poly):
    im = Image.new('L', (W, H), 0)
    if len(poly) < 3: return np.array(im) >= 128
    ImageDraw.Draw(im).polygon([(W - u / WIDEN * S, v * S) for u, v in poly], fill=255)
    return np.array(im) >= 128

def membranes(t):
    g = REF[t][0]; out = []
    for side in 'RL':
        for k in (1, 2, 3, 4, 5):
            c = g.get(f'membrane{side}{k}')
            if c: out.append((side, k, c))
    return out

def fix_texture(t, data):
    img = np.array(Image.open(io.BytesIO(data)).convert('RGBA'))
    tw = json.loads(load_tbl(zi.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))['model.json'])['textureWidth']
    S = img.shape[1] / tw
    for side, k, c in membranes(t):
        u0, v0 = c['txOffset']; dx, dy, dz = c['dimensions']
        ys, xs = slice(int((v0 + dz) * S), int((v0 + dz + dy) * S)), slice(int(u0 * S), int((u0 + dz) * S))
        reg = img[ys, xs]
        if reg.size == 0: continue
        mask = outline(reg.shape[1], reg.shape[0], S, shape(t, side, k))
        have = reg[..., 3] >= 128
        if not have.any(): continue
        _, (iy, ix) = ndimage.distance_transform_edt(~have, return_indices=True)
        fill = reg[iy, ix]
        reg[...] = np.where(mask[..., None], np.where(have[..., None], reg, fill), 0)
        reg[..., 3] = np.where(mask, 255, 0)
        img[ys, xs] = reg
    # armpit membrane (on the upper arm): solid, with a rounded outer corner that continues the trailing edge into the body
    for side in 'RL':
        c = REF[t][0].get(f'membrane{side}6')
        if not c: continue
        u0, v0 = c['txOffset']; dx, dy, dz = c['dimensions']
        ys, xs = slice(int((v0 + dz) * S), int((v0 + dz + dy) * S)), slice(int(u0 * S), int((u0 + dz) * S))
        reg = img[ys, xs]; H, W = reg.shape[:2]
        if reg.size == 0: continue
        yy, xx = np.mgrid[0:H, 0:W] + 0.5
        cut = ((1 - xx / W) ** 2 + (1 - yy / H) ** 2) > 0.85 ** 2
        reg[..., 3] = np.where(cut, 0, np.where(reg[..., 3] > 0, 255, reg[..., 3])); img[ys, xs] = reg
    o = io.BytesIO(); Image.fromarray(img).save(o, 'PNG', optimize=True); return o.getvalue()

skip = re.compile(r'(armor_|_eyes|male_|better_|empty)')
nm = nt = 0
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as zo:
    for info in zi.infolist():
        data = zi.read(info.filename)
        mt = re.match(r'assets/iceandfire/models/tabula/(firedragon|icedragon|lightningdragon)/[^/]+\.tbl$', info.filename)
        mx = re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/([^/]+\.png)$', info.filename)
        if mt:
            files = load_tbl(data); m = json.loads(files['model.json'])
            if rework(mt.group(1), m):
                files['model.json'] = json.dumps(m).encode(); data = save_tbl(files); nm += 1
        elif mx and not skip.search(mx.group(2)):
            data = fix_texture(mx.group(1), data); nt += 1
        z2 = zipfile.ZipInfo(info.filename, date_time=info.date_time); z2.compress_type = zipfile.ZIP_DEFLATED
        zo.writestr(z2, data)
print('poses:', nm, 'texturas:', nt)
