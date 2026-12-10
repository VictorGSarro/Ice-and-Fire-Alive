"""Remove stray light lines on the side faces of the neck, body and tail: a pixel much lighter than its face, whose
mirror on the other side's face is normal, takes that mirrored pixel. usage: python3 -I linefix.py IN.jar OUT.jar"""
import sys, io, re, json, zipfile
import numpy as np
from PIL import Image
IN, OUT = sys.argv[1:3]
PARTS = re.compile(r'^(BodyUpper|BodyLower|Neck\d|Tail\d)$')
skip = re.compile(r'(armor_|_eyes|male_|better_|empty|skeleton)')
zi = zipfile.ZipFile(IN)
def cubes(t):
    m = json.loads(zipfile.ZipFile(io.BytesIO(zi.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json'))
    out = {}
    def w(cs):
        for c in cs: out[c['name']] = c; w(c.get('children', []))
    w(m['cubes']); return m['textureWidth'], out
geo = {t: cubes(t) for t in ('firedragon', 'icedragon', 'lightningdragon')}
total = 0
def fix(t, data):
    global total
    g = np.array(Image.open(io.BytesIO(data)).convert('RGBA'))
    tw, cs = geo[t]; S = g.shape[1] / tw; n = 0
    for name, c in cs.items():
        if not PARTS.match(name): continue
        u, v = c['txOffset']; dx, dy, dz = c['dimensions']
        y0, y1 = int((v + dz) * S), int((v + dz + dy) * S)
        R = (int(u * S), int((u + dz) * S)); L = (int((u + dz + dx) * S), int((u + 2 * dz + dx) * S))
        fr = g[y0:y1, R[0]:R[1]].astype(int); fl = g[y0:y1, L[0]:L[1]].astype(int)
        if fr.shape != fl.shape or fr.size == 0: continue
        frm, flm = fr[:, ::-1], fl[:, ::-1]                 # each face seen from the other side
        def lum(f): return f[..., :3].mean(-1)
        for face, other, x0 in ((fl, frm, L[0]), (fr, flm, R[0])):
            a = face[..., 3] >= 128
            if not a.any(): continue
            med = np.median(lum(face)[a])
            bad = a & (lum(face) > med + 45) & (other[..., 3] >= 128) & (lum(other) <= med + 45)
            if bad.any():
                face[bad] = other[bad]; n += int(bad.sum())
                g[y0:y1, x0:x0 + face.shape[1]] = face.astype(np.uint8)
    total += n
    b = io.BytesIO(); Image.fromarray(g).save(b, 'PNG', optimize=True); return b.getvalue(), n
done = 0
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as zo:
    for info in zi.infolist():
        data = zi.read(info.filename)
        m = re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/([^/]+\.png)$', info.filename)
        if m and not skip.search(m.group(2)):
            data, n = fix(m.group(1), data)
            if n: done += 1
        z2 = zipfile.ZipInfo(info.filename, date_time=info.date_time); z2.compress_type = zipfile.ZIP_DEFLATED
        zo.writestr(z2, data)
print('texturas corrigidas:', done, 'pixels trocados:', total)
