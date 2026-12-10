"""Paint kit for the 3 dragon types (from the built GoT jar):
- Blockbench models: wings spread flat (T-pose) and wings folded, the body straight (neck, head and tail in line)
- the main skin of each type
- saddle and armour moulds: the body in flat grey, the saddle / armour (iron, 1) on top, so they can be painted on the
  3D body; whatever is left in the exact grey becomes transparent when they are put back
- a folded-wing mould: the body grey, the wing bones (arm, fingers) in the skin, the membranes hidden in its model
usage: python3 -I paintkit.py GOT.jar OUTDIR"""
import sys, io, json, zipfile, copy, os, re
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np
from PIL import Image
import tobb, texrender

J, OUT = sys.argv[1:3]
z = zipfile.ZipFile(J)
MAIN = {'firedragon': 'red_5.png', 'icedragon': 'white_5.png', 'lightningdragon': 'electric_5.png'}
PT = {'firedragon': 'fogo', 'icedragon': 'gelo', 'lightningdragon': 'raio'}
GRAY = (128, 128, 128, 255)
STRAIGHT = re.compile(r'^(BodyUpper|BodyLower|Neck\d|Head|Jaw|Tail\d|Club)$')
WING = re.compile(r'^(arm[RL]\d|finger[RL].*|membrane[RL]\d|Claw[RL]\d?)$')
MEMBRANE = re.compile(r'^membrane[RL]\d$')
WINGBONE = re.compile(r'^(arm[RL]\d|finger[RL].*|Claw[RL]\d?)$')


def tbl(t, pose):
    return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{pose}.tbl'))).read('model.json'))
def index(m):
    D = {}
    def w(cs):
        for c in cs: D[c['name']] = c; w(c.get('children', []))
    w(m['cubes']); return D
def png(t, n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}'))).convert('RGBA')
def pbytes(im): b = io.BytesIO(); im.save(b, 'PNG', optimize=True); return b.getvalue()

def straight(m):
    for n, c in index(m).items():
        if STRAIGHT.match(n): c['rotation'] = [0.0, 0.0, 0.0]
    return m

def spread(m, t):
    """the wings as in flight, then laid down level (a T, seen from above it is the whole wing)"""
    F = index(tbl(t, 'flying')); D = index(m)
    for n, c in D.items():
        if WING.match(n) and n in F: c['rotation'] = list(F[n]['rotation'])
    D['armR1']['rotation'][2] -= 28; D['armL1']['rotation'][2] += 28
    return m

def footprint(t, size):
    """where the body has paint (its UV islands), at the size of the moulds"""
    a = np.array(png(t, MAIN[t]).resize(size, Image.NEAREST))[..., 3] > 0
    out = np.zeros((size[1], size[0], 4), np.uint8); out[a] = GRAY
    return out

def over(base, top):
    b = base.copy(); m = top[..., 3] > 0; b[m] = top[m]; return b

def uv_mask(t, size, pattern):
    """the box-UV islands of the cubes whose names match"""
    m = tbl(t, 'ground'); S = size[0] / m['textureWidth']
    mask = np.zeros((size[1], size[0]), bool)
    for n, c in index(m).items():
        if not pattern.match(n): continue
        u, v = c['txOffset']; w, h, d = [int(np.floor(x)) for x in c['dimensions']]
        mask[int(v * S):int((v + d + h) * S), int(u * S):int((u + 2 * d + 2 * w) * S)] = True
    return mask

def bbmodel(m, name, texs, hide=None):
    bb = tobb.convert(m, name, texs)
    for tx, (_, data) in zip(bb['textures'], texs):
        im = Image.open(io.BytesIO(data)); tx['width'], tx['height'] = im.size
    if hide:
        def w(items):
            for g in items:
                if isinstance(g, dict):
                    if hide.match(g['name']): g['visibility'] = False
                    w(g.get('children', []))
        w(bb['outliner'])
        hid = {e['uuid'] for e in bb['elements'] if hide.match(e['name'])}
        for e in bb['elements']:
            if e['uuid'] in hid: e['visibility'] = False
    return bb

def preview(m, tex, view, size, hide=None):
    m = copy.deepcopy(m)
    if hide:
        for n, c in index(m).items():
            if hide.match(n): c['hidden'] = True
    q = texrender.cube_quads(m, None)
    return texrender.render(q, tex, view, size)

os.makedirs(OUT, exist_ok=True)
sheets = []
for t in ('firedragon', 'icedragon', 'lightningdragon'):
    p = PT[t]; d = f'{OUT}/{p}'; os.makedirs(d, exist_ok=True)
    main = png(t, MAIN[t]); main_b = pbytes(main)
    half = (main.width // 2, main.height // 2)
    gray = footprint(t, half)
    saddle = Image.fromarray(over(gray, np.array(png(t, 'saddle.png'))))
    armour = gray.copy()
    for piece in ('head', 'neck', 'body', 'tail'): armour = over(armour, np.array(png(t, f'armor_{piece}_1.png')))
    armour = Image.fromarray(armour)
    # the folded wing: grey body, the wing bones in the skin colours (membranes left out, hidden in its model)
    small = np.array(main.resize(half, Image.NEAREST))
    wing = footprint(t, half); bm = uv_mask(t, half, WINGBONE) & (small[..., 3] > 0); wing[bm] = small[bm]
    wing = Image.fromarray(wing)
    files = {'pele': (MAIN[t], main_b), 'sela': ('molde_sela.png', pbytes(saddle)), 'armadura': ('molde_armadura.png', pbytes(armour)),
             'asa': ('molde_asa_fechada.png', pbytes(wing))}
    for k, (fn, data) in files.items(): open(f'{d}/{fn}', 'wb').write(data)
    folded = straight(tbl(t, 'ground')); tpose = spread(straight(tbl(t, 'ground')), t)
    allt = [files['pele'], files['sela'], files['armadura'], files['asa']]
    def save(m, fname, first, hide=None):
        order = [first] + [x for x in allt if x is not first]
        json.dump(bbmodel(m, f'{t}_{fname}', order, hide), open(f'{d}/{p}_{fname}.bbmodel', 'w'))
    save(tpose, 'asas_abertas', files['pele'])
    save(folded, 'asas_fechadas', files['pele'])
    save(folded, 'sela', files['sela'])
    save(folded, 'armadura', files['armadura'])
    save(folded, 'asa_fechada', files['asa'], MEMBRANE)
    # previews
    row = [preview(tpose, main, 'top', 700), preview(folded, main, 'iso', 700), preview(folded, saddle, 'iso', 700),
           preview(folded, armour, 'iso', 700), preview(folded, wing, 'side', 700, MEMBRANE)]
    sheets.append(row)
W = 700
sheet = Image.new('RGB', (W * 5, W * 3), (245, 245, 245))
for r, row in enumerate(sheets):
    for c, im in enumerate(row): sheet.paste(im, (c * W, r * W))
sheet.save(f'{OUT}/previa.png')
print('ok')
