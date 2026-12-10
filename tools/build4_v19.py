"""Per-type dragon build: body specs, neck-to-nape joint, head tweaks, extra spikes/beard/frills."""
import sys, io, json, zipfile, re, copy, collections
sys.path.insert(0, '/home/claude/priv/tools')
import reshape, repack, concept, tbl, features
from PIL import Image
SRC, OUT = sys.argv[1], sys.argv[2]
CFG = json.load(open(sys.argv[3]))
TYPES = ('firedragon', 'icedragon', 'lightningdragon')
STAND = ('ground', 'walk1', 'walk2', 'walk3', 'walk4')
zin = zipfile.ZipFile(SRC)
def tblj(b): return json.loads(zipfile.ZipFile(io.BytesIO(b)).read('model.json'))
def counts(m):
    c = collections.Counter()
    def w(cs):
        for x in cs: c[x['name']] += 1; w(x.get('children', []))
    w(m['cubes']); return c
def posmap(m):
    d = {}
    def w(cs):
        for c in cs: d.setdefault(c['name'], list(c['position'])); w(c.get('children', []))
    w(m['cubes']); return d
def finish(m, ref, A):
    m = features.add_all(m, A)
    for par in ('Club', 'Tail5'):
        m = reshape.add_side_spikes(m, ref, parent=par)
    m = reshape.add_mirror_spikes(m, ref)
    return m
PLAN = {}
for t in TYPES:
    cfg = CFG[t]
    g0 = tblj(zin.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))
    saved = reshape.TARGET; reshape.TARGET = {}; Pw = reshape.plan(g0); reshape.TARGET = saved
    g1 = reshape.apply(g0, Pw)
    g2 = features.jaw_rule(features.carno_head(features.head_tweaks(concept.rebuild(g1, {k: tuple(v) for k, v in cfg['spec'].items()}), t), t), t)
    A_spk = features.layout_spikes(g2, t, g0)          # resizes/moves the existing centre spikes in g2
    A = A_spk + features.additions(features.add_all(copy.deepcopy(g2), A_spk), t, g0) + features.carno_additions(g2, t, g0) + features.baby_horn_additions(g2, t, g0)
    dup = counts(g2)
    p1, p2 = posmap(g1), posmap(g2)
    delta = {n: [b - a for a, b in zip(p1[n], p2[n])] for n in p2 if n in p1 and n != 'BodyUpper' and dup[n] == 1
             and any(abs(b - a) > 1e-9 for a, b in zip(p1[n], p2[n]))}
    r2 = {}
    def wr(cs):
        for c in cs: r2.setdefault(c['name'], list(c['rotation'])); wr(c.get('children', []))
    wr(g2['cubes'])
    respike = {n: r2[n] for n in r2 if (n.startswith('spike') or (features.CARNO and t == 'lightningdragon' and n in features.CARNO_FORCE)) and dup[n] == 1}   # new spike angles for every pose

    extras = [(c['name'], d[0], d[1], c['dimensions']) for _, c, d in A if d is not None]
    nt, gr = repack.allocate(g0, {n: c['dimensions'] for n, c in concept.idx(g2)[0].items()}, extras=extras)
    for _, c, d in A:
        if d is not None: c['txOffset'] = list(nt[c['name']])
    def settx(m, nt=nt, dup=dup):
        def w(cs):
            for c in cs:
                if c['name'] in nt and dup.get(c['name'], 1) == 1: c['txOffset'] = list(nt[c['name']])
                w(c.get('children', []))
        w(m['cubes']); return m
    g2 = settx(g2)
    ref = features.add_all(copy.deepcopy(g2), A)        # mirrors/side copies use the new tail spikes too
    gfinal = finish(copy.deepcopy(g2), ref, A)
    PLAN[t] = dict(respike=respike, islands=features.spike_islands(gfinal), cfg=cfg, g0=g0, Pw=Pw, g2=gfinal, ref=ref, A=A, nt=nt, gr=gr, delta=delta, dup=dup, settx=settx)
    print(t, 'grupos de textura', len(gr), '| pecas novas', len(A))
EXTRA = {'assets/iceandfire/textures/models/dread/black_frost.png': 'icedragon',
         'assets/iceandfire/textures/models/dread/black_frost_eyes.png': 'icedragon'}
FIX = []; AGED = []; ARM = []
zout = zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED); ntbl = ntex = 0
for it in zin.infolist():
    data = zin.read(it.filename)
    m = re.match(r'assets/iceandfire/models/tabula/(firedragon|icedragon|lightningdragon)/(.*)\.tbl$', it.filename)
    tt = re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/.*\.png$', it.filename)
    typ = (tt.group(1) if tt else EXTRA.get(it.filename))
    if m:
        t = m.group(1); P = PLAN[t]; pose = m.group(2)[len(t) + 1:]; cfg = P['cfg']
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
                        gd, _ = concept.idx(P['g2'])
                        def w(cs):
                            for c in cs:
                                n = c['name']
                                if n in P['delta']: c['position'] = [a + d for a, d in zip(c['position'], P['delta'][n])]
                                if n in P['respike']: c['rotation'] = list(P['respike'][n])
                                if n in gd and P['dup'].get(n, 1) == 1:
                                    c['dimensions'] = list(gd[n]['dimensions']); c['offset'] = list(gd[n]['offset']); c['txOffset'] = list(gd[n]['txOffset'])
                                w(c.get('children', []))
                        w(pn['cubes'])
                        pn = finish(pn, P['ref'], P['A'])
                    if pose in STAND:
                        pn = reshape.raise_wings(pn)
                        pn = concept.chain_angles(P['g2'], pn, cfg['neck'] + cfg['tail'])
                        if cfg.get('jaw_straight'):
                            HF = features.find(pn['cubes'], 'HeadFront'); J = features.find(pn['cubes'], 'Jaw')
                            J['rotation'][0] = HF['rotation'][0]
                    def low(mm, pp, pre=('Toe', 'Claw')):
                        bx = tbl.boxes(mm, pp); return max([bb[:, 1].max() for n, bb in bx if n.startswith(pre)], default=-1e9)
                    a = low(P['g0'], po)
                    # beard would dig into the ground when the head rests on it: fold it back along the jaw
                    if low(P['g2'], pn, ('Beard',)) > max(a, 24.5) + 0.3:
                        def wb(cs):
                            for c in cs:
                                if c['name'].startswith('Beard'): c['rotation'][0] = -4.0
                                wb(c.get('children', []))
                        wb(pn['cubes']); FIX.append((t[:4] + '_' + pose, 'barba'))
                    if 23.0 < a < 27.0:
                        dlt = low(P['g2'], pn) - a
                        if abs(dlt) > 0.15: pn['cubes'][0]['position'][1] -= dlt; FIX.append((t[:4] + '_' + pose, round(dlt, 2)))
                    b = json.dumps(pn).encode()
                z2.writestr(e.filename, b)
        data = buf.getvalue(); ntbl += 1
    elif typ:
        img = Image.open(io.BytesIO(data))
        if img.size == (512, 256):
            P = PLAN[typ]; img = repack.paint(img.convert('RGBA'), P['gr'], P['nt'])
            fn = it.filename.split('/')[-1]
            st = re.match(r'^(?!armor_)(?!male_)[a-z_]*?_([1-5])(_sleeping|_eyes)?\.png$', fn)
            if fn.startswith('armor_') and tt:
                img = features.armor_mask(img, P['g2']); ARM.append(fn)
                part = fn.split('_')[1]
                if part in features.PART_OF: img = features.armor_details(img, P['g2'], part)
            if st and typ == tt.group(1) if tt else False:
                img = features.age_mask(img, P['islands'], features.AGE_KEEP[int(st.group(1))]); AGED.append(fn)
                img = features.horn_age(img, P['g2'], int(st.group(1)))
            buf = io.BytesIO(); img.save(buf, 'PNG'); data = buf.getvalue(); ntex += 1
    if it.filename.endswith('iceandfire/entity/EntityDragonBase.class'):
        import ridefix; data = ridefix.patch(data); print('altura do montador ajustada')
    zi = zipfile.ZipInfo(it.filename, date_time=it.date_time); zi.compress_type = zipfile.ZIP_DEFLATED; zi.external_attr = it.external_attr
    zout.writestr(zi, data)
zout.close()
print('tbl', ntbl, 'texturas', ntex, 'poses com pe ajustado', len(FIX), 'texturas com idade', len(AGED), 'armaduras', len(ARM)); print(sorted(AGED)[:12])
