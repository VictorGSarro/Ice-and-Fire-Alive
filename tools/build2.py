import sys, io, json, zipfile, re
sys.path.insert(0,'/home/claude/priv/tools')
import reshape, repack
from PIL import Image
SRC, OUT = sys.argv[1], sys.argv[2]
TYPES=('firedragon','icedragon','lightningdragon')
zin=zipfile.ZipFile(SRC)
def tblj(b): return json.loads(zipfile.ZipFile(io.BytesIO(b)).read('model.json'))
PLAN={}
for t in TYPES:
    g=tblj(zin.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))
    P=reshape.plan(g)
    nt,gr=repack.allocate(g,{n:v[0] for n,v in P.items()})
    g1=reshape.apply(g,P,nt); g1=reshape.add_mirror_spikes(g1,g1)
    SP=reshape.spacing_deltas(g1); g1=reshape.apply_inflate(reshape.apply_shift(reshape.apply_spacing(g1,SP))); print(t,'espacamento',{k:round(v,2) for k,v in SP.items()})
    PLAN[t]=(P,nt,gr,g,g1,SP)
EXTRA={'assets/iceandfire/textures/models/dread/black_frost.png':'icedragon',
       'assets/iceandfire/textures/models/dread/black_frost_eyes.png':'icedragon'}
FIX=[]; POSED=[]
zout=zipfile.ZipFile(OUT,'w',zipfile.ZIP_DEFLATED); ntbl=ntex=0
for it in zin.infolist():
    data=zin.read(it.filename)
    m=re.match(r'assets/iceandfire/models/tabula/(firedragon|icedragon|lightningdragon)/.*\.tbl$',it.filename)
    t=re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/.*\.png$',it.filename)
    typ=(t.group(1) if t else EXTRA.get(it.filename))
    if m:
        P,nt,gr,g0,g1,SP=PLAN[m.group(1)]
        inner=zipfile.ZipFile(io.BytesIO(data)); buf=io.BytesIO()
        with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z2:
            for e in inner.infolist():
                b=inner.read(e.filename)
                if e.filename=='model.json':
                    po=json.loads(b); pn=reshape.apply_inflate(reshape.apply_shift(reshape.apply_spacing(reshape.add_mirror_spikes(reshape.apply(po,P,nt),g1),SP)))
                    pose_name=it.filename.split('/')[-1][len(m.group(1))+1:-4]
                    if pose_name in reshape.NECK_POSES: pn=reshape.curve_neck(g1,pn); POSED.append(pose_name)
                    if pose_name in reshape.WING_POSES: pn=reshape.raise_wings(pn)
                    if not it.filename.endswith('_ground.tbl'):
                        pn,d=reshape.ground_fix(g0,po,g1,pn)
                        if d: FIX.append((it.filename.split('/')[-1],round(d,2)))
                    b=json.dumps(pn).encode()
                z2.writestr(e.filename,b)
        data=buf.getvalue(); ntbl+=1
    elif typ:
        img=Image.open(io.BytesIO(data))
        if img.size==(512,256):
            P,nt,gr,_,_,_=PLAN[typ]; img=repack.paint(img.convert('RGBA'),gr,nt)
            buf=io.BytesIO(); img.save(buf,'PNG'); data=buf.getvalue(); ntex+=1
    zi=zipfile.ZipInfo(it.filename,date_time=it.date_time); zi.compress_type=zipfile.ZIP_DEFLATED; zi.external_attr=it.external_attr
    zout.writestr(zi,data)
zout.close(); print('tbl',ntbl,'texturas',ntex,'poses editadas',len(POSED)); print('poses ajustadas:',FIX)
