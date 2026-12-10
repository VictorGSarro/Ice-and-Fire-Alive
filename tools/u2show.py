import sys, copy
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np, texrender, tbl
import faces as F, u1prev as P
from PIL import Image, ImageDraw
_old = tbl.proj
def proj(view):
    if view in ('hi', 'hi2', 'hiF'):
        a = np.radians({'hi': 35, 'hi2': 145, 'hiF': -40}[view]); b = np.radians(-28)
        def Pr(v):
            x = -v[2] * np.cos(a) + v[0] * np.sin(a); z0 = v[2] * np.sin(a) + v[0] * np.cos(a)
            y = v[1] * np.cos(b) - z0 * np.sin(b); z = v[1] * np.sin(b) + z0 * np.cos(b)
            return np.array([x, y, -z])
        return Pr
    return _old(view)
texrender.proj = proj
J1 = '/home/claude/priv/tmp/u1/jar/assets/iceandfire/textures/models/'
J2 = '/home/claude/priv/tmp/u2/jar/assets/iceandfire/textures/models/'
def compose(t, skin, folded=True, armor=None):
    sk = np.array(Image.open(J1 + t + '/' + skin + '.png').convert('RGBA'))
    if folded:
        asa = np.array(Image.open(J1 + t + '/' + skin + '_asa.png'))
        R = F.rects(t, 4)
        for k in [('membraneR1', 'right'), ('membraneR6', 'right')]:
            x0, y0, x1, y1 = R[k]; sk[y0:y1, x0:x1] = asa[y0:y1, x0:x1]
    if armor:
        for p in ['body', 'tail', 'neck', 'head']:
            a = np.array(Image.open(J2 + t + f'/armor_{p}_{armor}.png')).repeat(2, 0).repeat(2, 1)
            m = a[..., 3] > 0; sk[m] = a[m]
    return Image.fromarray(sk)
FOLDKEEP = lambda n: (not n.startswith('membrane')) or n[-1] in '16'
def shot(model, tex, view, size, only=None, hide=None, focus=None, pad=1.0):
    m = copy.deepcopy(model)
    for n, c in F.index(m).items():
        if (only and not only(n)) or (hide and hide(n)): c['hidden'] = True
    q = texrender.cube_quads(m, None); pv = proj(view)
    b = None
    if focus:
        pts = np.array([pv(v) for n, qq, _ in q if focus(n) for v in qq])
        mn, mx = pts.min(0), pts.max(0); c = (mn + mx) / 2; h = (mx - mn) / 2 * pad
        b = (c - h, c + h)
    return texrender.render(q, tex, view, size, bounds=b)
def label(im, text):
    d = ImageDraw.Draw(im); d.rectangle((0, 0, 8 + 7 * len(text), 18), fill=(255, 255, 255)); d.text((4, 3), text, fill=(0, 0, 0)); return im
def grid(tiles, cols, size, title=None):
    rows = (len(tiles) + cols - 1) // cols; top = 26 if title else 0
    out = Image.new('RGB', (cols * size, rows * size + top), (245, 245, 245))
    if title: ImageDraw.Draw(out).text((8, 7), title, fill=(0, 0, 0))
    for i, t in enumerate(tiles): out.paste(t, ((i % cols) * size, top + (i // cols) * size))
    return out
