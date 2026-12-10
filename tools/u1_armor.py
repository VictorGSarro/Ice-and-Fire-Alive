"""the armour painted on the fire mould (iron, material 1) -> armor_<piece>_<1..8>.png of the 3 types.
pieces split by where they were (new paint goes to the piece of its cube); the other materials recoloured from
how Ice and Fire's own materials differ from iron; the saddle on top (rings dark); ice / lightning face by face.
usage: python3 -I u1_armor.py ARMADURA SELA OUT SADDLES(dir with assets/.../<type>/saddle.png)"""
import sys, os, re
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np
from PIL import Image
from collections import Counter, defaultdict
import faces as F

ARM, SELA, OUT, SAD = sys.argv[1:5]
S = 2; P = ['head', 'neck', 'body', 'tail']; GRAY = np.array([128, 128, 128])
user = np.array(Image.open(ARM).convert('RGBA')); sela = np.array(Image.open(SELA).convert('RGBA'))
paint = (user[..., 3] > 0) & ~(user[..., :3] == GRAY).all(-1)
smask = (sela[..., 3] > 0) & ~(sela[..., :3] == GRAY).all(-1)

def piece_of_name(n):
    if re.match(r'^(Head|Jaw|Horn|Teeth|Nose|Eye|Ear|Brow|Cheek|Mouth|Tongue|HeadFront)', n): return 'head'
    if n.startswith('Neck') or n.startswith('spkNeck'): return 'neck'
    if n.startswith(('Tail', 'Club', 'spkTail', 'TailTip', 'spikeClub', 'TailFin')): return 'tail'
    return 'body'

def faces_at(R, y, x):
    c = [k for k, (x0, y0, x1, y1) in R.items() if x0 <= x < x1 and y0 <= y < y1]
    c.sort(key=lambda k: (R[k][2] - R[k][0]) * (R[k][3] - R[k][1]))
    return c

RF = F.rects('firedragon', S, lambda n: not n.startswith('membrane'))
orig = {p: np.array(F.png('firedragon', f'armor_{p}_1.png')) for p in P}
# cube -> piece, by where the original iron was
votes = defaultdict(Counter)
for p in P:
    for k, (x0, y0, x1, y1) in RF.items():
        n = (orig[p][y0:y1, x0:x1, 3] > 0).sum()
        if n: votes[k[0]][p] += n
def cube_piece(n): return votes[n].most_common(1)[0][0] if votes[n] else piece_of_name(n)

# 1. split the painting into pieces (fire, iron)
fire1 = {p: np.zeros_like(user) for p in P}
ys, xs = np.nonzero(paint)
lost = 0
for y, x in zip(ys, xs):
    was = [p for p in P if orig[p][y, x, 3] > 0]
    if not was:
        fc = faces_at(RF, y, x)
        if not fc: lost += 1; continue
        was = [cube_piece(fc[0][0])]
    for p in was: fire1[p][y, x] = user[y, x]
print('split', {p: int((fire1[p][..., 3] > 0).sum()) for p in P}, 'outside faces', lost)

# 2. the other materials: iron colour -> material colour, as Ice and Fire's own textures pair them
def lut(t, p, k):
    a = np.array(F.png(t, f'armor_{p}_1.png')); b = np.array(F.png(t, f'armor_{p}_{k}.png'))
    m = (a[..., 3] > 0) & (b[..., 3] > 0); d = defaultdict(Counter)
    for ca, cb in zip(map(tuple, a[m][:, :3]), map(tuple, b[m][:, :3])): d[ca][cb] += 1
    return {ca: np.array(c.most_common(1)[0][0]) for ca, c in d.items()}
LUTS = {}
for p in P:
    for k in range(2, 9):
        L = {}
        for t in ('firedragon', 'icedragon', 'lightningdragon'):
            for ca, cb in lut(t, p, k).items(): L.setdefault(ca, cb)
        # every piece's pairs help the others (a colour the iron head lacks may be in the iron body)
        LUTS[(p, k)] = L
for k in range(2, 9):
    allL = {}
    for p in P: allL.update({c: v for c, v in LUTS[(p, k)].items() if c not in allL})
    for p in P:
        for c, v in allL.items(): LUTS[(p, k)].setdefault(c, v)

def lum(c): return float(np.dot(c, [0.299, 0.587, 0.114]))
def recolour(img, p, k):
    L = LUTS[(p, k)]; keys = np.array(list(L.keys()), float); vals = np.array(list(L.values()), float)
    grays = [i for i, c in enumerate(keys) if np.ptp(c) < 6]
    out = img.copy(); m = img[..., 3] > 0
    cache = {}
    for y, x in zip(*np.nonzero(m)):
        c = tuple(int(v) for v in img[y, x, :3])
        if c not in cache:
            if c in L: r = L[c]
            else:
                cf = np.array(c, float); dist = np.abs(keys - cf).sum(1); i = int(np.argmin(dist))
                if np.ptp(cf) < 6 and grays:          # a grey the iron did not use: between the nearest greys
                    g = sorted(grays, key=lambda j: lum(keys[j]))
                    lums = [lum(keys[j]) for j in g]; l = lum(cf)
                    j = int(np.clip(np.searchsorted(lums, l), 1, len(g) - 1))
                    a_, b_ = g[j - 1], g[j]; w = 0 if lums[j] == lums[j - 1] else np.clip((l - lums[j - 1]) / (lums[j] - lums[j - 1]), 0, 1)
                    r = vals[a_] * (1 - w) + vals[b_] * w
                else: r = vals[i] + (cf - keys[i]) * 0.5
            cache[c] = np.clip(r, 0, 255).astype(np.uint8)
        out[y, x, :3] = cache[c]
    return out

# saddle over the armour: rings dark; on the body piece always, on another piece where that piece covers it
def saddle_top(t):
    top = np.array(Image.open(f'{SAD}/assets/iceandfire/textures/models/{t}/saddle.png').convert('RGBA'))
    sm = top[..., 3] > 0; rgb = top[..., :3]
    for a, b in (((0x95,) * 3, (0x41,) * 3), ((0x6d,) * 3, (0x27,) * 3)):
        rgb[sm & (rgb == a).all(-1)] = b
    return top, sm
def with_saddle(img, p, t):
    top, sm = saddle_top(t); o = img.copy()
    m = sm if p == 'body' else sm & (img[..., 3] > 0)
    o[m] = top[m]; return o

fire = {}
for p in P:
    fire[(p, 1)] = fire1[p]
    for k in range(2, 9): fire[(p, k)] = recolour(fire1[p], p, k)

# 3. ice / lightning: face by face, resized to their cubes
def resample(src, th, tw):
    sh, sw = src.shape[:2]; out = np.zeros((th, tw, 4), np.uint8)
    for ty in range(th):
        y0 = int(np.floor(ty * sh / th)); y1 = max(y0 + 1, int(np.ceil((ty + 1) * sh / th)))
        for tx in range(tw):
            x0 = int(np.floor(tx * sw / tw)); x1 = max(x0 + 1, int(np.ceil((tx + 1) * sw / tw)))
            reg = src[y0:y1, x0:x1].reshape(-1, 4); op = reg[reg[:, 3] > 0]
            if len(op) * 2 >= len(reg): out[ty, tx] = Counter(map(tuple, op)).most_common(1)[0][0]
    return out
def transfer(img, t, extra):
    RT = F.rects(t, S, lambda n: not n.startswith('membrane')); out = np.zeros_like(img)
    done = set()
    for k, (x0, y0, x1, y1) in RF.items():
        if k not in RT: continue
        blk = img[y0:y1, x0:x1]
        if not (blk[..., 3] > 0).any(): continue
        a0, b0, a1, b1 = RT[k]; key = (a0, b0, a1, b1)
        if key in done: continue
        done.add(key)
        r = resample(blk, b1 - b0, a1 - a0); d = out[b0:b1, a0:a1]; m = r[..., 3] > 0; d[m] = r[m]
    # cubes only this type has keep their own armour
    for k, (a0, b0, a1, b1) in RT.items():
        if k[0] in extra: d = out[b0:b1, a0:a1]; s = extra_src[b0:b1, a0:a1]; m = (s[..., 3] > 0) & (d[..., 3] == 0); d[m] = s[m]
    return out

firenames = set(n for n, _ in RF)
for t in ('firedragon', 'icedragon', 'lightningdragon'):
    d = f'{OUT}/assets/iceandfire/textures/models/{t}'; os.makedirs(d, exist_ok=True)
    extra = set(n for n, _ in F.rects(t, S)) - firenames
    for p in P:
        for k in range(1, 9):
            img = fire[(p, k)]
            if t != 'firedragon':
                extra_src = np.array(F.png(t, f'armor_{p}_{k}.png'))
                img = transfer(img, t, extra)
            Image.fromarray(with_saddle(img, p, t)).save(f'{d}/armor_{p}_{k}.png', optimize=True)
print('ok')
