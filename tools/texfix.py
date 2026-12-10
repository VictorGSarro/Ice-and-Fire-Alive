"""Small texture fixes: closed wing membranes, eye tint."""
import numpy as np
from PIL import Image
from scipy import ndimage
import uv, skins

def fill_membranes(img, model):
    """no see-through holes in the wing membranes: enclosed/small gaps closed, painted from neighbours"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA'))
    done = set()
    def w(cs):
        for c in cs:
            if c['name'].startswith('membrane'):
                key = (tuple(c['txOffset']), tuple(c['dimensions']))
                if key not in done:
                    done.add(key)
                    for x, y, ww, h in uv.faces(c['txOffset'], c['dimensions']).values():
                        if ww <= 0 or h <= 0: continue
                        reg = a[y * S:(y + h) * S, x * S:(x + ww) * S]
                        ok = reg[:, :, 3] > 0
                        if not ok.any(): continue
                        shape = skins.close_holes(reg[:, :, 3])
                        if not ok.all():
                            idx = ndimage.distance_transform_edt(~ok, return_distances=False, return_indices=True)
                            reg[:, :, :3] = reg[idx[0], idx[1], :3]
                        reg[:, :, 3] = np.where(shape, 255, 0)
            w(c.get('children', []))
    w(model['cubes'])
    return Image.fromarray(a).copy()

def tint(overlay, orig):
    """recolour an eye overlay to the mean colour of the original eye overlay"""
    o = np.array(orig.convert('RGBA')).astype(float); px = o[o[:, :, 3] > 0][:, :3]
    if not len(px): return overlay
    mean = px.mean(0)
    a = np.array(overlay).astype(float); m = a[:, :, 3] > 0
    if not m.any(): return overlay
    lum = 0.299 * a[..., 0] + 0.587 * a[..., 1] + 0.114 * a[..., 2]
    lm = max(lum[m].mean(), 1.0)
    a[m, :3] = np.clip(mean * (lum[m] / lm)[:, None], 0, 255)
    return Image.fromarray(a.astype(np.uint8)).copy()

def paint_horn_bases(img, model):
    """a horn piece left unpainted (it used to sit hidden inside the snout) while a piece further out
    on the same horn is shown would make the tip float: paint it like that piece"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA'))
    def rects(c): return [r for r in uv.faces(c['txOffset'], c['dimensions']).values() if r[2] > 0 and r[3] > 0]
    def regs(c): return [a[y * S:(y + h) * S, x * S:(x + ww) * S] for x, y, ww, h in rects(c)]
    def shown(c): return any((r[:, :, 3] > 0).any() for r in regs(c))
    def shown_below(c): return any(k['name'].startswith('Horn') and (shown(k) or shown_below(k)) for k in c.get('children', []))
    def donor(c):
        for k in c.get('children', []):
            if k['name'].startswith('Horn'):
                if shown(k): return k
                d = donor(k)
                if d is not None: return d
    def w(cs):
        for c in cs:
            if c['name'].startswith('Horn') and not shown(c) and shown_below(c):
                d = donor(c); px = np.concatenate([r.reshape(-1, 4) for r in regs(d)]); px = px[px[:, 3] > 0]
                col = np.median(px[:, :3], 0).astype(np.uint8)
                for r in regs(c): r[:, :, :3] = col; r[:, :, 3] = 255
            w(c.get('children', []))
    w(model['cubes'])
    return Image.fromarray(a).copy()

def fill_all(img, model):
    """every face of every visible part fully painted (teeth strips and wing outlines excepted):
    transparent texels on a part that is shown take the nearest painted colour"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA')); done = set()
    def w(cs):
        for c in cs:
            n = c['name']; key = (tuple(c['txOffset']), tuple(c['dimensions']))
            if key not in done and not n.startswith(('Teeth', 'membrane')):
                done.add(key)
                rs = [r for r in uv.faces(c['txOffset'], c['dimensions']).values() if r[2] > 0 and r[3] > 0]
                regs = [a[y * S:(y + h) * S, x * S:(x + ww) * S] for x, y, ww, h in rs]
                if regs and any((r[:, :, 3] > 0).any() for r in regs):
                    allp = np.concatenate([r.reshape(-1, 4) for r in regs]); allp = allp[allp[:, 3] > 0]
                    mean = allp[:, :3].mean(0).astype(np.uint8)
                    for reg in regs:
                        ok = reg[:, :, 3] > 0
                        if ok.all(): continue
                        if not ok.any(): reg[:, :, :3] = mean
                        else:
                            idx = ndimage.distance_transform_edt(~ok, return_distances=False, return_indices=True)
                            reg[:, :, :3] = reg[idx[0], idx[1], :3]
                        reg[:, :, 3] = 255
            w(c.get('children', []))
    w(model['cubes'])
    return Image.fromarray(a).copy()

CHAIN = ('Neck1', 'Neck2', 'Neck3', 'BodyLower', 'Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club', 'Head', 'HeadFront', 'Jaw')
POINTY = ('Horn', 'spike', 'spk', 'TailTipSpike', 'Toe', 'Claw')

def _lumv(p): return 0.299 * p[..., 0] + 0.587 * p[..., 1] + 0.114 * p[..., 2]

def harmonize(img, model):
    """neck, tail and head painted in the same tones as the chest (BodyUpper): every face is matched to
    the chest face of the same role (back/top, sides, belly), keeping its own pattern; light specks on the
    back of neck and tail are darkened to the spine colour (as in the hand-fixed red_5)"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA')).astype(float)
    nm = {}
    def w(cs):
        for c in cs: nm.setdefault(c['name'], c); w(c.get('children', []))
    w(model['cubes'])
    if 'BodyUpper' not in nm: return img
    def faces(c): return {k: r for k, r in uv.faces(c['txOffset'], c['dimensions']).items() if r[2] > 0 and r[3] > 0}
    def px(r): x, y, ww, h = r; return a[y * S:(y + h) * S, x * S:(x + ww) * S]
    role = lambda f: 'top' if f == 'top' else ('bottom' if f == 'bottom' else 'side')
    bf = faces(nm['BodyUpper']); ref = {}
    for f, r in bf.items():
        p = px(r); p = p[p[:, :, 3] > 0][:, :3]
        if len(p): ref.setdefault(role(f), []).append(p)
    ref = {k: np.concatenate(v) for k, v in ref.items()}
    if 'top' not in ref: return img
    top_thr = np.percentile(_lumv(ref['top']), 85) * 1.25 + 4
    done = set()
    for n in CHAIN:
        c = nm.get(n)
        if c is None: continue
        key = (tuple(c['txOffset']), tuple(c['dimensions']))
        if key in done: continue
        done.add(key)
        for f, r in faces(c).items():
            if n == 'Jaw' and f == 'top': continue           # inside of the mouth
            rr = role(f)
            if rr not in ref: continue
            reg = px(r); ok = reg[:, :, 3] > 0
            if ok.sum() < 4: continue
            p = reg[ok][:, :3]; mu, sd = p.mean(0), p.std(0) + 1e-3
            R = ref[rr]; mr, sr = R.mean(0), R.std(0) + 1e-3
            k = np.clip(sr / sd, 0.5, 2.0)
            q = np.clip((reg[:, :, :3] - mu) * k + mr, 0, 255)
            reg[:, :, :3] = np.where(ok[..., None], q, reg[:, :, :3])
            if rr == 'top' and n in ('Neck1', 'Neck2', 'Neck3', 'Head'):
                # as in the hand-fixed red_5 / electric_5: the back of the neck and head is one dark tone
                L = _lumv(reg[:, :, :3]); thr = np.percentile(L[ok], 40) + 3
                dark = ok & (L <= thr); light = ok & (L > thr)
                if dark.any() and light.any(): reg[light, :3] = np.median(reg[dark][:, :3], 0)
            if rr == 'top' and n not in ('Head', 'HeadFront', 'Jaw'):
                light = ok & (_lumv(reg[:, :, :3]) > top_thr)
                good = ok & ~light
                if light.any() and good.any():
                    idx = ndimage.distance_transform_edt(~good, return_distances=False, return_indices=True)
                    reg[light, :3] = reg[idx[0], idx[1], :3][light]
    return Image.fromarray(a.astype(np.uint8)).copy()

def pointy_clean(img, model):
    """horns, spikes and claws in one material: texels far from the part's own colour (body red that
    leaked onto horn tips, etc.) take the nearest texel of the part's colour (as in the hand-fixed red_5)"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA')).astype(float); done = set()
    fam = lambda n: 'Horn' if n.startswith('Horn') else ('spike' if n.startswith(('spike', 'spk', 'TailTip')) else n.rstrip('0123456789.LR'))
    pools = {}
    def collect(cs):
        for c in cs:
            n = c['name']
            if n.startswith(POINTY):
                for x, y, ww, h in [r for r in uv.faces(c['txOffset'], c['dimensions']).values() if r[2] > 0 and r[3] > 0]:
                    p = a[y * S:(y + h) * S, x * S:(x + ww) * S].reshape(-1, 4); pools.setdefault(fam(n), []).append(p[p[:, 3] > 0][:, :3])
            collect(c.get('children', []))
    collect(model['cubes'])
    # body colour (chest) - texels of that colour on a horn/spike are leaks from the body skin
    bu = None
    def fb(cs):
        nonlocal bu
        for c in cs:
            if c['name'] == 'BodyUpper' and bu is None:
                ps = [a[y * S:(y + h) * S, x * S:(x + ww) * S].reshape(-1, 4) for x, y, ww, h in uv.faces(c['txOffset'], c['dimensions']).values() if ww > 0 and h > 0]
                p = np.concatenate(ps); bu = p[p[:, 3] > 0][:, :3].mean(0)
            fb(c.get('children', []))
    fb(model['cubes'])
    MED = {}
    for k, v in pools.items():
        P = np.concatenate(v)
        if len(P) < 4: continue
        MED[k] = np.median(P, 0)
    def w(cs):
        for c in cs:
            n = c['name']; key = (tuple(c['txOffset']), tuple(c['dimensions']))
            if n.startswith(POINTY) and key not in done and fam(n) in MED:
                done.add(key)
                rs = [r for r in uv.faces(*key).values() if r[2] > 0 and r[3] > 0]
                regs = [a[y * S:(y + h) * S, x * S:(x + ww) * S] for x, y, ww, h in rs]
                allp = np.concatenate([g.reshape(-1, 4) for g in regs]); allp = allp[allp[:, 3] > 0][:, :3]
                if len(allp) >= 1:
                    med = MED[fam(n)]                   # one material for all horns, all spikes, ...
                    thr = 35.0
                    for reg in regs:
                        ok = reg[:, :, 3] > 0
                        if not ok.any(): continue
                        bad = ok & (np.sqrt(((reg[:, :, :3] - med) ** 2).sum(2)) > thr)
                        if not bad.any(): continue
                        good = ok & ~bad
                        if good.any():
                            idx = ndimage.distance_transform_edt(~good, return_distances=False, return_indices=True)
                            reg[bad, :3] = reg[idx[0], idx[1], :3][bad]
                        else:
                            reg[bad, :3] = med
            w(c.get('children', []))
    w(model['cubes'])
    return Image.fromarray(a.astype(np.uint8)).copy()

def face_like_body(img, model, parts=('Head', 'HeadFront', 'Jaw'), src_name='Neck3'):
    """head skin with the same scales as the neck: every head face is rebuilt from the neck face of
    the same role (rows stretched so the dark-back / light-throat shading stays, columns tiled at
    the same scale size); eyes, nostrils and other details of the head are kept on top"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA')).astype(float)
    nm = {}
    def w(cs):
        for c in cs: nm.setdefault(c['name'], c); w(c.get('children', []))
    w(model['cubes'])
    src = nm.get(src_name)
    if src is None: return img
    def faces(c): return {k: r for k, r in uv.faces(c['txOffset'], c['dimensions']).items() if r[2] > 0 and r[3] > 0}
    def px(r): x, y, ww, h = r; return a[y * S:(y + h) * S, x * S:(x + ww) * S]
    sf = faces(src)
    role_src = {'top': sf.get('top'), 'bottom': sf.get('bottom'), 'side': sf.get('right')}
    for n in parts:
        c = nm.get(n)
        if c is None: continue
        for f, r in faces(c).items():
            if n == 'Jaw' and f == 'top': continue
            rr = 'top' if f == 'top' else ('bottom' if f == 'bottom' else 'side')
            s_r = role_src.get(rr)
            if s_r is None: continue
            reg = px(r); sp = px(s_r).copy()
            H, W = reg.shape[:2]; sh, sw = sp.shape[:2]
            rows = np.minimum((np.arange(H) * sh / H).astype(int), sh - 1)
            cols = np.arange(W) % sw
            new = sp[rows][:, cols]
            ok = reg[:, :, 3] > 0
            if not ok.any(): continue
            lum = _lumv(reg[:, :, :3]); med = np.median(lum[ok])
            chroma = reg[:, :, :3].max(2) - reg[:, :, :3].min(2); cmed = np.median(chroma[ok])
            detail = ok & ((np.abs(lum - med) > 28) | (chroma > cmed + 35))
            out = np.where(detail[..., None], reg[:, :, :3], new[:, :, :3])
            reg[:, :, :3] = np.where(ok[..., None], out, reg[:, :, :3])
    return Image.fromarray(a.astype(np.uint8)).copy()


CLAW_REF = '/home/claude/priv/user/electric_5_user.png'
_claw = {}
def claws_like_lightning(img, model, light_model):
    """foot claws (the toe tips) in the claw material of the hand-checked electric_5"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA'))
    if 'ref' not in _claw:
        r = np.array(Image.open(CLAW_REF).convert('RGBA')); rs = r.shape[1] // 256
        def find(cs):
            for c in cs:
                if c['name'] == 'ToeR1.1': return c
                f = find(c.get('children', []))
                if f: return f
        c = find(light_model['cubes'])
        _claw['ref'] = {k: r[y * rs:(y + h) * rs, x * rs:(x + w) * rs].copy() for k, (x, y, w, h) in uv.faces(c['txOffset'], c['dimensions']).items() if w > 0 and h > 0}
    ref = _claw['ref']; done = set()
    def w(cs):
        for c in cs:
            n = c['name']; key = (tuple(c['txOffset']), tuple(c['dimensions']))
            if n.startswith('Toe') and n.endswith('.1') and key not in done:
                done.add(key)
                for k, (x, y, ww, h) in uv.faces(*key).items():
                    if ww <= 0 or h <= 0 or k not in ref: continue
                    reg = a[y * S:(y + h) * S, x * S:(x + ww) * S]
                    if not (reg[:, :, 3] > 0).any(): continue
                    reg[:] = np.array(Image.fromarray(ref[k]).resize((ww * S, h * S), Image.NEAREST))
            w(c.get('children', []))
    w(model['cubes'])
    return Image.fromarray(a).copy()

TAIL = ('Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club')

def tail_from_fire(img, model, fire_img, fire_model):
    """tail skin copied from the fire dragon (same age) and recoloured to this dragon's own body tones:
    each tail face takes the fire tail face's pattern (shading kept), coloured like this dragon's chest face
    of the same role"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA')).astype(float)
    fa = np.array(fire_img.convert('RGBA')).astype(float); FS = fa.shape[1] // 256
    def named(m):
        nm = {}
        def w(cs):
            for c in cs: nm.setdefault(c['name'], c); w(c.get('children', []))
        w(m['cubes']); return nm
    nm, fn = named(model), named(fire_model)
    role = lambda f: 'top' if f == 'top' else ('bottom' if f == 'bottom' else 'side')
    def faces(c): return {k: r for k, r in uv.faces(c['txOffset'], c['dimensions']).items() if r[2] > 0 and r[3] > 0}
    ref = {}
    for f, (x, y, ww, h) in faces(nm['BodyUpper']).items():
        p = a[y * S:(y + h) * S, x * S:(x + ww) * S]; p = p[p[:, :, 3] > 0][:, :3]
        if len(p): ref.setdefault(role(f), []).append(p)
    ref = {k: np.concatenate(v).mean(0) for k, v in ref.items()}
    for n in TAIL:
        if n not in nm or n not in fn: continue
        tf, sf = faces(nm[n]), faces(fn[n])
        for f, (x, y, ww, h) in tf.items():
            if f not in sf or role(f) not in ref: continue
            sx, sy, sw, sh = sf[f]
            src = fa[sy * FS:(sy + sh) * FS, sx * FS:(sx + sw) * FS]
            reg = a[y * S:(y + h) * S, x * S:(x + ww) * S]
            H, W = reg.shape[:2]
            rows = np.minimum((np.arange(H) * src.shape[0] / H).astype(int), src.shape[0] - 1)
            cols = np.minimum((np.arange(W) * src.shape[1] / W).astype(int), src.shape[1] - 1)
            s2 = src[rows][:, cols]
            ok = (reg[:, :, 3] > 0) & (s2[:, :, 3] > 0)
            if not ok.any(): continue
            L = _lumv(s2[:, :, :3]); lm = max(L[ok].mean(), 1.0)
            col = np.clip(ref[role(f)][None, None, :] * (L / lm)[..., None], 0, 255)
            reg[:, :, :3] = np.where(ok[..., None], col, reg[:, :, :3])
    return Image.fromarray(a.astype(np.uint8)).copy()


ICE_HORN_REF = '/home/claude/priv/user/blue_5_user.png'
_ihr = {}
def horns_from_ref(img, model, ref_path=ICE_HORN_REF):
    """horns painted as in the hand-fixed blue_5 (grey horn all the way to the tip); only where the
    horn piece is shown in this texture (age stays as it is)"""
    S = img.size[0] // 256; a = np.array(img.convert('RGBA'))
    if ref_path not in _ihr: _ihr[ref_path] = np.array(Image.open(ref_path).convert('RGBA'))
    r = _ihr[ref_path]; RS = r.shape[1] // 256; done = set()
    def w(cs):
        for c in cs:
            key = (tuple(c['txOffset']), tuple(c['dimensions']))
            if c['name'].startswith('Horn') and not c['name'].startswith('HornNub') and key not in done:
                done.add(key)
                for x, y, ww, h in uv.faces(*key).values():
                    if ww <= 0 or h <= 0: continue
                    reg = a[y * S:(y + h) * S, x * S:(x + ww) * S]
                    src = r[y * RS:(y + h) * RS, x * RS:(x + ww) * RS]
                    src = np.array(Image.fromarray(src).resize((ww * S, h * S), Image.NEAREST))
                    m = (reg[:, :, 3] > 0) & (src[:, :, 3] > 0)
                    reg[m, :3] = src[m, :3]
            w(c.get('children', []))
    w(model['cubes'])
    return Image.fromarray(a).copy()

def skeleton_spikes(img, model):
    """on the skeleton skins the spikes are bone like the rest (they came out dark): recoloured to the
    skeleton's own bone tone, keeping their shading"""
    import spikeages
    S = img.size[0] // 256; a = np.array(img.convert('RGBA')).astype(float)
    spk, rest = [], []
    def w(cs):
        for c in cs:
            n = c['name']; m = spikeages.SUF.search(n)
            is_s = spikeages.is_spike(n) or (m and spikeages.is_spike(n[:m.start()]))
            for x, y, ww, h in uv.faces(c['txOffset'], c['dimensions']).values():
                if ww > 0 and h > 0: (spk if is_s else rest).append((x, y, ww, h))
            w(c.get('children', []))
    w(model['cubes'])
    px = np.concatenate([a[y * S:(y + h) * S, x * S:(x + ww) * S].reshape(-1, 4) for x, y, ww, h in rest])
    px = px[px[:, 3] > 0][:, :3]
    if not len(px): return img
    L = _lumv(px); bone = np.median(px[L > np.percentile(L, 50)], 0)        # the light bone colour
    for x, y, ww, h in spk:
        reg = a[y * S:(y + h) * S, x * S:(x + ww) * S]; ok = reg[:, :, 3] > 0
        if not ok.any(): continue
        l = _lumv(reg[:, :, :3]); lm = max(l[ok].mean(), 1.0)
        reg[:, :, :3] = np.where(ok[..., None], np.clip(bone * (0.75 + 0.25 * l / lm)[..., None], 0, 255), reg[:, :, :3])
    return Image.fromarray(a.astype(np.uint8)).copy()
