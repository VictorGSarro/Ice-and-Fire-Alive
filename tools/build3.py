"""Blocky build: explicit block sizes for body/neck/tail, wings from reshape.SCALE, all three dragons."""
import sys, io, json, zipfile, re, copy
sys.path.insert(0, '/home/claude/priv/tools')
import reshape, repack, concept, tbl
from PIL import Image
SRC, OUT = sys.argv[1], sys.argv[2]
SPEC = json.loads(sys.argv[3])
NECK_T = json.loads(sys.argv[4]); TAIL_T = json.loads(sys.argv[5])
TYPES = ('firedragon', 'icedragon', 'lightningdragon')
STAND = ('ground', 'walk1', 'walk2', 'walk3', 'walk4')
zin = zipfile.ZipFile(SRC)
def tblj(b): return json.loads(zipfile.ZipFile(io.BytesIO(b)).read('model.json'))
def posmap(m):
    d, _ = concept.idx(m); return {n: list(c['position']) for n, c in d.items()}
PLAN = {}
def finish(m, ref):
    m = reshape.add_mirror_spikes(m, ref); m = reshape.add_side_spikes(m, ref); return reshape.apply_inflate(m)
for t in TYPES:
    g0 = tblj(zin.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))
    saved = reshape.TARGET; reshape.TARGET = {}; Pw = reshape.plan(g0); reshape.TARGET = saved
    g1 = reshape.apply(g0, Pw)
    g2 = concept.rebuild(g1, SPEC)
    newdims = {n: c['dimensions'] for n, c in concept.idx(g2)[0].items()}
    nt, gr = repack.allocate(g0, newdims)
    def settx(m):
        def w(cs):
            for c in cs:
                if c['name'] in nt: c['txOffset'] = list(nt[c['name']])
                w(c.get('children', []))
        w(m['cubes']); return m
    g2 = settx(g2)
    p1, p2pos = posmap(g1), posmap(g2)
    delta = {n: [b - a for a, b in zip(p1[n], p2pos[n])] for n in p2pos if n in p1 and n != 'BodyUpper'
             and any(abs(b - a) > 1e-9 for a, b in zip(p1[n], p2pos[n]))}
    g2 = reshape.scale_head(g2)
    nt, gr = repack.allocate(g0, {n: c['dimensions'] for n, c in concept.idx(g2)[0].items()})
    g2 = settx(g2)
    g2ref = copy.deepcopy(g2)
    g2 = finish(g2, g2ref)
    PLAN[t] = dict(g0=g0, Pw=Pw, g2=g2, g2ref=g2ref, nt=nt, gr=gr, delta=delta)
    print(t, 'pecas redimensionadas:', len(gr), 'grupos de textura')
EXTRA = {'assets/iceandfire/textures/models/dread/black_frost.png': 'icedragon',
         'assets/iceandfire/textures/models/dread/black_frost_eyes.png': 'icedragon'}
FIX = []
zout = zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED); ntbl = ntex = 0
for it in zin.infolist():
    data = zin.read(it.filename)
    m = re.match(r'assets/iceandfire/models/tabula/(firedragon|icedragon|lightningdragon)/(.*)\.tbl$', it.filename)
    tt = re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/.*\.png$', it.filename)
    typ = (tt.group(1) if tt else EXTRA.get(it.filename))
    if m:
        t = m.group(1); P = PLAN[t]; pose = m.group(2)[len(t) + 1:]
        inner = zipfile.ZipFile(io.BytesIO(data)); buf = io.BytesIO()
        with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED) as z2:
            for e in inner.infolist():
                b = inner.read(e.filename)
                if e.filename == 'model.json':
                    po = json.loads(b)
                    if pose == 'ground':
                        pn = copy.deepcopy(P['g2'])
                    else:
                        pn = reshape.apply(po, P['Pw'])
                        def w(cs):
                            for c in cs:
                                if c['name'] in P['delta']: c['position'] = [a + d for a, d in zip(c['position'], P['delta'][c['name']])]
                                w(c.get('children', []))
                        w(pn['cubes'])
                        # geometry fields from the rebuilt ground (dims/offset/tex) so files stay consistent
                        gd, _ = concept.idx(P['g2'])
                        import collections as _col
                        _cnt = _col.Counter()
                        def _cn(cs):
                            for c in cs: _cnt[c['name']] += 1; _cn(c.get('children', []))
                        _cn(P['g2']['cubes'])
                        def w2(cs):
                            for c in cs:
                                if c['name'] in gd and _cnt[c['name']] == 1:
                                    c['dimensions'] = list(gd[c['name']]['dimensions']); c['offset'] = list(gd[c['name']]['offset'])
                                    c['txOffset'] = list(gd[c['name']]['txOffset'])
                                w2(c.get('children', []))
                        w2(pn['cubes'])
                        pn = reshape.scale_head(pn, positions_only=True)
                        pn = finish(pn, P['g2ref'])
                    if pose in STAND:
                        pn = reshape.raise_wings(pn)
                        pn = concept.chain_angles(P['g2'], pn, NECK_T + TAIL_T)
                    if pose != 'ground' or True:
                        def low(mm, pp):
                            bx = tbl.boxes(mm, pp); return max(bb[:, 1].max() for n, bb in bx if n.startswith(('Toe', 'Claw')))
                        a = low(P['g0'], po)
                        if 23.0 < a < 27.0:
                            dlt = low(P['g2'], pn) - a
                            if abs(dlt) > 0.15:
                                pn['cubes'][0]['position'][1] -= dlt; FIX.append((t[:4] + '_' + pose, round(dlt, 2)))
                    b = json.dumps(pn).encode()
                z2.writestr(e.filename, b)
        data = buf.getvalue(); ntbl += 1
    elif typ:
        img = Image.open(io.BytesIO(data))
        if img.size == (512, 256):
            P = PLAN[typ]; img = repack.paint(img.convert('RGBA'), P['gr'], P['nt'])
            buf = io.BytesIO(); img.save(buf, 'PNG'); data = buf.getvalue(); ntex += 1
    zi = zipfile.ZipInfo(it.filename, date_time=it.date_time); zi.compress_type = zipfile.ZIP_DEFLATED; zi.external_attr = it.external_attr
    zout.writestr(zi, data)
zout.close()
print('tbl', ntbl, 'texturas', ntex, 'poses com pe ajustado', len(FIX))
