"""face ownership for the GoT dragon textures (tabula box UV, floor dims like the renderer)"""
import io, json, zipfile, math
import numpy as np
from PIL import Image
J = '/home/claude/priv/out/iceandfire-GoT-v37.jar'
_z = None
def jar():
    global _z
    if _z is None: _z = zipfile.ZipFile(J)
    return _z
def tbl(t, pose='ground'):
    return json.loads(zipfile.ZipFile(io.BytesIO(jar().read(f'assets/iceandfire/models/tabula/{t}/{t}_{pose}.tbl'))).read('model.json'))
def index(m):
    D = {}
    def w(cs):
        for c in cs: D[c['name']] = c; w(c.get('children', []))
    w(m['cubes']); return D
def png(t, n): return Image.open(io.BytesIO(jar().read(f'assets/iceandfire/textures/models/{t}/{n}'))).convert('RGBA')
def faces(c):
    u, v = c['txOffset']; w, h, d = [math.floor(x) for x in c['dimensions']]
    return {'top': (u+d, v, w, d), 'bottom': (u+d+w, v, w, d), 'right': (u, v+d, d, h), 'front': (u+d, v+d, w, h),
            'left': (u+d+w, v+d, d, h), 'back': (u+2*d+w, v+d, w, h)}
def rects(t, S, names=None):
    """{(cube, face): (x0,y0,x1,y1)} in pixels of a texture with S px per unit; mirrored L/R share UVs"""
    out = {}
    for n, c in index(tbl(t)).items():
        if names is not None and not names(n): continue
        for f, (x, y, w, h) in faces(c).items():
            if w > 0 and h > 0: out[(n, f)] = (int(x*S), int(y*S), int((x+w)*S), int((y+h)*S))
    return out
def owners(t, S, shape, pts):
    """which faces cover each pixel in pts (list of (y,x))"""
    R = rects(t, S); res = {}
    for k, (x0, y0, x1, y1) in R.items():
        n = sum(1 for (y, x) in pts if y0 <= y < y1 and x0 <= x < x1)
        if n: res[k] = n
    return res
