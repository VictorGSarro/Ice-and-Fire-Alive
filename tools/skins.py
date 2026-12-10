"""GoT Dragons pack skins on the 1.21 dragon layout.

The pack was made for the old (1.12) dragon models, whose UV layout differs. Every face of every
1.21 cube is painted from the face of the same-named pack cube (resampled), at the pack's 4x
resolution. Membranes keep the 1.21 wing outline with the holes closed. Lightning dragons have no
skin in the pack: their skins are made from the fire skin's pattern recoloured to each lightning
colour (per cube, using the original lightning colours, darkened the way the pack darkens fire)."""
import io, json, re, zipfile, os
import numpy as np
from PIL import Image
from scipy import ndimage
import uv

PACK = '/home/claude/priv/rp/src/assets/iceandfire/'
PMODEL = {'firedragon': 'dragonFireGround', 'icedragon': 'dragonIceGround'}
S = 4
LIGHT_FROM = {'electric': 'red', 'amythest': 'red', 'copper': 'red', 'black': 'red'}

_cache = {}
FACES = {}     # (tx, dims) -> {face: pixels} as painted, before overlapping islands paint over each other
def _pack_model(t):
    if ('m', t) not in _cache:
        m = json.loads(zipfile.ZipFile(PACK + f'models/tabula/{t}/{PMODEL[t]}.tbl').read('model.json'))
        nm = {}
        def w(cs):
            for c in cs: nm.setdefault(c['name'], c); w(c.get('children', []))
        w(m['cubes']); _cache[('m', t)] = nm
    return _cache[('m', t)]

def _pack_img(t, fn):
    p = PACK + f'textures/models/{t}/{fn}'
    if not os.path.exists(p): return None
    k = ('i', t, fn)
    if k not in _cache:
        im = Image.open(p).convert('RGBA')
        if im.size != (256 * S, 128 * S): im = im.resize((256 * S, 128 * S), Image.NEAREST)
        _cache[k] = np.array(im)
    return _cache[k]

def _match(n, pn):
    low = {k.lower(): k for k in pn}
    if n in pn: return n
    if n.lower() in low: return low[n.lower()]
    m = re.match(r'membrane([RL])(\d+)$', n)
    if m: return f'{m.group(1)}membrane{min(int(m.group(2)), 4)}'
    m = re.match(r'finger([RL])(\d*)\.(\d)$', n)
    if m:
        i = min(int(m.group(2) or 1), 3); j = int(m.group(3))
        cand = f'Finger{m.group(1)}{i}' if j == 1 else (f'Finger{m.group(1)}1.2' if i == 1 else f'Finger{m.group(1)}{i}.1')
        return cand if cand in pn else f'Finger{m.group(1)}{i}'
    m = re.match(r'spike(\d+)$', n, re.I)
    if m:
        sp = sorted((int(re.match(r'spike(\d+)$', k, re.I).group(1)) for k in pn if re.match(r'spike\d+$', k, re.I)))
        if sp: return [k for k in pn if k.lower() == f'spike{sp[(int(m.group(1)) - 1) % len(sp)]}'][0]
    if n == 'Jaw' and 'JawBottom' in pn: return 'JawBottom'
    m = re.match(r'(.*?)(\d+)$', n)
    while m:
        i = int(m.group(2)) - 1
        if i < 1: break
        c = f'{m.group(1)}{i}'
        if c in pn: return c
        if c.lower() in low: return low[c.lower()]
        m = re.match(r'(.*?)(\d+)$', c)
    return None

def _face_px(a, rect, s):
    x, y, w, h = rect
    return a[y * s:(y + h) * s, x * s:(x + w) * s]

def _resize(p, w, h):
    return np.array(Image.fromarray(p).resize((w, h), Image.NEAREST))

def _fill_from_nearest(rgb_src, ok):
    if ok.all() or not ok.any(): return rgb_src
    idx = ndimage.distance_transform_edt(~ok, return_distances=False, return_indices=True)
    return rgb_src[idx[0], idx[1]]

def close_holes(alpha):
    """outline of a membrane face: small gaps closed, enclosed holes filled; outer edge kept"""
    m = alpha > 0
    if not m.any(): return m
    m2 = ndimage.binary_closing(m, iterations=2, border_value=1) & ndimage.binary_dilation(m, iterations=2)
    return ndimage.binary_fill_holes(m2) | m

def skin(t, g0, orig, fn, overlay=False, adult=None, pack_t=None, pack_fn=None, recolor=None, orig_adult=None):
    """returns the skinned texture (S=4) in the 1.21 layout of g0.
    orig: original 1.21 texture (any size); adult: the pack's adult texture name (fills see-through bits);
    recolor: (orig_fire_g0, orig_fire_img, orig_light_img) to turn fire pattern into a lightning colour."""
    FACES.clear()
    pt = pack_t or t
    pimg = _pack_img(pt, pack_fn or fn)
    if pimg is None: return None
    padult = _pack_img(pt, adult) if adult else None
    pm = _pack_model(pt)
    o = np.array(orig.convert('RGBA').resize((256 * S, 128 * S), Image.NEAREST))
    oad = np.array(orig_adult.convert('RGBA').resize((256 * S, 128 * S), Image.NEAREST)) if orig_adult is not None else o
    out = np.zeros_like(o) if overlay else o.copy()
    done = set(); left = []; sums = [np.zeros(3), np.zeros(3)]
    for n, c in g0.items():
        key = (tuple(c['txOffset']), tuple(c['dimensions']))
        if key in done: continue
        done.add(key)
        pn = _match(n, pm)
        tf = uv.faces(c['txOffset'], c['dimensions'])
        memb = n.startswith('membrane')
        sf = uv.faces(pm[pn]['txOffset'], pm[pn]['dimensions']) if pn else ({} if memb else None)
        for face, r in tf.items():
            if r[2] <= 0 or r[3] <= 0: continue
            W, H = r[2] * S, r[3] * S
            tgt = _face_px(out, r, S)
            base_a = _face_px(oad, r, S)[:, :, 3]
            if sf is None:
                if overlay: tgt[:] = 0
                continue
            src = _membrane(pimg, W, H) if (memb and not overlay) else _pick2(pimg, padult, pm, pn, face, W, H, overlay)
            if src is None and not overlay and n.startswith(('finger', 'armR', 'armL')):
                src = _membrane(pimg, W, H)                 # wing bones: the pack leaves them blank, use the wing skin a bit darker
                if src is not None: src = src.copy(); src[:, :, :3] = (src[:, :, :3] * 0.7).astype(np.uint8)
            if src is None:
                if overlay: tgt[:] = 0
                else: left.append((r, key, face))
                continue
            if overlay:
                tgt[:] = src; FACES.setdefault(key, {})[face] = tgt.copy(); continue
            ok = src[:, :, 3] > 0
            if padult is not None and not ok.all():
                ad = _resize(_face_px(padult, sf[face], S), W, H)
                fill = (~ok) & (ad[:, :, 3] > 0); src[fill] = ad[fill]; ok = ok | fill
            if not ok.any():
                left.append((r, key, face)); continue      # nothing in the pack for this face: original, recoloured below
            rgb = _fill_from_nearest(src[:, :, :3], ok)
            shape = close_holes(base_a) if memb else base_a > 0
            if shape.any():
                sums[0] += tgt[:, :, :3][shape].astype(float).sum(0); sums[1] += rgb[shape].astype(float).sum(0)
            tgt[:, :, :3] = rgb
            tgt[:, :, 3] = np.where(shape, 255, 0)
            FACES.setdefault(key, {})[face] = tgt.copy()
    if not overlay and left and sums[0].sum() > 0:
        ratio = _lum(sums[1]) / max(_lum(sums[0]), 1.0)     # how much the pack darkens overall (hue kept)
        for r, k2, f2 in left:
            tgt = _face_px(out, r, S); tgt[:, :, :3] = np.clip(tgt[:, :, :3] * ratio, 0, 255).astype(np.uint8)
            FACES.setdefault(k2, {})[f2] = tgt.copy()
    img = Image.fromarray(out).copy()
    if recolor is not None: img = _recolor(img, g0, *recolor)
    return img

MEMB_BOX = (218, 370, 288, 500)     # the pack paints its wing skin as triangles here (4x pixels)
def _membrane(pimg, W, H):
    p = pimg[MEMB_BOX[1]:MEMB_BOX[3], MEMB_BOX[0]:MEMB_BOX[2]].copy()
    ok = p[:, :, 3] > 0
    if not ok.any(): return None
    p[:, :, :3] = _fill_from_nearest(p[:, :, :3], ok); p[:, :, 3] = 255
    if (W > H) != (p.shape[1] > p.shape[0]): p = np.ascontiguousarray(np.rot90(p))
    return _resize(p, W, H)

def _pick(pimg, padult, sf, face, W, H, overlay):
    """same face of the pack cube when it fits; otherwise the pack cube's most painted face,
    turned so its long side runs like the target's (pack wings/fingers lie in other axes)"""
    def opaque(r):
        if r[2] <= 0 or r[3] <= 0: return 0
        src = padult if padult is not None else pimg
        return int((_face_px(src, r, S)[:, :, 3] > 0).sum())
    r = sf[face]
    tall = H > W
    if r[2] > 0 and r[3] > 0 and (overlay or (opaque(r) >= 0.5 * r[2] * r[3] * S * S and ((r[3] > r[2]) == tall or abs(r[3] - r[2]) <= 1 or abs(H - W) <= S))):
        return _resize(_face_px(pimg, r, S), W, H)
    if overlay: return None
    best = max(sf.values(), key=opaque)
    if opaque(best) == 0: return None
    p = _face_px(pimg, best, S)
    return _resize(np.ascontiguousarray(p), W, H)

SIDES = ('right', 'left', 'front', 'back')
def _family(pm, pn):
    """same-kind pack cubes, nearest number first (Neck2 -> Neck1, Neck3 ...)"""
    m = re.match(r'(.*?)(\d+)$', pn)
    if not m: return []
    base, i = m.group(1), int(m.group(2))
    fam = [(abs(int(re.match(r'.*?(\d+)$', k).group(1)) - i), k) for k in pm if re.match(re.escape(base) + r'\d+$', k) and k != pn]
    return [k for _, k in sorted(fam)]

def _pick2(pimg, padult, pm, pn, face, W, H, overlay):
    """pack faces covered by other parts are often left blank: then the same face of a sibling
    part (Neck2 -> Neck1), then the cube's other side faces; belly faces only stand in for bellies"""
    def opaque(r):
        if r[2] <= 0 or r[3] <= 0: return 0.0
        return float((_face_px(pimg, r, S)[:, :, 3] > 0).mean())
    tall = H > W
    def take(r):
        p = _face_px(pimg, r, S)
        # never turned: rows stay rows, so the light belly band stays at the bottom of side faces
        return _resize(np.ascontiguousarray(p), W, H)
    sf = uv.faces(pm[pn]['txOffset'], pm[pn]['dimensions'])
    if overlay:
        r = sf[face]; return _resize(_face_px(pimg, r, S), W, H) if r[2] > 0 and r[3] > 0 else None
    twin = {'right': 'left', 'left': 'right'}.get(face)
    cands = [sf[face]] + ([sf[twin]] if twin else [])
    for k in _family(pm, pn):
        fk = uv.faces(pm[k]['txOffset'], pm[k]['dimensions']); cands.append(fk[face])
        if twin: cands.append(fk[twin])
    if face in SIDES: cands += [sf[f] for f in SIDES if f != face] + [sf['top']]
    elif face == 'top': cands += [sf[f] for f in SIDES]
    else: cands += [sf[f] for f in SIDES]
    # a face painted all over first (the pack leaves half-painted faces where parts overlap,
    # and stretching what is there smears the light belly up the side); then partly painted ones
    pointy = pn.lower().startswith(('spike', 'horn', 'toe', 'claw', 'tailtip', 'teeth'))
    order = ([(cands[:1], 0.25)] if pointy else []) + [(cands, 0.97), (cands, 0.25)]
    for cl, need in order:
        for r in cl:
            if opaque(r) >= need: return take(r)
    return _pick(pimg, padult, sf, face, W, H, overlay)

def _lum(c): return 0.299 * c[..., 0] + 0.587 * c[..., 1] + 0.114 * c[..., 2]

def _recolor(img, g0, fire_g0, fire_orig, light_orig, fire_skin):
    """fire-pattern skin -> lightning colour, cube by cube"""
    a = np.array(img).astype(float)
    lo = np.array(light_orig.convert('RGBA').resize((256 * S, 128 * S), Image.NEAREST)).astype(float)
    fo = np.array(fire_orig.convert('RGBA').resize((256 * S, 128 * S), Image.NEAREST)).astype(float)
    fs = np.array(fire_skin).astype(float)
    def mean(arr, c):
        px = np.concatenate([_face_px(arr, r, S).reshape(-1, 4) for r in uv.faces(c['txOffset'], c['dimensions']).values() if r[2] > 0 and r[3] > 0])
        px = px[px[:, 3] > 0]
        return px[:, :3].mean(0) if len(px) else None
    # how much the pack darkens/lightens each fire part
    gl = []
    for n, c in fire_g0.items():
        m1, m2 = mean(fo, c), mean(fs, c)
        if m1 is not None and m2 is not None and _lum(m1) > 5: gl.append(_lum(m2) / _lum(m1))
    gk = float(np.median(gl)) if gl else 1.0
    def sat(c): return (c.max() - c.min()) / max(c.max(), 1.0)
    sl = []
    for n, c in fire_g0.items():
        m1, m2 = mean(fo, c), mean(fs, c)
        if m1 is not None and m2 is not None and sat(m1) > 0.1: sl.append(sat(m2) / sat(m1))
    sr = min(max(float(np.median(sl)) if sl else 1.0, 0.3), 1.0)
    done = set()
    for n, c in g0.items():
        key = (tuple(c['txOffset']), tuple(c['dimensions']))
        if key in done: continue
        done.add(key)
        tgt_mean = mean(lo, c); pat_mean = mean(a, c)
        if tgt_mean is None or pat_mean is None: continue
        k = gk
        if n in fire_g0:
            m1, m2 = mean(fo, fire_g0[n]), mean(fs, fire_g0[n])
            if m1 is not None and m2 is not None and _lum(m1) > 5: k = _lum(m2) / _lum(m1)
        k = min(max(k, 0.35), 1.4)
        pl = max(_lum(pat_mean), 1.0)
        recs = FACES.get(key, {})
        for fname, r in uv.faces(c['txOffset'], c['dimensions']).items():
            if r[2] <= 0 or r[3] <= 0: continue
            reg = _face_px(a, r, S)
            if fname in recs:
                rr = recs[fname].astype(float); rat = (_lum(rr[:, :, :3]) / pl)[..., None]
                srn0 = sr
                if n in fire_g0:
                    m1, m2 = mean(fo, fire_g0[n]), mean(fs, fire_g0[n])
                    if m1 is not None and m2 is not None and sat(m1) > 0.1: srn0 = min(max(sat(m2) / sat(m1), 0.3), 1.0)
                cc = tgt_mean * k; gg = _lum(cc); cc = gg + (cc - gg) * srn0
                rr[:, :, :3] = np.clip(cc * rat, 0, 255); recs[fname] = rr.astype(np.uint8)
            ratio = (_lum(reg[:, :, :3]) / pl)[..., None]
            srn = sr
            if n in fire_g0:
                m1, m2 = mean(fo, fire_g0[n]), mean(fs, fire_g0[n])
                if m1 is not None and m2 is not None and sat(m1) > 0.1: srn = min(max(sat(m2) / sat(m1), 0.3), 1.0)
            col = tgt_mean * k; g = _lum(col); col = g + (col - g) * srn
            reg[:, :, :3] = np.clip(col * ratio, 0, 255)
    return Image.fromarray(a.astype(np.uint8)).copy()
