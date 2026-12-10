"""the wing fix painted on red_5 (membrane 6 and 3/4) carried to every skin of the 3 types, with the membrane pixel pattern;
ice membranes lose their dark marks. writes OUT/assets/iceandfire/textures/models/<type>/<skin>.png
usage: python3 -I u1_membranes.py RED5_OLD RED5_USER OUT"""
import sys, os, re
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np
from scipy import ndimage as nd
from PIL import Image
import faces as F, memtex as M

OLD, USER, OUT = sys.argv[1:4]
old = np.array(Image.open(OLD).convert('RGBA')).astype(float)
user = np.array(Image.open(USER).convert('RGBA')).astype(float)
FIXED = [('membraneR6', 'right'), ('membraneR3', 'right')]
MEMS = [(f'membraneR{i}', 'right') for i in (1, 2, 3, 5, 6)]          # R4 shares R3's island, L shares R
RF = F.rects('firedragon', 4)

def lum_pattern(img, rect):
    t = M.pattern_tile(img, rect).mean(-1)
    return t
FIRE_TILE = lum_pattern(old, RF[('membraneR1', 'right')])

def face(img, rect): x0, y0, x1, y1 = rect; return img[y0:y1, x0:x1]

def blob(a):
    lab, n = nd.label(a)
    if n == 0: return a
    return lab == np.argmax(np.bincount(lab[a].ravel()))

# what the user did, face by face (in face coordinates)
EDIT = {}
for k in FIXED:
    o = face(old, RF[k]); u = face(user, RF[k])
    ao = o[..., 3] > 0; au = u[..., 3] > 0
    ch = au & (~ao | (np.abs(o - u)[..., :3].max(-1) > 0))
    gone = ao & ~au
    ur = np.abs(M.residual(u[..., :3], au, 1)).max(-1)
    flat = ch & (ur < 1.5)
    soft = 0.5 * u[..., :3] + 0.5 * M.smooth(u[..., :3], au, 2)      # the flat blocks blend a little into each other
    col = np.where(flat[..., None], soft, u[..., :3])
    EDIT[k] = dict(ch=ch, gone=gone, flat=flat, col=col, au=au)

def process(t, name, img):
    img = img.astype(float); R = F.rects(t, 4)
    amp_t = None
    if t == 'icedragon':                       # the ice membranes without their dark marks, for now
        for k in MEMS:
            f = face(img, R[k]); a = f[..., 3] > 0
            if not a.any(): continue
            big = blob(a); base = M.clean_base(f, big)
            pat = M.tile_at(FIRE_TILE, a.shape)
            f[..., :3][big] = np.clip(base[big] + pat[big][:, None] * 0.9, 0, 255)
    tile = lum_pattern(img, R[('membraneR1', 'right')])
    # colour transfer red_5 (old) -> this skin, over the membranes
    src, dst = [], []
    for k in MEMS:
        fo = face(old, RF[k]); ft = face(img, R[k])
        if fo.shape != ft.shape: continue
        a = (fo[..., 3] > 0) & (ft[..., 3] > 0)
        a = nd.binary_erosion(a, iterations=2)
        so = M.smooth(fo[..., :3], fo[..., 3] > 0, 3); st = M.smooth(ft[..., :3], ft[..., 3] > 0, 3)
        src.append(so[a]); dst.append(st[a])
    A = M.fit_affine(np.vstack(src), np.vstack(dst))
    same = name == 'red_5.png' and t == 'firedragon'
    for k, e in EDIT.items():
        f = face(img, R[k])
        if f.shape[:2] != e['ch'].shape: print('skip', t, name, k); continue
        f[..., 3][e['gone']] = 0
        col = e['col'] if same else M.apply_affine(A, e['col'])
        pat = M.tile_at(tile, e['ch'].shape)
        put = e['ch']
        c = col + np.where(e['flat'], pat, 0)[..., None]
        f[..., :3][put] = np.clip(c[put], 0, 255); f[..., 3][put] = 255
    return img.astype(np.uint8)

z = F.jar(); n = 0
for path in z.namelist():
    m = re.match(r'assets/iceandfire/textures/models/(fire|ice|lightning)dragon/([a-z]+_[1-5](_sleeping)?\.png)$', path)
    if not m or m.group(2).startswith('skeleton'): continue
    t = m.group(1) + 'dragon'; name = m.group(2)
    img = np.array(F.png(t, name))
    if img.shape[:2] != (512, 1024): print('size?', path, img.shape); continue
    out = process(t, name, img)
    os.makedirs(f'{OUT}/assets/iceandfire/textures/models/{t}', exist_ok=True)
    Image.fromarray(out).save(f'{OUT}/assets/iceandfire/textures/models/{t}/{name}', optimize=True); n += 1
print('ok', n)
