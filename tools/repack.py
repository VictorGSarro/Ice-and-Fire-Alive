"""Allocate new UV islands for resized cubes and repaint textures."""
import numpy as np, uv
from PIL import Image

def all_cubes(model):
    out = []
    def w(cs):
        for c in cs: out.append(c); w(c.get('children', []))
    w(model['cubes']); return out

def rects(tx, dims):
    return [r for r in uv.faces(tx, dims).values() if r[2] > 0 and r[3] > 0]

def allocate(orig, new_dims_by_name, W=256, H=128, extras=()):
    """orig: original ground model. returns {name: newtx}"""
    cubes = all_cubes(orig)
    changed = {c['name'] for c in cubes if c['name'] in new_dims_by_name and list(new_dims_by_name[c['name']]) != list(c['dimensions'])}
    mask = np.zeros((H, W), bool)
    for c in cubes:
        if c['name'] in changed: continue
        for x, y, w, h in rects(c['txOffset'], c['dimensions']):
            mask[max(0,y)-1 if y>0 else 0:y+h+1, max(0,x)-1 if x>0 else 0:x+w+1] = True
    groups = {}   # share islands between cubes that shared before and have same new dims
    for c in cubes:
        if c['name'] in changed:
            groups.setdefault((tuple(c['txOffset']), tuple(c['dimensions']), tuple(new_dims_by_name[c['name']])), []).append(c['name'])
    for name, dtx, ddims, nd in extras:      # brand-new cubes painted from a donor cube
        groups.setdefault((tuple(dtx), tuple(ddims), tuple(nd)), []).append(name)
    # biggest first
    order = sorted(groups, key=lambda g: -(2*(g[2][0]+g[2][2]))*(g[2][1]+g[2][2]))
    newtx = {}
    for g in order:
        nd = g[2]; placed = False
        for y in range(0, H):
            for x in range(0, W):
                rs = rects((x, y), nd)
                if any(rx+rw > W or ry+rh > H for rx, ry, rw, rh in rs): continue
                if any(mask[ry:ry+rh, rx:rx+rw].any() for rx, ry, rw, rh in rs): continue
                for rx, ry, rw, rh in rs: mask[max(0,ry-1):ry+rh+1, max(0,rx-1):rx+rw+1] = True
                for n in groups[g]: newtx[n] = (x, y)
                placed = True; break
            if placed: break
        if not placed: raise RuntimeError(f'sem espaco para {groups[g]} {nd}')
    return newtx, groups

FACE_SRC = {}      # faces as the skin painted them (overlapping islands in the old layout)
KEEP_TOP = set()   # cube names whose side faces are cropped from the top when they get shorter

def paint(img, groups, newtx):
    src = img.copy(); S = img.size[0] // 256
    # clear nothing: new islands are in free space; just paste resampled faces
    for (otx, od, nd), names in groups.items():
        sf = uv.faces(otx, od); tf = uv.faces(newtx[names[0]], nd)
        for face, (x, y, w, h) in tf.items():
            if w <= 0 or h <= 0: continue
            sx, sy, sw, sh = sf[face]
            if sw <= 0 or sh <= 0: continue
            if face in ('right', 'front', 'left', 'back') and h < sh and KEEP_TOP & set(names):
                sh = h                                     # cut the bottom off instead of squashing
            rec = FACE_SRC.get((tuple(otx), tuple(od)), {}).get(face)
            if rec is not None and rec.shape[0] >= sh * S and rec.shape[1] == sw * S:
                patch = Image.fromarray(np.ascontiguousarray(rec[:sh * S])).resize((w*S, h*S), Image.NEAREST)
            else:
                patch = src.crop((sx*S, sy*S, (sx+sw)*S, (sy+sh)*S)).resize((w*S, h*S), Image.NEAREST)
            img.paste(patch, (x*S, y*S))
    return img
