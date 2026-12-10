"""Extra pieces: more dorsal spikes, big tail-end spike, beard, head frills, throat membrane,
lightning spike crown and crocodile snout, ice thick jaw. All built from the planned ground (ref)."""
import copy, math, re

HEAD_EXTRAS = False      # beard, head frills, lightning crown (paused)
HEAD_TWEAKS = False      # lightning snout, ice thick jaw (paused)
CHAIN = ['Neck1', 'Neck2', 'Neck3', 'BodyUpper', 'BodyLower', 'Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club']
SPACING = 3.5            # target distance between dorsal spikes (club extras); fewer spikes

def find(cs, name):
    for c in cs:
        if c['name'] == name: return c
        r = find(c.get('children', []), name)
        if r: return r

def all_named(model):
    out = {}
    def w(cs):
        for c in cs: out.setdefault(c['name'], c); w(c.get('children', []))
    w(model['cubes']); return out

def _cube(name, dims, pos, off, rot, tx, mirror=False):
    return {'name': name, 'dimensions': list(dims), 'position': list(pos), 'offset': list(off), 'rotation': list(rot),
            'scale': [1.0, 1.0, 1.0], 'txOffset': list(tx), 'txMirror': mirror, 'mcScale': 0.0, 'opacity': 100.0,
            'hidden': False, 'children': [], 'identifier': (name + 'zzzzzzzzzzzzzzzzzzzz')[:20]}

def centre_spikes(c):
    return [s for s in c.get('children', []) if s['name'].startswith('spike') and abs(s['position'][0]) < 0.3
            and abs(s['rotation'][1]) < 1 and not re.search(r'(b|sr|sl)$', s['name'])]

# ---------------------------------------------------------------------------------------------
def head_tweaks(model, t, positions_only=False):
    """lightning: long thin crocodile snout. ice: thicker lower jaw (ice beard)."""
    H = find(model['cubes'], 'Head')
    if H is None or not HEAD_TWEAKS: return model
    HF = find(H['children'], 'HeadFront'); J = find(H['children'], 'Jaw')
    if t == 'lightningdragon':
        k = 9.0 / HF['dimensions'][2]                     # snout length 6 -> 9
        if not positions_only:
            HF['dimensions'] = [HF['dimensions'][0], 2, 9]; HF['offset'] = [HF['offset'][0], HF['offset'][1], HF['offset'][2]*k]
            J['dimensions'] = [J['dimensions'][0], J['dimensions'][1], 9]; J['offset'] = [J['offset'][0], J['offset'][1], J['offset'][2]*9.0/6.0]
        J['position'] = [J['position'][0], J['position'][1] - 1.0, J['position'][2]]       # snout got 1 thinner from below
        for parent, ky in ((HF, -1.0), (J, 0.0)):
            for ch in parent.get('children', []):
                if ch['name'].startswith('Teeth'):
                    ch['position'] = [ch['position'][0], ch['position'][1] + ky, ch['position'][2]*k]
                    if not positions_only:
                        ch['dimensions'] = [ch['dimensions'][0], ch['dimensions'][1], int(round(ch['dimensions'][2]*k))]
                        ch['offset'] = [ch['offset'][0], ch['offset'][1], ch['offset'][2]*k]
    if t == 'icedragon' and not positions_only:
        J['dimensions'] = [J['dimensions'][0], 2, J['dimensions'][2]]                       # grows downward
    return model

# ---------------------------------------------------------------------------------------------
def additions(ref, t, g0):
    """list of (parent, cube, donor) ; donor = (txOffset, dims) of an ORIGINAL cube to paint from, or None (shares UV)."""
    A = []; named0 = all_named(g0)
    # ---- club: a spike every ~2 blocks on its centre line (then copied to 4 sides); size like the tail tip
    c = find(ref['cubes'], 'Club')
    t5 = find(ref['cubes'], 'Tail5')
    tmpl_list = centre_spikes(c) or centre_spikes(t5)
    if tmpl_list:
        tmpl = copy.deepcopy(min(tmpl_list, key=lambda s: s['dimensions'][2]))
        z0 = c['offset'][2]; L = c['dimensions'][2]; n = max(1, int(L // SPACING))
        have = [s['position'][2] for s in centre_spikes(c)]
        k = 0
        for zt in [z0 + (i + 0.5) * L / n for i in range(n)]:
            if any(abs(zt - z) < 1.0 for z in have): continue
            nc = copy.deepcopy(tmpl); nc['name'] = f"spikeClubx{k}"; nc['children'] = []
            nc['position'] = [0.0, c['offset'][1] + 0.3, zt]; nc['identifier'] = (nc['name'] + 'zzzzzzzzzzzzzzzzzzzz')[:20]
            if tmpl['name'].startswith('spk'):
                dn = named0.get('spike6') or named0.get('spike5')
                A.append(('Club', nc, (dn['txOffset'], dn['dimensions'])))
            else:
                A.append(('Club', nc, None))
            k += 1
    # ---- big spike at the very end of the tail, pointing straight back
    club = find(ref['cubes'], 'Club')
    gclub = find(g0['cubes'], 'Club')
    donor = next((s for s in gclub.get('children', []) if s['name'].startswith('spike')), None) or named0.get('spike7')
    cy = club['offset'][1] + club['dimensions'][1] / 2
    A.append(('Club', _cube('TailTipSpike', (2, 2, 6), (0.0, cy, club['offset'][2] + club['dimensions'][2] - 0.4),
                            (-1.0, -1.0, 0.0), (0.0, 0.0, 0.0), donor['txOffset']), (donor['txOffset'], donor['dimensions'])))
    if not HEAD_EXTRAS: return A
    # ---- beard under the lower jaw (moves with the jaw)
    J = find(ref['cubes'], 'Jaw')
    jb = J['offset'][1] + J['dimensions'][1]
    jz0 = J['offset'][2]; jl = J['dimensions'][2]
    if t == 'icedragon':
        horn = named0.get('HornR4'); tmpl_tx, tmpl_d = horn['txOffset'], horn['dimensions']       # icy horn texture, 1x1x4
        rows = [(x, jz0 + jl*0.80) for x in (-1.5, -0.5, 0.5, 1.5)] + [(x, jz0 + jl*0.55) for x in (-1.0, 0.0, 1.0)]
        ang = -62.0
    else:
        sp6 = named0.get('spike6') or named0.get('spike8'); tmpl_tx, tmpl_d = sp6['txOffset'], sp6['dimensions']
        rows = [(x, jz0 + jl*0.78) for x in (-1.0, 0.0, 1.0)] + ([(0.0, jz0 + jl*0.55)] if t == 'firedragon' else [])
        ang = -58.0
    for i, (x, z) in enumerate(rows):
        yaw = -12.0 if x < -0.1 else (12.0 if x > 0.1 else 0.0)
        A.append(('Jaw', _cube(f'Beard{i}', tmpl_d, (x, jb - 0.3, z), (-0.5, -0.5, 0.0), (ang, yaw, 0.0), tmpl_tx), None))
    # ---- head frills (membrane fans on both sides of the head, sweeping back over the neck)
    H = find(ref['cubes'], 'Head'); hw = H['dimensions'][0]
    mem = named0.get('membraneR6')
    fd = (0, 4, 5) if t != 'lightningdragon' else (0, 3, 6)
    for side, sx in (('R', -1), ('L', 1)):
        A.append(('Head', _cube(f'Frill{side}', fd, (sx*(hw/2 + 0.05), H['offset'][1] + 0.3, H['offset'][2] + H['dimensions'][2] - 0.8),
                                (0.0, 0.0, 0.0), (-20.0, sx*30.0, 0.0), mem['txOffset'], mirror=(side == 'L')),
                  (mem['txOffset'], mem['dimensions'])))
    # ---- lightning: crown of spikes on the back of the head + cheek spikes
    if t == 'lightningdragon':
        horn = named0.get('HornR7') or named0.get('HornR4'); tx, d = horn['txOffset'], horn['dimensions']
        top = H['offset'][1]; rear = H['offset'][2] + H['dimensions'][2]
        crown = [(-1.6, top + 0.3, rear - 1.0, 40, 0, -28), (-0.6, top + 0.2, rear - 1.6, 48, 0, -10), (0.6, top + 0.2, rear - 1.6, 48, 0, 10),
                 (1.6, top + 0.3, rear - 1.0, 40, 0, 28), (-1.0, top + 0.2, rear - 3.0, 55, 0, -15), (1.0, top + 0.2, rear - 3.0, 55, 0, 15),
                 (-hw/2, top + 1.6, rear - 1.4, 15, -40, 0), (hw/2, top + 1.6, rear - 1.4, 15, 40, 0),
                 (-hw/2, top + 2.6, rear - 2.6, 8, -48, 0), (hw/2, top + 2.6, rear - 2.6, 8, 48, 0)]
        for i, (x, y, z, rx, ry, rz) in enumerate(crown):
            A.append(('Head', _cube(f'Crown{i}', d, (x, y, z), (-0.5, -0.5, 0.0), (rx, ry, rz), tx), None))
    return A

def add_all(model, A):
    for parent, cube, _ in A:
        par = find(model['cubes'], parent)
        if par is None or find(par.get('children', []), cube['name']): continue
        c = copy.deepcopy(cube); c['parentIdentifier'] = par.get('identifier', '')
        par.setdefault('children', []).append(c)
    return model

# =============================================================================================
# Spike layout v2: size follows the spine (small at the head, big mid-neck, low at the saddle,
# big at the tail base, smaller to the tip), random variation, a big centre row and two smaller
# diagonal side rows.
import random as _rnd
ORDER = ['Neck3', 'Neck2', 'Neck1', 'BodyUpper', 'BodyLower', 'Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5']
PROFILE = {   # size multiplier at (head-side end, middle, tail-side end) of each segment
    'Neck3': (0.45, 0.70, 0.95), 'Neck2': (0.70, 1.35, 1.20), 'Neck1': (0.35, 0.30, 0.30),
    'BodyUpper': (0.45, 0.80, 1.05), 'BodyLower': (1.10, 1.20, 1.30),
    'Tail1': (1.35, 1.40, 1.30), 'Tail2': (1.25, 1.15, 1.05), 'Tail3': (1.00, 0.95, 0.90),
    'Tail4': (0.85, 0.80, 0.75), 'Tail5': (0.75, 0.70, 0.70)}
SIDE_ROWS = ('Neck2', 'Neck1', 'BodyUpper', 'BodyLower', 'Tail1', 'Tail2', 'Tail3')
BASE_LEN = {'firedragon': 3.0, 'icedragon': 3.0, 'lightningdragon': 2.7}
ROW_SPACING = {'firedragon': 4.5, 'icedragon': 4.5, 'lightningdragon': 4.2}   # fewer spikes (was 3 / 3 / 2.8)

SEAT = ('Neck1',)          # the rider sits on the neck base: tiny, flat spikes there
def _seat(seg, f):
    return seg in SEAT or (seg == 'Neck2' and f < 0.3)   # neck frac 0 = body side
def _ratios(t, seg):
    """(centre multiplier, side multiplier, side max) per type: ice = centre always bigger,
    lightning = sides always bigger, fire = alternating by section"""
    big_c, big_s = (1.0, 0.4, 3), (0.55, 1.0, 5)
    if seg not in SIDE_ROWS: return (1.0, 0.4, 3)
    if t == 'icedragon': return big_c
    if t == 'lightningdragon': return big_s
    return big_c if SIDE_ROWS.index(seg) % 2 == 0 else big_s

def _mult(seg, f):
    a, b, c = PROFILE[seg]
    return a + (b - a) * (f / 0.5) if f < 0.5 else b + (c - b) * ((f - 0.5) / 0.5)

def layout_spikes(g2, t, g0):
    """edits the centre-line spikes already in g2 (resize/move/rotate) and returns new spikes as additions"""
    rng = _rnd.Random(hash(t) % 10007)
    named0 = all_named(g0)
    donor = named0.get('spike6') or named0.get('spike5')           # texture to paint new sizes from
    dtx, dd = donor['txOffset'], donor['dimensions']
    A = []; base = BASE_LEN[t]; S = ROW_SPACING[t]
    if t == 'lightningdragon':          # the long side spikes at the tail tip get shorter too
        for seg in ('Tail5', 'Club'):
            c = find(g2['cubes'], seg)
            for sp in (c or {}).get('children', []):
                if re.match(r'^spike\d+[RL]$', sp['name']):
                    sp['dimensions'] = [sp['dimensions'][0], sp['dimensions'][1], max(2, int(round(sp['dimensions'][2] * 0.65)))]
    for seg in ORDER:
        c = find(g2['cubes'], seg)
        if c is None: continue
        w, h, L = c['dimensions']; z0 = c['offset'][2]; top = c['offset'][1]
        neck = seg.startswith('Neck')
        n = max(1, int(round(L / S)))
        have = sorted(centre_spikes(c), key=lambda s: s['position'][2])
        n = max(n, len(have))
        zs = [z0 + (i + 0.5) * L / n for i in range(n)]
        def frac(z):                                   # 0 at the head-side end of the segment
            f = (z - z0) / L
            return 1 - f if neck else f
        for i, z in enumerate(zs):
            cm, sm, smax = _ratios(t, seg)
            m = _mult(seg, frac(z)) * rng.uniform(0.85, 1.15)
            ln = max(1, min(7, int(round(base * m * cm))))
            if ln >= 4: ln -= 1                     # the longest back/neck spikes a bit shorter
            wd = 1                                  # all spikes slim (thick ones looked like horns)
            lean = 45 + rng.uniform(-8, 8) + (6 if ln >= 5 else 0)
            sink = 0.3
            if _seat(seg, frac(z)): ln, wd, lean, sink = 1, 1, 12 + rng.uniform(-3, 3), 0.6   # nearly flat bump under the rider
            spec = dict(dimensions=[wd, wd, ln], offset=[-wd / 2, -wd / 2, 0.0],
                        position=[0.0, top + sink, z], rotation=[lean, 0.0, 0.0])
            if i < len(have):
                have[i].update(copy.deepcopy(spec))
            else:
                nc = _cube(f'spk{seg}c{i}', spec['dimensions'], spec['position'], spec['offset'], spec['rotation'], dtx)
                A.append((seg, nc, (dtx, dd)))
            # side rows: smaller, leaning outwards, staggered between the centre spikes
            if seg in SIDE_ROWS and n > 0:
                zl = z0 + (i + (1.0 if i < n - 1 else 0.85)) * L / n if n > 1 else z0 + 0.75 * L
                if not (z0 + 0.4 < zl < z0 + L - 0.4): continue
                ms = _mult(seg, frac(zl)) * rng.uniform(0.85, 1.15)
                ls = max(1, min(smax, int(round(base * ms * sm))))
                if ls >= 4: ls -= 1
                if sm < cm: ls = max(1, min(ls, ln - 1))          # centre row stays the bigger one
                else: ls = min(max(ls, ln + 1), max(smax, ln + 1)) # side rows stay the bigger ones
                sw, sl = 1, 38 + rng.uniform(-6, 6)
                if _seat(seg, frac(zl)): ls, sw, sl = 1, 1, 12
                for side, sx in (('R', -1), ('L', 1)):
                    nc = _cube(f'spk{seg}{side}{i}', (sw, sw, ls), (sx * (w / 2 - 0.45), top + 0.45, zl), (-sw / 2, -sw / 2, 0.0),
                               (sl, sx * rng.uniform(6, 14), sx * rng.uniform(32, 46)), dtx)
                    A.append((seg, nc, (dtx, dd)))
    return A

# ---- age: spikes grow with the dragon. stage textures keep only the base part of each spike.
AGE_KEEP = {1: 0.0, 2: 0.2, 3: 0.4, 4: 0.5, 5: 1.0}

def spike_islands(model):
    out = set()
    def w(cs):
        for c in cs:
            if c['name'].startswith(('spike', 'spk', 'TailTipSpike')):
                out.add((tuple(c['txOffset']), tuple(int(v) for v in c['dimensions'])))
            w(c.get('children', []))
    w(model['cubes']); return out

def age_mask(img, islands, keep):
    """img RGBA (any multiple of 256x128). keep = fraction of each spike kept from its base."""
    if keep >= 1.0: return img
    from PIL import Image as _I
    S = img.size[0] // 256
    px = img.load()
    def clear(x0, y0, x1, y1):
        for yy in range(int(y0 * S), int(y1 * S)):
            for xx in range(int(x0 * S), int(x1 * S)):
                if 0 <= xx < img.size[0] and 0 <= yy < img.size[1]: px[xx, yy] = (0, 0, 0, 0)
    for (u, v), (w, h, d) in islands:
        cut = d * (1 - keep)                       # length removed at the tip
        if keep <= 0:                              # only the real faces: packed islands may sit in the unused corners
            for (fx, fy, fw, fh) in _faces((u, v), (w, h, d)): clear(fx, fy, fx + fw, fy + fh)
            continue
        clear(u, v + d, u + cut, v + d + h)                          # west face: tip on the left
        clear(u + d + w + d - cut, v + d, u + d + w + d, v + d + h)  # east face: tip on the right
        clear(u + d, v, u + d + w, v + cut)                          # top face: tip on the upper rows
        clear(u + d + w, v, u + d + w + w, v + cut)                  # bottom face
        clear(u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h)    # tip cap
    return img

# ---- armour coverage: chest/keel, arms, face and neck protected; spikes bare; tail only decorative rings
def _armor_policy(name):
    if name.startswith(('spike', 'spk', 'TailTipSpike', 'Horn', 'Teeth', 'membrane', 'finger', 'TailFin', 'Toe', 'Claw', 'Leg')):
        return ('clear', 0)
    if name in ('Head', 'HeadFront', 'Jaw', 'Neck1', 'Neck2', 'Neck3', 'BodyUpper') or name.startswith(('armR', 'armL', 'Thigh')):
        return ('keep', 0)
    if name == 'BodyLower': return ('front', 0.6)          # keeps the front 60 % (belly/keel side), bare hips
    if name in ('Tail1', 'Tail2', 'Tail3', 'Tail4'): return ('ring', 1.5)   # thin decorative band at the start of the segment
    if name in ('Tail5', 'Club'): return ('clear', 0)
    return ('keep', 0)

def armor_mask(img, model):
    S = img.size[0] // 256; px = img.load(); W, H = img.size
    def clear(x0, y0, x1, y1):
        for yy in range(max(0, int(y0 * S)), min(H, int(round(y1 * S)))):
            for xx in range(max(0, int(x0 * S)), min(W, int(round(x1 * S)))):
                px[xx, yy] = (0, 0, 0, 0)
    isl = {}
    def w(cs):
        for c in cs:
            key = (tuple(c['txOffset']), tuple(int(v) for v in c['dimensions']))
            pol = _armor_policy(c['name'])
            if key not in isl or pol[0] == 'keep': isl[key] = pol      # an island shared with a protected part stays
            w(c.get('children', []))
    w(model['cubes'])
    for ((u, v), (wd, h, d)), (mode, k) in isl.items():
        if mode == 'keep': continue
        if mode == 'clear':
            for (fx, fy, fw, fh) in _faces((u, v), (wd, h, d)): clear(fx, fy, fx + fw, fy + fh)
            continue
        keep = k * d if mode == 'front' else min(k, d)
        cut = d - keep
        clear(u, v + d, u + cut, v + d + h)                          # west face (front edge on the right)
        clear(u + d + wd + keep, v + d, u + 2 * d + wd, v + d + h)   # east face (front edge on the left)
        clear(u + d, v, u + d + wd, v + cut)                         # top face (front edge at the bottom rows)
        clear(u + d + wd, v, u + d + 2 * wd, v + cut)                # bottom face
        clear(u + 2 * d + wd, v + d, u + 2 * d + 2 * wd, v + d + h)  # back cap
    return img


def _faces(tx, dims):
    u, v = tx; w, h, d = dims
    return [r for r in ((u + d, v, w, d), (u + d + w, v, w, d), (u, v + d, d, h), (u + d, v + d, w, h),
                        (u + d + w, v + d, d, h), (u + 2 * d + w, v + d, w, h)) if r[2] > 0 and r[3] > 0]

# ---- armour details: leather girth belts with buckles, chains on the neck plates, rivets on the tail
#      rings, straps on arms and thighs, a strap over the snout, and fitted collars around every spike.
PART_OF = {'head': ('Head', 'HeadFront', 'Jaw'), 'neck': ('Neck1', 'Neck2', 'Neck3'),
           'body': ('BodyUpper', 'BodyLower', 'armR1', 'armL1', 'armR2', 'armL2', 'ThighR', 'ThighL'),
           'tail': ('Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club')}
LEATHER, LEATHER_HI, LEATHER_LO = (88, 56, 32, 255), (124, 84, 50, 255), (52, 32, 18, 255)

def _palette(img):
    import numpy as _np
    a = _np.array(img); m = a[..., 3] > 0
    if m.sum() < 10: return (90, 90, 95, 255), (200, 200, 210, 255)
    px = a[m][:, :3].astype(float); lum = px @ [0.3, 0.59, 0.11]
    lo = px[lum <= _np.percentile(lum, 30)].mean(0) * 0.85; hi = px[lum >= _np.percentile(lum, 85)].mean(0)
    return tuple(int(x) for x in lo) + (255,), tuple(int(min(255, x * 1.1)) for x in hi) + (255,)

def armor_details(img, model, part):
    S = img.size[0] // 256; W, H = img.size; px = img.load()
    dark, light = _palette(img)
    def put(x, y, col):                        # x, y in texture pixels (already scaled)
        if 0 <= x < W and 0 <= y < H: px[x, y] = col
    def rect(x0, y0, x1, y1, col):             # in UV units
        for yy in range(int(round(y0 * S)), int(round(y1 * S))):
            for xx in range(int(round(x0 * S)), int(round(x1 * S))): put(xx, yy, col)
    def band_z(c, z1, z2, kind):
        """band around a cube whose long axis is z (z1..z2 measured from the cube's offset start)."""
        (u, v), (w, h, d) = c['txOffset'], c['dimensions']
        faces = [('top', u + d, v + d - z2, u + d + w, v + d - z1), ('bot', u + d + w, v + d - z2, u + d + 2 * w, v + d - z1),
                 ('west', u + d - z2, v + d, u + d - z1, v + d + h), ('east', u + d + w + z1, v + d, u + d + w + z2, v + d + h)]
        for name, x0, y0, x1, y1 in faces:
            if x1 <= x0 or y1 <= y0: continue
            if kind == 'leather':
                rect(x0, y0, x1, y1, LEATHER)
                horiz = name in ('top', 'bot')
                # stitched edges
                if horiz:
                    rect(x0, y0, x1, y0 + 1 / S, LEATHER_HI); rect(x0, y1 - 1 / S, x1, y1, LEATHER_LO)
                else:
                    rect(x0, y0, x0 + 1 / S, y1, LEATHER_HI); rect(x1 - 1 / S, y0, x1, y1, LEATHER_LO)
                if name in ('west', 'east'):           # buckle in the middle of each side
                    cx = (x0 + x1) / 2; cy = (y0 + y1) / 2
                    rect(cx - 1, cy - 1, cx + 1, cy + 1, light); rect(cx - 0.5, cy - 0.5, cx + 0.5, cy + 0.5, LEATHER_LO)
            elif kind == 'chain':
                horiz = name in ('top', 'bot')
                n = int(round(((x1 - x0) if horiz else (y1 - y0)) * S))
                for i in range(n):
                    col = light if i % 3 != 2 else dark
                    for j in range(int(round(((y1 - y0) if horiz else (x1 - x0)) * S))):
                        edge = j == 0 or j == int(round(((y1 - y0) if horiz else (x1 - x0)) * S)) - 1
                        c2 = dark if (edge and i % 3 != 2) else col
                        if horiz: put(int(round(x0 * S)) + i, int(round(y0 * S)) + j, c2)
                        else: put(int(round(x0 * S)) + j, int(round(y0 * S)) + i, c2)
            elif kind == 'rivets':
                horiz = name in ('top', 'bot')
                if horiz:
                    yy = int(round((y0 + y1) / 2 * S))
                    for xx in range(int(round(x0 * S)) + 1, int(round(x1 * S)) - 1, 3): put(xx, yy, light); put(xx, yy + 1, dark)
                else:
                    xx = int(round((x0 + x1) / 2 * S))
                    for yy in range(int(round(y0 * S)) + 1, int(round(y1 * S)) - 1, 3): put(xx, yy, light); put(xx + 1, yy, dark)
    def band_y(c, y1, y2):
        """leather strap around a limb whose long axis is y (y measured from the top of the box)."""
        (u, v), (w, h, d) = c['txOffset'], c['dimensions']
        for x0, x1 in ((u, u + d), (u + d, u + d + w), (u + d + w, u + 2 * d + w), (u + 2 * d + w, u + 2 * d + 2 * w)):
            rect(x0, v + d + y1, x1, v + d + y2, LEATHER)
            rect(x0, v + d + y1, x1, v + d + y1 + 1 / S, LEATHER_HI); rect(x0, v + d + y2 - 1 / S, x1, v + d + y2, LEATHER_LO)
        rect(u + d + w / 2 - 0.5, v + d + y1, u + d + w / 2 + 0.5, v + d + y2, light)     # buckle at the front
    named = {}
    def w(cs):
        for c in cs: named.setdefault(c['name'], c); w(c.get('children', []))
    w(model['cubes'])
    mine = PART_OF[part]
    for nm in mine:
        c = named.get(nm)
        if c is None: continue
        L = c['dimensions'][2]
        if nm == 'BodyUpper':
            for f in (0.45, 0.85): band_z(c, L * f - 0.5, L * f + 0.5, 'leather')
        elif nm == 'BodyLower':
            band_z(c, L * 0.6 - 1.0, L * 0.6, 'leather')
        elif nm.startswith('Neck'):
            band_z(c, L - 1.0, L, 'chain')                       # body-side end of every neck plate
        elif nm in ('Tail1', 'Tail2', 'Tail3', 'Tail4'):
            band_z(c, 0.2, 1.4, 'rivets')
        elif nm in ('armR1', 'armL1'):
            band_y(c, c['dimensions'][1] * 0.7, c['dimensions'][1] * 0.7 + 1.0)
        elif nm in ('ThighR', 'ThighL'):
            band_y(c, c['dimensions'][1] * 0.25, c['dimensions'][1] * 0.25 + 1.0)
        elif nm == 'HeadFront':
            band_z(c, L - 1.6, L - 0.8, 'leather')               # bridle strap over the snout, near the eyes
    # fitted collars around every spike that leaves an armoured plate
    for pname in mine:
        pc = named.get(pname)
        if pc is None: continue
        pol, k = _armor_policy(pname)
        (u, v), (w_, h_, d_) = pc['txOffset'], pc['dimensions']
        ox, oy, oz = pc['offset']
        for sp in pc.get('children', []):
            if not sp['name'].startswith(('spike', 'spk')) or re.search(r'(b|sr|sl)$', sp['name']): continue
            x, y, z = sp['position']
            if abs(y - oy) > 1.2: continue                       # only spikes coming out of the top face
            zl = z - oz
            if pol == 'clear' or (pol == 'front' and zl > k * d_) or (pol == 'ring' and not (0 <= zl <= k + 0.6)): continue
            sw = sp['dimensions'][0]
            cx = u + d_ + (x - ox); cy = v + d_ - zl
            r = sw / 2 + 0.5
            rect(cx - r, cy - r, cx + r, cy + r, dark)
            rect(cx - r + 1 / S, cy - r + 1 / S, cx + r - 1 / S, cy + r - 1 / S, light)
            rect(cx - sw / 2, cy - sw / 2, cx + sw / 2, cy + sw / 2, dark)
    return img

# ============================ armour v3 (overrides the definitions above) ============================
_old_policy = _armor_policy
def _armor_policy(name):
    if name in ('Tail1', 'Tail2', 'Tail3', 'Tail4'): return ('clear', 0)    # tail gets the painted dorsal plate instead
    return _old_policy(name)

STRAP_Y = 3.0          # straps and buckles run this far below the top of the body blocks

def armor_details(img, model, part):
    S = img.size[0] // 256; W, H = img.size; px = img.load()
    dark, light = _palette(img)
    mid = tuple(int((a + b) / 2) for a, b in zip(dark[:3], light[:3])) + (255,)
    TILE = _armor_tile(img, model)
    def put(x, y, col):
        if 0 <= x < W and 0 <= y < H: px[x, y] = col
    def rect(x0, y0, x1, y1, col):
        for yy in range(int(round(y0 * S)), int(round(y1 * S))):
            for xx in range(int(round(x0 * S)), int(round(x1 * S))): put(xx, yy, col)
    def plate(x0, y0, x1, y1):
        """solid plate filled with the armour's own back-plate pattern, soft trim"""
        if x1 <= x0 or y1 <= y0: return
        X0, Y0, X1, Y1 = int(round(x0 * S)), int(round(y0 * S)), int(round(x1 * S)), int(round(y1 * S))
        for yy in range(Y0, Y1):
            for xx in range(X0, X1):
                c = _tile_at(TILE, xx - X0, yy - Y0, mid)
                if yy == Y0 or xx == X0: c = _tone(c, 1.06)
                elif yy == Y1 - 1 or xx == X1 - 1: c = _tone(c, 0.86)
                put(xx, yy, c)
    def leather(x0, y0, x1, y1, horiz):
        if x1 <= x0 or y1 <= y0: return
        rect(x0, y0, x1, y1, LEATHER)
        if horiz: rect(x0, y0, x1, y0 + 1 / S, LEATHER_HI); rect(x0, y1 - 1 / S, x1, y1, LEATHER_LO)
        else: rect(x0, y0, x0 + 1 / S, y1, LEATHER_HI); rect(x1 - 1 / S, y0, x1, y1, LEATHER_LO)
    def buckle(cx, cy):
        rect(cx - 1, cy - 1, cx + 1, cy + 1, light); rect(cx - 0.5, cy - 0.5, cx + 0.5, cy + 0.5, LEATHER_LO)
    # face geometry helpers (z measured from the start of the block, y from its top)
    def F(c):
        (u, v), (w, h, d) = c['txOffset'], c['dimensions']; return u, v, w, h, d
    def girth(c, z1, z2, yb=STRAP_Y):
        u, v, w, h, d = F(c)
        leather(u + d, v + d - z2, u + d + w, v + d - z1, True)                 # top
        leather(u + d + w, v + d - z2, u + d + 2 * w, v + d - z1, True)         # bottom
        leather(u + d - z2, v + d, u + d - z1, v + d + h, False)                # west side
        leather(u + d + w + z1, v + d, u + d + w + z2, v + d + h, False)        # east side
        yb = min(yb, h - 1.0)
        buckle(u + d - (z1 + z2) / 2, v + d + yb); buckle(u + d + w + (z1 + z2) / 2, v + d + yb)
    def side_strap(c, z1, z2, yb=STRAP_Y):
        """horizontal strap along both sides joining buckles"""
        u, v, w, h, d = F(c); yb = min(yb, h - 1.0)
        leather(u + d - z2, v + d + yb - 0.5, u + d - z1, v + d + yb + 0.5, True)
        leather(u + d + w + z1, v + d + yb - 0.5, u + d + w + z2, v + d + yb + 0.5, True)
    def chain(c, z1, z2):
        u, v, w, h, d = F(c)
        for (x0, y0, x1, y1, horiz) in ((u + d, v + d - z2, u + d + w, v + d - z1, True), (u + d + w, v + d - z2, u + d + 2 * w, v + d - z1, True),
                                        (u + d - z2, v + d, u + d - z1, v + d + h, False), (u + d + w + z1, v + d, u + d + w + z2, v + d + h, False)):
            n = int(round(((x1 - x0) if horiz else (y1 - y0)) * S)); m = int(round(((y1 - y0) if horiz else (x1 - x0)) * S))
            for i in range(n):
                for j in range(m):
                    col = dark if (i % 3 == 2 or j in (0, m - 1)) and not (i % 3 == 2 and j in (0, m - 1)) else light
                    if horiz: put(int(round(x0 * S)) + i, int(round(y0 * S)) + j, col)
                    else: put(int(round(x0 * S)) + j, int(round(y0 * S)) + i, col)
    def limb_strap(c, y1, y2):
        u, v, w, h, d = F(c)
        for x0, x1 in ((u, u + d), (u + d, u + d + w), (u + d + w, u + 2 * d + w), (u + 2 * d + w, u + 2 * d + 2 * w)):
            leather(x0, v + d + y1, x1, v + d + y2, True)
        buckle(u + d + w / 2, v + d + (y1 + y2) / 2)
    named = {}
    def w_(cs):
        for c in cs: named.setdefault(c['name'], c); w_(c.get('children', []))
    w_(model['cubes'])
    plated = set()
    if part == 'body':
        bu, bl = named.get('BodyUpper'), named.get('BodyLower')
        if bu:
            u, v, w, h, d = F(bu)
            # chest plate: keel (underside), front and the lower part of the flanks, one solid piece
            plate(u + d + w, v, u + d + 2 * w, v + d)                       # underside
            plate(u + d, v + d + h * 0.5, u + d + w, v + d + h)             # lower front
            plate(u, v + d + h * 0.62, u + d, v + d + h)                    # lower west flank
            plate(u + d + w, v + d + h * 0.62, u + 2 * d + w, v + d + h)    # lower east flank
            if bl: _belly_scales(px, S, W, H, bu, bl, TILE, mid)
            b1, b2 = d * 0.40, d * 0.85
            girth(bu, b1 - 0.5, b1 + 0.5); girth(bu, b2 - 0.5, b2 + 0.5)
            side_strap(bu, b1 + 0.5, b2 - 0.5); side_strap(bu, b2 + 0.5, d)        # joins the buckles, runs on to the hips
            plated.add('BodyUpper')
        if bl:
            u, v, w, h, d = F(bl)
            plate(u + d - d * 0.5, v + d + h * 0.72, u + d, v + d + h)
            plate(u + d + w, v + d + h * 0.72, u + d + w + d * 0.5, v + d + h)
            zb = d * 0.6
            side_strap(bl, 0, zb - 1.0); girth(bl, zb - 1.0, zb)
            plated.add('BodyLower')
        for nm in ('armR1', 'armL1'):
            c = named.get(nm)
            if c: limb_strap(c, c['dimensions'][1] * 0.7, c['dimensions'][1] * 0.7 + 1.0)
        for nm in ('ThighR', 'ThighL'):
            c = named.get(nm)
            if c: limb_strap(c, c['dimensions'][1] * 0.25, c['dimensions'][1] * 0.25 + 1.0)
    elif part == 'neck':
        for nm in ('Neck1', 'Neck2', 'Neck3'):
            c = named.get(nm)
            if c: chain(c, c['dimensions'][2] - 1.0, c['dimensions'][2]); plated.add(nm)
    elif part == 'tail':
        segs = [s for s in ('Tail1', 'Tail2', 'Tail3', 'Tail4') if named.get(s)]
        for nm in segs:
            c = named[nm]; u, v, w, h, d = F(c)
            plate(u + d, v, u + d + w, v + d)                                 # dorsal plate between the spike rows
            girth(c, 0.2, 1.2, yb=h / 2); girth(c, d - 1.2, d - 0.2, yb=h / 2)   # a belt with buckles at each end
            side_strap(c, 1.2, d - 1.2, yb=h / 2)                             # strap joining both belts along the sides
            plated.add(nm)
    # fitted collars around every spike leaving a plated top face
    for pname in plated:
        pc = named[pname]; u, v, w, h, d = F(pc); ox, oy, oz = pc['offset']
        limit = d * 0.6 if pname == 'BodyLower' else d
        for sp in pc.get('children', []):
            if not sp['name'].startswith(('spike', 'spk')) or re.search(r'(b|sr|sl)$', sp['name']): continue
            x, y, z = sp['position']; zl = z - oz
            if abs(y - oy) > 1.2 or zl > limit: continue
            sw = sp['dimensions'][0]; cx = u + d + (x - ox); cy = v + d - zl; r = sw / 2 + 0.5
            rect(cx - r, cy - r, cx + r, cy + r, dark)
            rect(cx - r + 1 / S, cy - r + 1 / S, cx + r - 1 / S, cy + r - 1 / S, light)
            rect(cx - sw / 2, cy - sw / 2, cx + sw / 2, cy + sw / 2, dark)
    return img


def _belly_chevrons(px, S, W, H, bu, bl, dark, light, mid):
    """underside of chest + front half of the belly: overlapping plates shaped like chevrons pointing to the head,
    each one a bit shorter than the one before, until they run out."""
    def shade(c, f): return tuple(max(0, min(255, int(x * f))) for x in c[:3]) + (255,)
    # (cube, length used) along the body, front to back
    parts = [(bu, bu['dimensions'][2]), (bl, bl['dimensions'][2] * 0.5)]
    total = sum(L for _, L in parts)
    # plate boundaries: sizes shrink by 15 % each time
    bounds = [0.0]; size = 2.8
    while bounds[-1] + size < total - 1.0 and size > 0.95:
        bounds.append(bounds[-1] + size); size *= 0.85
    bounds.append(total)
    zstart = 0.0
    for c, Luse in parts:
        (u, v), (w, h, d) = c['txOffset'], c['dimensions']
        x0 = int(round((u + d + w) * S)); y_front = int(round((v + d) * S))
        wpx = int(round(w * S)); depth = w * 0.32
        for i in range(wpx):
            xr = (i + 0.5) / S - w / 2                       # x from the centre line
            lead = depth * (1 - abs(xr) / (w / 2))           # the centre runs ahead: chevron
            for j in range(int(round(Luse * S))):
                zg = zstart + (j + 0.5) / S + lead            # global position along the belly, bent into a chevron
                k = max(0, min(len(bounds) - 2, next((n for n in range(len(bounds) - 1) if zg < bounds[n + 1]), len(bounds) - 2)))
                f = (zg - bounds[k]) / max(1e-6, bounds[k + 1] - bounds[k])
                col = shade(mid, 1.12 - 0.3 * f)             # each plate lighter at its front edge
                if f < 1.0 / ((bounds[k + 1] - bounds[k]) * S) * 1.0: col = dark          # seam
                elif f < 2.0 / ((bounds[k + 1] - bounds[k]) * S): col = light            # bevel
                if abs(xr) > w / 2 - 1.0 / S: col = dark                                   # side trim
                xx = x0 + i; yy = y_front - 1 - j
                if 0 <= xx < W and 0 <= yy < H: px[xx, yy] = col
        # the plates wrap onto the lower flanks: seams continue as vertical lines
        for b in bounds[1:-1]:
            zl = b - zstart
            if 0 < zl < Luse:
                for xs in (u + d - zl, u + d + w + zl):       # west / east faces
                    xx = int(round(xs * S))
                    for yy in range(int(round((v + d + h * 0.62) * S)), int(round((v + d + h) * S))):
                        if 0 <= xx < W and 0 <= yy < H and px[xx, yy][3] > 0: px[xx, yy] = dark
        zstart += Luse


# ---------------- belly plates v2: rounded, overlapping, pointing back, armour's own colours ----------------
def _tone(c, f): return tuple(max(0, min(255, int(round(x * f)))) for x in c[:3]) + (255,)

def _armor_tile(img, model):
    """the armour's own back-plate pattern (top face of the chest) as a small tile to reuse"""
    import numpy as _np
    S = img.size[0] // 256
    bu = all_named(model).get('BodyUpper')
    if bu is None: return None
    (u, v), (w, h, d) = bu['txOffset'], bu['dimensions']
    a = _np.array(img)[int(v * S):int((v + d) * S), int((u + d) * S):int((u + d + w) * S)].copy()
    if a.size == 0 or (a[..., 3] > 0).mean() < 0.3: return None
    return a

def _tile_at(T, x, y, fallback):
    if T is None: return fallback
    h, w = T.shape[:2]; p = T[y % h, x % w]
    return (int(p[0]), int(p[1]), int(p[2]), 255) if p[3] > 0 else fallback

def _tile_palette(T, mid):
    import numpy as _np
    if T is None: return mid, mid, mid, _tone(mid, 0.5)
    p = T[T[..., 3] > 0][:, :3].astype(float)
    lum = p @ [0.3, 0.59, 0.11]; order = _np.argsort(lum); n = len(order)
    pick = lambda q: tuple(int(x) for x in p[order[min(n - 1, int(q * n))]]) + (255,)
    return pick(0.92), pick(0.6), pick(0.3), pick(0.04)

def _belly_scales(px, S, W, H, bu, bl, TILE, mid):
    """underside: overlapping rounded plates (bands like the armour on the back) whose curved edge points to the
    tail, each smaller than the one in front, until they run out. Colours taken from the armour itself."""
    hi, md, lo, gap = _tile_palette(TILE, mid)
    def mix(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)
    parts = [(bu, bu['dimensions'][2]), (bl, bl['dimensions'][2] * 0.5)]
    total = sum(L for _, L in parts)
    bounds = [0.0]; size = 2.8
    while bounds[-1] + size < total - 1.0 and size > 0.95:
        bounds.append(bounds[-1] + size); size *= 0.85
    bounds.append(total)
    zstart = 0.0
    for c, Luse in parts:
        (u, v), (w, h, d) = c['txOffset'], c['dimensions']
        x0 = int(round((u + d + w) * S)); y_front = int(round((v + d) * S))
        wpx = int(round(w * S)); depth = w * 0.30
        for i in range(wpx):
            xr = ((i + 0.5) / S - w / 2) / (w / 2)
            bulge = depth * (1 - xr * xr)
            for j in range(int(round(Luse * S))):
                zg = zstart + (j + 0.5) / S - bulge
                k = max(0, next((n for n in range(len(bounds) - 1) if zg < bounds[n + 1]), len(bounds) - 2))
                span = max(1e-6, bounds[k + 1] - bounds[k]); f = min(1.0, max(0.0, (zg - bounds[k]) / span))
                col = mix(lo, md, f) if f < 0.5 else mix(md, hi, (f - 0.5) * 2)   # darker where it slides under
                to_edge = (bounds[k + 1] - zg) * S
                last = k >= len(bounds) - 2
                if not last and to_edge < 1.0: col = gap                          # the gap between plates
                elif not last and to_edge < 2.0: col = hi                         # bright rim of the rounded edge
                if abs(xr) > 1 - 1.5 / (w * S / 2): col = mix(col, lo, 0.5)      # rounded off at the sides
                xx = x0 + i; yy = y_front - 1 - j
                if 0 <= xx < W and 0 <= yy < H: px[xx, yy] = col
        for b in bounds[1:-1]:
            zl = b - zstart
            if 0 < zl < Luse:
                for xs in (u + d - zl, u + d + w + zl):
                    xx = int(round(xs * S))
                    for yy in range(int(round((v + d + h * 0.62) * S)), int(round((v + d + h) * S))):
                        if 0 <= xx < W and 0 <= yy < H and px[xx, yy][3] > 0: px[xx, yy] = gap
        zstart += Luse

# ---- the version the user approved (tile-based, soft shading) -- overrides the palette/arc version above
def _belly_scales(px, S, W, H, bu, bl, TILE, mid):
    parts = [(bu, bu['dimensions'][2]), (bl, bl['dimensions'][2] * 0.5)]
    total = sum(L for _, L in parts)
    bounds = [0.0]; size = 2.8
    while bounds[-1] + size < total - 1.0 and size > 0.95:
        bounds.append(bounds[-1] + size); size *= 0.85
    bounds.append(total)
    zstart = 0.0
    for c, Luse in parts:
        (u, v), (w, h, d) = c['txOffset'], c['dimensions']
        x0 = int(round((u + d + w) * S)); y_front = int(round((v + d) * S))
        wpx = int(round(w * S)); depth = w * 0.28
        for i in range(wpx):
            xr = ((i + 0.5) / S - w / 2) / (w / 2)
            bulge = depth * (1 - xr * xr)
            for j in range(int(round(Luse * S))):
                zg = zstart + (j + 0.5) / S - bulge
                k = next((n for n in range(len(bounds) - 1) if zg < bounds[n + 1]), len(bounds) - 2)
                k = max(0, k)
                span = max(1e-6, bounds[k + 1] - bounds[k]); f = (zg - bounds[k]) / span
                base = _tile_at(TILE, i, j, mid)
                col = _tone(base, 0.90 + 0.12 * f)
                dist_edge = (bounds[k + 1] - zg) * S
                if dist_edge < 1.0 and k < len(bounds) - 2: col = _tone(base, 1.08)
                elif f * span * S < 1.0 and k > 0: col = _tone(base, 0.80)
                xx = x0 + i; yy = y_front - 1 - j
                if 0 <= xx < W and 0 <= yy < H: px[xx, yy] = col
        for b in bounds[1:-1]:
            zl = b - zstart
            if 0 < zl < Luse:
                for xs in (u + d - zl, u + d + w + zl):
                    xx = int(round(xs * S))
                    for yy in range(int(round((v + d + h * 0.62) * S)), int(round((v + d + h) * S))):
                        if 0 <= xx < W and 0 <= yy < H and px[xx, yy][3] > 0: px[xx, yy] = _tone(px[xx, yy], 0.82)
        zstart += Luse

# =============================================================================================
# Lightning: carnotaurus-like head. Short deep boxy snout, slim jaw under it, big horns sweeping
# forward and up from the top-rear of the head (curving up at the tips). Babies: a small horn nub
# (stages 1-2 only); the big horns appear at stage 3 and grow until adult.
CARNO = True
CARNO_FORCE = ('HornR', 'HornR2', 'HornR3', 'HornL', 'HornL2', 'HornL3')   # rotations forced in every pose
HORN_KEEP = {1: 0.0, 2: 0.0, 3: 0.4, 4: 0.65, 5: 1.0}
NUB_STAGES = (1, 2)

def carno_head(model, t):
    if t != 'lightningdragon' or not CARNO: return model
    H = find(model['cubes'], 'Head'); HF = find(H['children'], 'HeadFront'); J = find(H['children'], 'Jaw')
    HF['dimensions'] = [4, 4, 4]; HF['offset'] = [-2.0, -1.2, -4.0]
    J['position'] = [0.0, 2.0, J['position'][2]]; J['dimensions'] = [3, 1, 4]; J['offset'] = [-1.5, -0.1, -4.1]
    for ch in HF['children']:
        if ch['name'] in ('Teeth1', 'Teeth2'):
            sx = -1 if ch['name'] == 'Teeth1' else 1
            ch['position'] = [sx * 0.4, 0.5, -0.65]; ch['dimensions'] = [2, 1, 3]
            ch['offset'] = [ch['offset'][0], ch['offset'][1], -3.3]
    for ch in J['children']:
        if ch['name'] in ('Teeth3', 'Teeth4'):
            ch['dimensions'] = [1, 1, 3]; ch['offset'] = [ch['offset'][0], ch['offset'][1], -3.2]
    for side, sx in (('R', -1), ('L', 1)):
        h1 = find(H['children'], f'Horn{side}'); h2 = find(h1['children'], f'Horn{side}2'); h3 = find(h2['children'], f'Horn{side}3')
        h1.update(position=[sx * 1.4, -2.0, -2.2], offset=[-1.0, -1.0, 0.0], dimensions=[2, 2, 4], rotation=[150.0, -sx * 25.0, 0.0])
        h2.update(position=[0.0, 0.0, 3.6], offset=[-0.5, -0.5, 0.0], dimensions=[1, 1, 4], rotation=[-12.0, 0.0, 0.0])
        h3.update(position=[0.0, 0.0, 3.6], offset=[-0.5, -0.5, 0.0], dimensions=[1, 1, 3], rotation=[-14.0, 0.0, 0.0])
    return model

def carno_additions(ref, t, g0):
    if t != 'lightningdragon' or not CARNO: return []
    named0 = all_named(g0); d = named0['HornR']; A = []
    for side, sx in (('R', -1), ('L', 1)):
        A.append(('Head', _cube(f'HornNub{side}', (2, 2, 2), (sx * 1.4, -2.0, -2.2), (-1.0, -1.0, -0.3), (150.0, -sx * 25.0, 0.0),
                                d['txOffset'], mirror=(side == 'L')), (d['txOffset'], d['dimensions'])))
    return A

def horn_age(img, model, stage):
    """big horns show from the base up as a fraction of the whole chain; the nub only on babies"""
    if not CARNO: return img
    nm = all_named(model)
    keep = HORN_KEEP[stage]
    for side in ('R', 'L'):
        chain = [nm[f'Horn{side}'], nm[f'Horn{side}2'], nm[f'Horn{side}3']]
        tot = sum(c['dimensions'][2] for c in chain); cum = 0.0
        for c in chain:
            L = c['dimensions'][2]; k = min(1.0, max(0.0, (keep * tot - cum) / L)); cum += L
            img = age_mask(img, {(tuple(c['txOffset']), tuple(int(v) for v in c['dimensions']))}, k)
        nub = nm.get(f'HornNub{side}')
        if nub is not None and stage not in NUB_STAGES:
            img = age_mask(img, {(tuple(nub['txOffset']), tuple(int(v) for v in nub['dimensions']))}, 0.0)
    return img

# =============================================================================================
# Standard heads again (CARNO off), with two rules for every type:
#  - the upper snout is never bigger than the lower jaw: their heights are evened out (3+1 -> 2+2),
#    mouth line moves up, top of the snout and bottom of the jaw stay where they were.
#  - babies get a small horn cube; the real horns are hidden on babies and grow with age.
CARNO = False
JAW_RULE = True
BABY_HORNS = True

JAW_RULE_TYPES = ('icedragon',)     # fire and lightning keep the original mouth
def jaw_rule(model, t):
    if not JAW_RULE or t not in JAW_RULE_TYPES: return model
    import repack; repack.KEEP_TOP.add('HeadFront')    # snout got shorter: keep its top rows (the eye), don't squash them
    H = find(model['cubes'], 'Head'); HF = find(H['children'], 'HeadFront'); J = find(H['children'], 'Jaw')
    hf, jh = HF['dimensions'][1], J['dimensions'][1]
    if jh >= hf: return model
    new = (hf + jh) // 2; sh = hf - new
    HF['dimensions'] = [HF['dimensions'][0], new, HF['dimensions'][2]]
    J['dimensions'] = [J['dimensions'][0], jh + sh, J['dimensions'][2]]
    J['position'] = [J['position'][0], J['position'][1] - sh, J['position'][2]]
    for ch in HF.get('children', []):
        if ch['name'].startswith('Teeth'): ch['position'] = [ch['position'][0], ch['position'][1] - sh, ch['position'][2]]
    return model

def baby_horn_additions(ref, t, g0):
    if not BABY_HORNS: return []
    named0 = all_named(g0); H = find(ref['cubes'], 'Head'); A = []
    for side in ('R', 'L'):
        h = find(H['children'], f'Horn{side}'); d = named0[f'Horn{side}']
        w, hh, _ = h['dimensions']
        A.append(('Head', _cube(f'HornNub{side}', (w, hh, 2), h['position'], h['offset'], h['rotation'], d['txOffset'],
                                mirror=h.get('txMirror', False)), (d['txOffset'], d['dimensions'])))
    return A

def _horn_chains(model):
    H = find(model['cubes'], 'Head'); out = []
    HF = find(H['children'], 'HeadFront')
    for c in H.get('children', []) + (HF.get('children', []) if HF else []):
        if c['name'].startswith('Horn') and not c['name'].startswith('HornNub'):
            ch = [c]
            while True:
                nxt = [k for k in ch[-1].get('children', []) if k['name'].startswith('Horn')]
                if not nxt: break
                ch.append(nxt[0])
            out.append(ch)
    return out

def horn_age(img, model, stage):
    """horns show from the base up as a fraction of each whole chain; the nub only on babies"""
    if not BABY_HORNS: return img
    keep = HORN_KEEP[stage]
    isl = lambda c: {(tuple(c['txOffset']), tuple(int(v) for v in c['dimensions']))}
    for chain in _horn_chains(model):
        tot = sum(c['dimensions'][2] for c in chain); cum = 0.0
        for c in chain:
            L = c['dimensions'][2]; k = 1.0 if keep * tot >= cum + 0.5 * L else 0.0; cum += L   # whole pieces: ends stay painted
            img = age_mask(img, isl(c), k)
    if stage not in NUB_STAGES:
        H = find(model['cubes'], 'Head')
        for c in H.get('children', []):
            if c['name'].startswith('HornNub'): img = age_mask(img, isl(c), 0.0)
    return img
