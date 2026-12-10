"""the saddle painted on the fire mould -> saddle.png of the 3 types (face by face, resized to each type's cubes),
and the armour mould with that saddle on top (its rings darkened)
usage: python3 -I u1_saddle.py SELA ARMADURA OUT KITOUT"""
import sys, os
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np
from PIL import Image
from collections import Counter
import faces as F

SELA, ARM, OUT, KIT = sys.argv[1:5]
GRAY = np.array([128, 128, 128])
sela = np.array(Image.open(SELA).convert('RGBA'))
mask = (sela[..., 3] > 0) & ~(sela[..., :3] == GRAY).all(-1)
saddle = np.zeros_like(sela); saddle[mask] = sela[mask]
PRIO = ['BodyUpper', 'BodyLower', 'Neck1', 'Neck2', 'Neck3', 'Tail1', 'Tail2', 'ThighR', 'ThighL', 'armR1', 'armL1', 'LegR', 'LegL']
S = 2   # the saddle textures are 512x256 for a 256x128 UV

def assign(t):
    """each saddle pixel -> the face it belongs to (fire layout)"""
    R = F.rects(t, S, lambda n: not n.startswith('membrane'))
    own = {}
    ys, xs = np.nonzero(mask)
    for y, x in zip(ys, xs):
        cands = [k for k, (x0, y0, x1, y1) in R.items() if x0 <= x < x1 and y0 <= y < y1]
        if not cands: continue
        cands.sort(key=lambda k: (PRIO.index(k[0]) if k[0] in PRIO else 99, (R[k][2] - R[k][0]) * (R[k][3] - R[k][1])))
        own.setdefault(cands[0], []).append((y, x))
    return own, R

def resample(src, th, tw):
    sh, sw = src.shape[:2]; out = np.zeros((th, tw, 4), np.uint8)
    for ty in range(th):
        y0 = int(np.floor(ty * sh / th)); y1 = max(y0 + 1, int(np.ceil((ty + 1) * sh / th)))
        for tx in range(tw):
            x0 = int(np.floor(tx * sw / tw)); x1 = max(x0 + 1, int(np.ceil((tx + 1) * sw / tw)))
            reg = src[y0:y1, x0:x1].reshape(-1, 4); op = reg[reg[:, 3] > 0]
            if len(op) * 2 >= len(reg):
                c = Counter(map(tuple, op)).most_common(1)[0][0]; out[ty, tx] = c
    return out

own, RF = assign('firedragon')
missing = set()
for t in ('firedragon', 'icedragon', 'lightningdragon'):
    if t == 'firedragon': res = saddle.copy()
    else:
        RT = F.rects(t, S); res = np.zeros_like(saddle)
        for k, pts in own.items():
            if k not in RT: missing.add((t, k)); continue
            x0, y0, x1, y1 = RF[k]; layer = np.zeros((y1 - y0, x1 - x0, 4), np.uint8)
            for y, x in pts: layer[y - y0, x - x0] = saddle[y, x]
            a0, b0, a1, b1 = RT[k]
            r = resample(layer, b1 - b0, a1 - a0)
            blk = res[b0:b1, a0:a1]; m = r[..., 3] > 0; blk[m] = r[m]
    d = f'{OUT}/assets/iceandfire/textures/models/{t}'; os.makedirs(d, exist_ok=True)
    Image.fromarray(res).save(f'{d}/saddle.png', optimize=True)
print('faces', len(own), 'missing', missing)

# the armour mould with the saddle over it, rings dark
arm = np.array(Image.open(ARM).convert('RGBA'))
top = saddle.copy(); rgb = top[..., :3]
for a, b in (((0x95,) * 3, (0x41,) * 3), ((0x6d,) * 3, (0x27,) * 3)):
    m = mask & (rgb == a).all(-1); rgb[m] = b
arm[mask] = top[mask]
os.makedirs(KIT, exist_ok=True)
Image.fromarray(arm).save(f'{KIT}/molde_armadura.png', optimize=True)
Image.fromarray(mask.astype(np.uint8) * 255).save(f'{KIT}/.sela_mascara.png')
