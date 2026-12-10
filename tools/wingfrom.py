"""Copy the wing paint (membranes, fingers, wing arms) from a reference GoT jar into another one, per texture.
usage: python3 -I wingfrom.py REF.jar IN.jar OUT.jar"""
import sys, io, re, json, zipfile
import numpy as np
from PIL import Image
REF, IN, OUT = sys.argv[1:4]
WING = re.compile(r'^(membrane[RL]\d|finger[RL][\d.]+|arm[RL][12])$')
skip = re.compile(r'(armor_|_eyes|male_|better_|empty)')
zr, zi = zipfile.ZipFile(REF), zipfile.ZipFile(IN)
rn = set(zr.namelist())
def cubes(z, t):
    m = json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json'))
    out = {}
    def w(cs):
        for c in cs: out[c['name']] = c; w(c.get('children', []))
    w(m['cubes']); return m['textureWidth'], out
geo = {t: cubes(zi, t) for t in ('firedragon', 'icedragon', 'lightningdragon')}
done = 0
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as zo:
    for info in zi.infolist():
        data = zi.read(info.filename)
        m = re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/([^/]+\.png)$', info.filename)
        if m and not skip.search(m.group(2)) and info.filename in rn:
            g = np.array(Image.open(io.BytesIO(data)).convert('RGBA'))
            r = np.array(Image.open(io.BytesIO(zr.read(info.filename))).convert('RGBA'))
            if g.shape == r.shape:
                tw, cs = geo[m.group(1)]; S = g.shape[1] / tw
                for n, c in cs.items():
                    if not WING.match(n): continue
                    u, v = c['txOffset']; dx, dy, dz = c['dimensions']
                    ys, xs = slice(int(v * S), int((v + dz + dy) * S)), slice(int(u * S), int((u + 2 * dz + 2 * dx) * S))
                    g[ys, xs] = r[ys, xs]
                b = io.BytesIO(); Image.fromarray(g).save(b, 'PNG', optimize=True); data = b.getvalue(); done += 1
        z2 = zipfile.ZipInfo(info.filename, date_time=info.date_time); z2.compress_type = zipfile.ZIP_DEFLATED
        zo.writestr(z2, data)
print('texturas com asas da referencia:', done)
