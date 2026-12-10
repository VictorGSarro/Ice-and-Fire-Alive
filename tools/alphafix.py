"""Restore the original Ice and Fire cut-out shapes after the GoT texture pipeline:
 - claws (wing claws ClawX, ClawX2, ClawX3 and toes ToeXn, ToeXn.1): original alpha mask (curved hooks)
 - wing membranes: original triangle shape, scaled per face to the bigger GoT membranes; new pixels take the nearest GoT colour
usage: python3 -I alphafix.py ORIG.jar IN.jar OUT.jar"""
import sys, io, re, json, zipfile
import numpy as np
from PIL import Image
from scipy import ndimage

ORIG, IN, OUT = sys.argv[1:4]
CLAWS_ONLY = '--claws-only' in sys.argv   # leave the wing membranes exactly as they are
TYPES = {'firedragon': 'firedragon_ground', 'icedragon': 'icedragon_ground', 'lightningdragon': 'lightningdragon_ground'}
CLAW = re.compile(r'^(Claw[RL]\d?|Toe[RL]\d(\.1)?)$')
MEMB = re.compile(r'^membrane[RL]\d$')
FULL = re.compile(r'^membrane[RL]6$')   # armpit membrane: solid, closes the gap next to the body in flight

def cubes(z, path):
    m = json.loads(zipfile.ZipFile(io.BytesIO(z.read(path))).read('model.json'))
    out = {}
    def w(cs):
        for c in cs: out[c['name']] = c; w(c.get('children', []))
    w(m['cubes']); return m['textureWidth'], out

zo, zi = zipfile.ZipFile(ORIG), zipfile.ZipFile(IN)
plan = {}
for t, tb in TYPES.items():
    p = f'assets/iceandfire/models/tabula/{t}/{tb}.tbl'
    plan[t] = (cubes(zo, p), cubes(zi, p))

def rgba(b): return np.array(Image.open(io.BytesIO(b)).convert('RGBA'))

def fix(t, name, data):
    (wo, co), (wg, cg) = plan[t]
    g = rgba(data); Sg = g.shape[1] / wg
    op = f'assets/iceandfire/textures/models/{t}/{name}'
    if op not in zo.namelist():
        base = sorted(n for n in zo.namelist() if n.startswith(f'assets/iceandfire/textures/models/{t}/') and re.search(r'_5\.png$', n))
        op = base[0]
    o = rgba(zo.read(op)); So = o.shape[1] / wo
    n = 0
    for cn, c in cg.items():
        if cn not in co: continue
        oc = co[cn]
        if CLAW.match(cn):
            u, v = c['txOffset']; dx, dy, dz = c['dimensions']
            uo, vo = oc['txOffset']
            W, H = 2 * dz + 2 * dx, dz + dy
            ys, xs = slice(int(v * Sg), int((v + H) * Sg)), slice(int(u * Sg), int((u + W) * Sg))
            om = o[int(vo * So):int((vo + H) * So), int(uo * So):int((uo + W) * So), 3]
            if om.size == 0: continue
            mask = np.array(Image.fromarray(om).resize((g[ys, xs].shape[1], g[ys, xs].shape[0]), Image.NEAREST))
            g[ys, xs, 3] = np.where(mask < 128, 0, g[ys, xs, 3]); n += 1
        elif MEMB.match(cn) and not CLAWS_ONLY:
            u, v = c['txOffset']; dx, dy, dz = c['dimensions']
            uo, vo = oc['txOffset']; dxo, dyo, dzo = oc['dimensions']
            for (fx, fw, fxo, fwo) in [(u, dz, uo, dzo), (u + dz + dx, dz, uo + dzo + dxo, dzo)]:   # R and L faces
                ys, xs = slice(int((v + dz) * Sg), int((v + dz + dy) * Sg)), slice(int(fx * Sg), int((fx + fw) * Sg))
                om = o[int((vo + dzo) * So):int((vo + dzo + dyo) * So), int(fxo * So):int((fxo + fwo) * So), 3]
                reg = g[ys, xs]
                if om.size == 0 or reg.size == 0: continue
                mask = np.array(Image.fromarray(om).resize((reg.shape[1], reg.shape[0]), Image.NEAREST)) >= 128
                if FULL.match(cn) and fx == u: mask[:] = True
                have = reg[..., 3] >= 128
                if have.any():
                    _, (iy, ix) = ndimage.distance_transform_edt(~have, return_indices=True)
                    fill = reg[iy, ix]
                    reg[...] = np.where(mask[..., None], np.where(have[..., None], reg, fill), 0)
                    reg[..., 3] = np.where(mask, 255, 0)
                else:
                    reg[..., 3] = 0
                g[ys, xs] = reg
            n += 1
    out = io.BytesIO(); Image.fromarray(g).save(out, 'PNG', optimize=True); return out.getvalue(), n

skip = re.compile(r'(armor_|_eyes|male_|better_|empty)')
done = 0
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as zout:
    for info in zi.infolist():
        data = zi.read(info.filename)
        m = re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/([^/]+\.png)$', info.filename)
        if m and not skip.search(m.group(2)):
            data, n = fix(m.group(1), m.group(2), data); done += 1
        zi2 = zipfile.ZipInfo(info.filename, date_time=info.date_time); zi2.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi2, data)
print('texturas corrigidas:', done)
