"""Blocky concept builder: rebuild the body chain with explicit block sizes (w,h,l), top-aligned, butt-joined."""
import sys, io, json, zipfile, copy, math
sys.path.insert(0, '/home/claude/priv/tools')
import numpy as np, tbl, reshape, repack, texrender
from PIL import Image, ImageDraw, ImageChops

SRC = '/mnt/user-data/uploads/24feb283-iceandfire-neoforge-2.1.13-beta.17-1.21.1.jar'
NECK = ['Neck1', 'Neck2', 'Neck3']
TAIL = ['BodyLower', 'Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club']
OVL = 0.5   # overlap at every joint

def idx(model):
    d = {}; par = {}
    def w(cs, p=None):
        for c in cs: d[c['name']] = c; par[c['name']] = p; w(c.get('children', []), c['name'])
    w(model['cubes']); return d, par

def rebuild(g0, spec):
    """g0: original ground. spec: {name: (w,h,l)} for BodyUpper, neck and tail cubes."""
    g = copy.deepcopy(g0); d, par = idx(g); o, _ = idx(g0)
    def place_children(name):
        c, oc = d[name], o[name]
        ox, oy, oz = oc['offset']; ow, oh, ol = oc['dimensions']
        nx, ny, nz = c['offset']; nw, nh, nl = c['dimensions']
        for ch in c.get('children', []):
            if ch['name'] in NECK + TAIL + ['Head']: continue
            px, py, pz = o[ch['name']]['position']
            fz = (pz - oz) / ol if ol else 0
            sx = (nw / ow) if ow else 1
            ch['position'] = [px * sx, ny + (py - oy) * (nh / oh if oh else 1) if py > oy + oh*0.5 else ny + (py - oy), nz + fz * nl]
    # BodyUpper: keep pivot and top, box from z=0
    bu = d['BodyUpper']; w, h, l = spec['BodyUpper']
    top = o['BodyUpper']['offset'][1]
    bu['dimensions'] = [w, h, l]; bu['offset'] = [-w/2, top, 0.0]
    place_children('BodyUpper')
    # neck: forward (-z), pivot at rear end, centre height
    prev = 'BodyUpper'; prev_top = top; prev_front = 0.0
    for i, n in enumerate(NECK):
        c = d[n]; w, h, l = spec[n]
        c['dimensions'] = [w, h, l]; c['offset'] = [-w/2, -h/2, -float(l)]
        c['position'] = [0.0, prev_top + h/2, prev_front + OVL]
        place_children(n)
        prev_top = -h/2; prev_front = -float(l)
    # head: attach to front of Neck3, slightly inside, a little higher than centre (as original)
    hd = d['Head']
    # neck enters the back of the head: tops aligned (nape), head's rear face overlaps the neck end a little
    hd['position'] = [0.0, prev_top - o['Head']['offset'][1], prev_front + 0.8]
    if 'Head' in spec:                      # bigger rear of the head so it caps the neck: width centred, height grows down
        ow, oh, ol = o['Head']['dimensions']; w, h, l = spec['Head']
        hd['dimensions'] = [w, h, ol]; hd['offset'] = [o['Head']['offset'][0] - (w - ow)/2, o['Head']['offset'][1], o['Head']['offset'][2]]
        for ch in hd.get('children', []):
            if ch['name'].startswith('Horn'):
                p = o[ch['name']]['position']; ch['position'] = [p[0] * (w / ow), p[1], p[2]]
    # tail: backward (+z) from the back of BodyUpper
    prev_top = top; prev_back = float(spec['BodyUpper'][2])
    for n in TAIL:
        c = d[n]; w, h, l = spec[n]
        c['dimensions'] = [w, h, l]; c['offset'] = [-w/2, -h/2, 0.0]
        c['position'] = [0.0, prev_top + h/2, prev_back - OVL]
        place_children(n)
        prev_top = -h/2; prev_back = float(l)
    return g

def sync_pose(g2, pose):
    """copy geometry pivots from rebuilt ground into a pose (BodyUpper keeps the pose's own pivot)"""
    p = copy.deepcopy(pose); d, _ = idx(g2)
    def w(cs):
        for c in cs:
            if c['name'] in d and c['name'] != 'BodyUpper':
                c['position'] = list(d[c['name']]['position'])
            w(c.get('children', []))
    w(p['cubes']); return p

def chain_angles(model, pose, targets):
    p = copy.deepcopy(pose)
    def find(cs, n):
        for c in cs:
            if c['name'] == n: return c
            r = find(c.get('children', []), n)
            if r: return r
    for name, target in targets:
        F = reshape._frames(model, p); cur = reshape._pitch(F[name])
        cube = find(p['cubes'], 'Head' if name == 'HeadFront' else name)
        cube['rotation'][0] += (target - cur)
    return p

def feet_fix(g0, p0, g2, p2):
    def low(m, p):
        bx = tbl.boxes(m, p); return max(b[:, 1].max() for n, b in bx if n.startswith(('Toe', 'Claw')))
    dlt = low(g2, p2) - low(g0, p0)
    p2['cubes'][0]['position'][1] -= dlt
    return p2

def load(t, pose):
    z = zipfile.ZipFile(SRC)
    return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{pose}.tbl'))).read('model.json'))

def texture(t, tex):
    z = zipfile.ZipFile(SRC)
    return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{tex}.png'))).convert('RGBA')

def make(spec, neck_t, tail_t, t='firedragon', tex='red_4', pose='walk1', wings=True, head=1.25):
    g0 = load(t, 'ground'); p0 = load(t, pose)
    saved = reshape.TARGET; reshape.TARGET = {}
    Pw = reshape.plan(g0); reshape.TARGET = saved          # wings only
    g1 = reshape.apply(g0, Pw)
    g2 = rebuild(g1, spec)
    if head: g2 = reshape.scale_head(g2, s=head)
    newdims = {n: c['dimensions'] for n, c in idx(g2)[0].items()}
    nt, gr = repack.allocate(g0, newdims)
    def settx(m):
        def w(cs):
            for c in cs:
                if c['name'] in nt: c['txOffset'] = list(nt[c['name']])
                w(c.get('children', []))
        w(m['cubes']); return m
    g2 = settx(g2); g2 = reshape.add_mirror_spikes(g2, g2); g2 = reshape.apply_inflate(g2)
    p2 = reshape.add_mirror_spikes(settx(sync_pose(g2, reshape.apply(p0, Pw))), g2)
    if pose in ('ground', 'walk1', 'walk2', 'walk3', 'walk4'):
        p2 = reshape.raise_wings(p2)
    p2 = chain_angles(g2, p2, neck_t + tail_t)
    p2 = feet_fix(g0, p0, g2, p2)
    img = repack.paint(texture(t, tex), gr, nt)
    return g2, p2, img

def shot(g, p, img, view, S, wings=True, title=''):
    skip = () if wings else ('membrane', 'finger', 'armL', 'ClawL', 'armR', 'ClawR')
    q = [x for x in texrender.cube_quads(g, p) if not (skip and x[0].startswith(skip))]
    im = texrender.render(q, img, view, S, '')
    bg = Image.new('RGB', im.size, (245, 245, 245)); bb = ImageChops.difference(im, bg).getbbox()
    return im.crop(bb) if bb else im
