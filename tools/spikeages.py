"""Every spike gets 5 models, one per age stage: the full spike (stage 5) plus 4 shorter copies
(stages 1-4) at the same pivot and angle, each with its own fully painted UV island. A stage texture
shows only the model of its stage and erases the other four. Non-stage textures show stage 5."""
import copy, re, hashlib
import numpy as np
from PIL import Image
import uv

FRAC = {1: 0.2, 2: 0.3, 3: 0.45, 4: 0.6}          # length of each age model, as a share of the adult spike
SUF = re.compile(r'_a([1-4])$')

def is_spike(n):
    return n.startswith(('spike', 'spk', 'TailTipSpike')) and not SUF.search(n)

def _walk(cs, fn, parent=None):
    for c in cs:
        fn(c, parent); _walk(c.get('children', []), fn, c)

def _rects(tx, dims):
    return [r for r in uv.faces(tx, dims).values() if r[2] > 0 and r[3] > 0]

def plan(model, W=256, H=128):
    """returns CP {spike name: [(k, dims, offset, tx)]}, GROUPS {(newdims, k): (src_tx, src_dims, newtx)}"""
    spikes = []
    _walk(model['cubes'], lambda c, p: spikes.append(c) if is_spike(c['name']) else None)
    mask = np.zeros((H, W), bool)
    def used(c, p):
        for x, y, w, h in _rects(c['txOffset'], c['dimensions']):
            mask[max(0, y - 1):y + h + 1, max(0, x - 1):x + w + 1] = True
    _walk(model['cubes'], used)
    CP, GROUPS = {}, {}
    for c in spikes:
        w0, h0, L0 = [int(round(v)) for v in c['dimensions']]
        lst = []
        for k in (1, 2, 3, 4):
            L = max(1, int(round(L0 * FRAC[k])))
            w = w0 if L >= 3 else 1; h = h0 if L >= 3 else 1
            off = [c['offset'][0] + (w0 - w) / 2.0, c['offset'][1] + (h0 - h) / 2.0, c['offset'][2]]
            key = ((w, h, L), k)
            GROUPS.setdefault(key, [tuple(c['txOffset']), (w0, h0, L0), None])
            lst.append((k, (w, h, L), off, key))
        CP[c['name']] = lst
    # pack the new islands, biggest first, into free texture space
    for key in sorted(GROUPS, key=lambda g: -(2 * (g[0][0] + g[0][2])) * (g[0][1] + g[0][2])):
        nd = key[0]; placed = False
        for y in range(H):
            for x in range(W):
                rs = _rects((x, y), nd)
                if any(rx + rw > W or ry + rh > H for rx, ry, rw, rh in rs): continue
                if any(mask[ry:ry + rh, rx:rx + rw].any() for rx, ry, rw, rh in rs): continue
                for rx, ry, rw, rh in rs: mask[max(0, ry - 1):ry + rh + 1, max(0, rx - 1):rx + rw + 1] = True
                GROUPS[key][2] = (x, y); placed = True; break
            if placed: break
        if not placed: raise RuntimeError(f'sem espaco de textura para espinho {key}')
    CP = {n: [(k, d, off, GROUPS[key][2]) for k, d, off, key in lst] for n, lst in CP.items()}
    return CP, GROUPS

def add_copies(model, CP):
    """insert the 4 younger models next to every spike (uses this pose's pivot and angle)"""
    def ins(cs):
        out = []
        for c in cs:
            if c.get('children'): c['children'] = ins(c['children'])
            out.append(c)
            if c['name'] in CP:
                for k, d, off, tx in CP[c['name']]:
                    n = copy.deepcopy(c); n['children'] = []
                    n['name'] = f"{c['name']}_a{k}"; n['dimensions'] = list(d); n['offset'] = list(off); n['txOffset'] = list(tx)
                    n['identifier'] = hashlib.md5(n['name'].encode()).hexdigest()[:20]
                    out.append(n)
        return out
    model['cubes'] = ins(model['cubes']); return model

def paint(img, GROUPS):
    """paint every age island from its adult spike island in the same texture (faces resampled)"""
    S = img.size[0] // 256; src = img.copy()
    for (nd, k), (stx, sd, ntx) in GROUPS.items():
        sf = uv.faces(stx, sd); tf = uv.faces(ntx, nd)
        for face, (x, y, w, h) in tf.items():
            if w <= 0 or h <= 0: continue
            sx, sy, sw, sh = sf[face]
            if sw <= 0 or sh <= 0: continue
            img.paste(src.crop((sx * S, sy * S, (sx + sw) * S, (sy + sh) * S)).resize((w * S, h * S), Image.NEAREST), (x * S, y * S))
    return img

def spike_islands(model):
    """{(tx, dims): slot} for every spike model (slot 5 = adult)"""
    out = {}
    def f(c, p):
        n = c['name']
        m = SUF.search(n)
        if is_spike(n) or (m and is_spike(n[:m.start()])):
            out[(tuple(c['txOffset']), tuple(int(round(v)) for v in c['dimensions']))] = int(m.group(1)) if m else 5
    _walk(model['cubes'], f); return out

def _clear_island(a, tx, dims, S):
    for x, y, w, h in _rects(tx, dims):
        a[y * S:(y + h) * S, x * S:(x + w) * S] = 0

def show_stage(img, isl, stage):
    """keep only the spike models of this stage visible"""
    S = img.size[0] // 256; a = np.array(img)
    for (tx, d), slot in isl.items():
        if slot != stage: _clear_island(a, tx, d, S)
    return Image.fromarray(a).copy()

def fill_opaque(img, isl, faces_only=True):
    """every face of every spike model fully painted: transparent texels take the nearest painted colour"""
    from scipy import ndimage
    S = img.size[0] // 256; a = np.array(img)
    for (tx, d), slot in isl.items():
        rs = _rects(tx, d)
        allpx = [a[y * S:(y + h) * S, x * S:(x + w) * S] for x, y, w, h in rs]
        ref = np.concatenate([p.reshape(-1, 4) for p in allpx])
        ref = ref[ref[:, 3] > 0]
        mean = ref[:, :3].mean(0).astype(np.uint8) if len(ref) else None
        for x, y, w, h in rs:
            reg = a[y * S:(y + h) * S, x * S:(x + w) * S]
            hole = reg[:, :, 3] == 0
            if not hole.any(): continue
            if hole.all():
                if mean is None: continue
                reg[:, :, :3] = mean; reg[:, :, 3] = 255; continue
            idx = ndimage.distance_transform_edt(hole, return_distances=False, return_indices=True)
            reg[:] = reg[idx[0], idx[1]]; reg[:, :, 3] = 255
    return Image.fromarray(a).copy()
