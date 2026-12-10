"""Reshape Ice and Fire dragons (proportions only, same rig)."""
import copy, math, re
import numpy as np

# name regex -> per-axis length factors (x,y,z). Offsets and child pivots along that axis scale too.
# wings: per-axis factors (offset and child pivots along that axis scale too)
SCALE = [
    (r'^finger[RL]\d?\.\d$',     (1, 1.35, 1)),
    (r'^membrane[RL][1-5]$',     (1, 1.35, 1.3)),
    (r'^membrane[RL]6$',         (1, 1.0, 1.5)),
]
# body: absolute sizes taken from the user's montage (x=width, y=height, z=length)
#   'scale'  -> length; offset and child pivots along the axis scale with it
#   'center' -> thickness grows to both sides, children stay
#   'down'   -> grows downward only (offset kept), children stay
TARGET = {
    'BodyUpper': {'x': (7, 'center'), 'y': (9, 'down'), 'z': (10, 'scale')},
    'BodyLower': {'y': (7, 'down'), 'z': (8, 'scale')},
    'Tail1':     {'x': (5, 'center'), 'y': (6, 'center'), 'z': (8, 'scale')},
    'Tail2':     {'x': (4, 'center'), 'y': (5, 'center')},
    'Tail3':     {'y': (4, 'center'), 'z': (8, 'scale')},
    'Tail4':     {'x': (3, 'center'), 'y': (3, 'center')},
    'Tail5':     {},
    'Club':      {},
    'Neck1':     {'z': (5, 'scale')},
    'Neck2':     {'z': (6, 'scale')},
    'Neck3':     {'z': (5, 'scale')},
}
# extra cubes: mirrored copies of the club spikes on the underside of the tail tip
MIRROR_SPIKES = {'Club': 'spike', 'Tail5': 'spike'}   # every child whose name starts with this prefix
GROW = {}
OVERRIDE = {}

def factors(name):
    for pat, f in SCALE:
        if re.match(pat, name): return f
    return None

def plan(ground):
    out = {}
    def w(cs):
        for c in cs:
            n = c['name']; f = factors(n); d = c['dimensions']
            if f or n in TARGET:
                nd = list(d); k = [1.0, 1.0, 1.0]; off = list(c['offset'])
                if f:
                    nd = [int(round(d[i]*f[i])) if d[i] else 0 for i in range(3)]
                    k = [nd[i]/d[i] if d[i] else 1.0 for i in range(3)]
                    off = [c['offset'][i]*k[i] for i in range(3)]
                for ax, (val, mode) in TARGET.get(n, {}).items():
                    i = 'xyz'.index(ax)
                    if mode == 'scale':
                        k[i] = val/d[i]; off[i] = c['offset'][i]*k[i]
                    elif mode == 'center':
                        off[i] = c['offset'][i] - (val-d[i])/2
                    nd[i] = val
                out[n] = (nd, k, off)
            w(c.get('children', []))
    w(ground['cubes'])
    return out

def apply(model, P, newtx=None):
    m = copy.deepcopy(model)
    def w(cs):
        for c in cs:
            if c['name'] in P:
                nd, k, off = P[c['name']]
                c['dimensions'] = list(nd)
                c['offset'] = list(off)
                for ch in c.get('children', []):
                    ch['position'] = [ch['position'][i]*k[i] for i in range(3)]
                if newtx and c['name'] in newtx: c['txOffset'] = list(newtx[c['name']])
            w(c.get('children', []))
    w(m['cubes'])
    return m

def ground_fix(g_orig, p_orig, g_new, p_new):
    """raise BodyUpper in poses where the new proportions push the feet into the ground"""
    import tbl
    def low(mm, pp):
        bx = tbl.boxes(mm, pp)
        return max(b[:, 1].max() for n, b in bx if n.startswith(('Toe', 'Claw')))
    a = low(g_orig, p_orig)
    if not (23.0 < a < 27.0): return p_new, 0.0          # pose not standing on the ground
    d = low(g_new, p_new) - a
    if d <= 0.2: return p_new, 0.0
    p_new['cubes'][0]['position'][1] -= d
    return p_new, d


def add_mirror_spikes(model, ground_planned):
    """copy listed spikes to the underside of their parent (mirror across the parent's vertical center)"""
    import copy as _c
    m = model
    def find(cs, name):
        for c in cs:
            if c['name'] == name: return c
            r = find(c.get('children', []), name)
            if r: return r
    for parent, prefix in MIRROR_SPIKES.items():
        par = find(m['cubes'], parent); gpar = find(ground_planned['cubes'], parent)
        if not par or not gpar: continue
        cy = gpar['offset'][1] + gpar['dimensions'][1]/2.0
        spikes = [c['name'] for c in gpar.get('children', []) if c['name'].startswith(prefix) and not c['name'].endswith('b')]
        for sn in spikes:
            if find(m['cubes'], sn+'b'): continue
            gsp = find(gpar.get('children', []), sn)
            if not gsp: continue
            n = _c.deepcopy(gsp); n['name'] = sn+'b'; n['identifier'] = (gsp.get('identifier','x')[:17]+'mir')
            n['position'] = [gsp['position'][0], 2*cy - gsp['position'][1], gsp['position'][2]]
            n['rotation'] = [-gsp['rotation'][0], gsp['rotation'][1], gsp['rotation'][2]]
            n['children'] = []
            par['children'].append(n)
    return m

# ---- pose edits -------------------------------------------------------------
NECK_POSES = ('ground', 'walk1', 'walk2', 'walk3', 'walk4')
# world pitch (degrees, + = nose down) wanted for each segment's long axis, from the user's montage
NECK_TARGET = [('Neck1', 0.0), ('Neck2', -16.0), ('Neck3', 0.0), ('HeadFront', 12.0)]
WING_POSES = ('ground', 'walk1', 'walk2', 'walk3', 'walk4')
WING_FINGER_DELTA = 30.0

def _frames(model, pose):
    import numpy as _np, math as _m
    from tbl import rotm
    pc = {}
    def idx(cs):
        for c in cs: pc[c['name']] = c; idx(c.get('children', []))
    idx(pose['cubes'])
    out = {}
    def w(cs, M):
        for c in cs:
            s = pc.get(c['name'], c)
            M2 = M @ rotm(*_np.radians(s['rotation']))
            out[c['name']] = M2
            w(c.get('children', []), M2)
    w(model['cubes'], _np.eye(3))
    return out

def _pitch(M):
    import math as _m
    f = M @ [0, 0, -1]                     # forward (head side is -z)
    return _m.degrees(_m.atan2(f[1], -f[2] if abs(f[2]) > 1e-9 else 1e-9))  # + = pointing down (y is down)

def curve_neck(model, pose):
    import copy as _c
    p = _c.deepcopy(pose)
    def find(cs, n):
        for c in cs:
            if c['name'] == n: return c
            r = find(c.get('children', []), n)
            if r: return r
    for name, target in NECK_TARGET:
        F = _frames(model, p)
        cur = _pitch(F[name])
        cube = find(p['cubes'], name)
        if name == 'HeadFront': cube = find(p['cubes'], 'Head')   # rotate the whole head, not just the snout
        cube['rotation'][0] += (target - cur)
    return p

def raise_wings(pose):
    import copy as _c, re as _re
    p = _c.deepcopy(pose)
    def w(cs):
        for c in cs:
            if _re.match(r'^finger[RL]\d\.1$', c['name']): c['rotation'][0] += WING_FINGER_DELTA
            w(c.get('children', []))
    w(p['cubes']); return p

# ---- spacing between consecutive segments (overlap along the chain, in model units) ----
SPACING = [('BodyUpper', 'Neck1', 0.6), ('Neck1', 'Neck2', 0.6), ('Neck2', 'Neck3', 0.6), ('Neck3', 'Head', 0.6)]

def spacing_deltas(ground_planned):
    d = {}
    def w(cs):
        for c in cs: d[c['name']] = c; w(c.get('children', []))
    w(ground_planned['cubes'])
    out = {}
    for a, b, target in SPACING:
        A, B = d[a], d[b]
        az0 = A['offset'][2]; az1 = az0 + A['dimensions'][2]
        bz0 = B['position'][2] + B['offset'][2]; bz1 = bz0 + B['dimensions'][2]
        ov = min(az1, bz1) - max(az0, bz0)
        if ov <= target: continue
        sign = -1 if (bz0 + bz1) < (az0 + az1) else 1      # child in front (-z) or behind (+z)
        out[b] = sign * (ov - target)
    return out

def apply_spacing(model, deltas):
    def w(cs):
        for c in cs:
            if c['name'] in deltas: c['position'][2] += deltas[c['name']]
            w(c.get('children', []))
    w(model['cubes']); return model

# extra pivot shifts (x,y,z) applied in every pose; y negative = up
POS_SHIFT = {'Neck2': (0.0, -1.05, 0.0)}   # lift neck 2 so its top lines up with neck 1

def apply_shift(model):
    def w(cs):
        for c in cs:
            if c['name'] in POS_SHIFT: c['position'] = [a+b for a, b in zip(c['position'], POS_SHIFT[c['name']])]
            w(c.get('children', []))
    w(model['cubes']); return model

# ---- new cubes ---------------------------------------------------------------
# jaw-muscle bridge: sloped block under the back of the head that softens the drop from the
# deep rear of the head down to the lower jaw
BRIDGE = {'name': 'JawBridge', 'parent': 'Head', 'donor': 'Neck3', 'length': 2}

def bridge_spec(ground_planned):
    import math as _m
    d = {}
    def w(cs):
        for c in cs: d[c['name']] = c; w(c.get('children', []))
    w(ground_planned['cubes'])
    H, J = d['Head'], d['Jaw']
    head_bottom = H['offset'][1] + H['dimensions'][1]
    head_front = H['offset'][2]
    jaw_bottom = J['position'][1] + J['offset'][1] + J['dimensions'][1]
    drop = max(0.0, head_bottom - jaw_bottom)
    L = BRIDGE['length']
    ang = -_m.degrees(_m.atan2(drop, L))          # nose-up slope
    width = int(round((H['dimensions'][0] + J['dimensions'][0]) / 2))
    dims = [width, 2, L]
    cube = {'name': BRIDGE['name'], 'dimensions': dims,
            'position': [0.0, head_bottom, head_front], 'offset': [-width/2, -2.0, -float(L)],
            'rotation': [ang, 0.0, 0.0], 'scale': [1.0, 1.0, 1.0], 'txOffset': [0, 0], 'txMirror': False,
            'mcScale': 0.0, 'opacity': 100.0, 'hidden': False, 'children': [],
            'parentIdentifier': H.get('identifier', ''), 'identifier': 'jawbridge0000000000x'}
    donor = d[BRIDGE['donor']]
    return cube, donor

def add_bridge(model, cube, tx):
    import copy as _c
    def find(cs, n):
        for c in cs:
            if c['name'] == n: return c
            r = find(c.get('children', []), n)
            if r: return r
    par = find(model['cubes'], BRIDGE['parent'])
    if par is None or find(model['cubes'], cube['name']): return model
    nc = _c.deepcopy(cube); nc['txOffset'] = list(tx)
    par.setdefault('children', []).append(nc)
    return model


# small non-integer growth via Tabula's inflate (mcScale): grows the box by this much on every side
INFLATE = {}

def apply_inflate(model):
    def w(cs):
        for c in cs:
            if c['name'] in INFLATE: c['mcScale'] = INFLATE[c['name']]
            w(c.get('children', []))
    w(model['cubes']); return model

def add_side_spikes(model, ground_planned, parent='Club'):
    """copies of the centre-line spikes of `parent`, rotated 90 deg around its long axis to the left and right"""
    import copy as _c
    def find(cs, name):
        for c in cs:
            if c['name'] == name: return c
            r = find(c.get('children', []), name)
            if r: return r
    par = find(model['cubes'], parent); gpar = find(ground_planned['cubes'], parent)
    if not par or not gpar: return model
    cy = gpar['offset'][1] + gpar['dimensions'][1] / 2.0
    src = [c for c in gpar.get('children', []) if c['name'].startswith('spike') and not c['name'].endswith(('b', 'sr', 'sl')) and abs(c['position'][0]) < 0.3 and abs(c['rotation'][1]) < 1]
    for sp in src:
        for suf, th in (('sr', 90.0), ('sl', -90.0)):
            nm = sp['name'] + suf
            if find(model['cubes'], nm): continue
            n = _c.deepcopy(sp); n['name'] = nm; n['children'] = []
            n['identifier'] = (sp.get('identifier', 'x')[:17] + suf + 'x')[:20]
            dy = sp['position'][1] - cy; s = 1.0 if th > 0 else -1.0
            n['position'] = [-s * dy, cy, sp['position'][2]]
            n['rotation'] = [sp['rotation'][0], sp['rotation'][1], sp['rotation'][2] + th]
            par.setdefault('children', []).append(n)
    return model


# ---- whole-head scale (head, snout, jaw, teeth; horns only move) -------------
HEAD_SCALE = 1.25
HEAD_DROP = 0.5          # move the head pivot down so the head is centred on the neck end

def scale_head(model, s=None, drop=None, positions_only=False):
    import re as _re
    s = HEAD_SCALE if s is None else s; drop = HEAD_DROP if drop is None else drop
    def resize(c, keep):
        d = c['dimensions']
        nd = [d[i] if (i in keep or not d[i]) else int(round(d[i]*s)) for i in range(3)]
        if not positions_only:
            off = []
            for i in range(3):
                o = c['offset'][i]
                if i in keep or not d[i]: off.append((o + d[i]/2)*s - d[i]/2)   # same size, centre moves with the head
                else: off.append(o*nd[i]/d[i])
            c['dimensions'] = nd; c['offset'] = off
        for ch in c.get('children', []):
            ch['position'] = [v*s for v in ch['position']]
    def visit(c):
        n = c['name']
        if n == 'Head' or n == 'HeadFront': resize(c, ())
        elif n == 'Jaw': resize(c, (0, 1))                 # jaw keeps its width and thickness (no fat jaw), only longer
        elif _re.match(r'^Teeth', n): resize(c, (0, 1))
        for ch in c.get('children', []):
            if ch['name'] in ('HeadFront', 'Jaw') or _re.match(r'^Teeth', ch['name']): visit(ch)
    def find(cs):
        for c in cs:
            if c['name'] == 'Head':
                visit(c); c['position'][1] += drop; return True
            if find(c.get('children', [])): return True
    find(model['cubes']); return model
