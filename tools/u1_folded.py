"""folded-wing membranes: for every skin, <skin>_asa.png holding only membranes 1 and 6 (R face; L shares it) cut to the
shapes painted on the folded-wing mould, coloured from that skin (pattern carried into the new parts)
usage: python3 -I u1_folded.py MOULD_USER(512x256) SKINS_DIR(OUT of u1_membranes) OUT"""
import sys, os, re
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np
from scipy import ndimage as nd
from PIL import Image
import faces as F, memtex as M

MOULD, SKINS, OUT = sys.argv[1:4]
mould = np.array(Image.open(MOULD).convert('RGBA'))
mould = mould.repeat(2, 0).repeat(2, 1)                 # to the skin size (1024x512)
KEEP = [('membraneR1', 'right'), ('membraneR6', 'right')]
RF = F.rects('firedragon', 4)
SHAPE = {k: (lambda r: mould[r[1]:r[3], r[0]:r[2], 3] > 0)(RF[k]) for k in KEEP}

def blob(a):
    lab, n = nd.label(a)
    return a if n == 0 else lab == np.argmax(np.bincount(lab[a].ravel()))

n = 0
for t in ('firedragon', 'icedragon', 'lightningdragon'):
    d = f'{SKINS}/assets/iceandfire/textures/models/{t}'
    R = F.rects(t, 4)
    for name in sorted(os.listdir(d)):
        if not re.match(r'^[a-z]+_[1-5]\.png$', name): continue
        skin = np.array(Image.open(f'{d}/{name}').convert('RGBA')).astype(float)
        tile = M.pattern_tile(skin, R[('membraneR1', 'right')]).mean(-1)
        out = np.zeros_like(skin)
        for k in KEEP:
            x0, y0, x1, y1 = R[k]; f = skin[y0:y1, x0:x1]; want = SHAPE[k]
            if want.shape != f.shape[:2]: print('size?', t, name, k); continue
            have = blob(f[..., 3] > 0)
            base = M.smooth(f[..., :3], have, 3)
            base = M.nearest_take(base, have, want)       # the new parts take the nearest membrane colour...
            pat = M.tile_at(tile, want.shape)
            col = np.where(have[..., None], f[..., :3], base + pat[..., None])   # ...and the membrane pattern
            o = out[y0:y1, x0:x1]; o[..., :3][want] = np.clip(col[want], 0, 255); o[..., 3][want] = 255
        Image.fromarray(out.astype(np.uint8)).save(f'{OUT}/assets/iceandfire/textures/models/{t}/{name[:-4]}_asa.png', optimize=True)
        n += 1
print('ok', n)
