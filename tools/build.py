import sys, io, json, zipfile, re
sys.path.insert(0,'/home/claude/priv/tools')
import chest, uv, tbl
from PIL import Image
SRC, OUT = sys.argv[1], sys.argv[2]
TYPES=('firedragon','icedragon','lightningdragon')
D=chest.assign_tx(chest.DESIGN)
# which existing cube textures each new cube copies from
SOURCE={'NeckBase':'Neck1'}
# face -> source face on the donor cube (front of chest shows belly scales)
FACEMAP={'top':'top','bottom':'bottom','right':'right','left':'left','front':'bottom','back':'back'}
FACEMAP_NECK={'top':'top','bottom':'bottom','right':'right','left':'left','front':'front','back':'back'}

def donor_info(model):
    info={}
    def f(cs):
        for c in cs: info[c['name']]=c; f(c.get('children',[]))
    f(model['cubes']); return info

def paint(img, ground):
    S=img.size[0]//256
    info=donor_info(ground)
    for p,n,d,o,pos,r,tx in D:
        donor=info[SOURCE.get(n,'BodyUpper')]
        fm=FACEMAP_NECK if n=='NeckBase' else FACEMAP
        sf=uv.faces(donor['txOffset'],donor['dimensions']); tf=uv.faces(tx,d)
        for face,(x,y,w,h) in tf.items():
            if w<=0 or h<=0: continue
            sx,sy,sw,sh=sf[fm[face]]
            patch=img.crop((sx*S,sy*S,(sx+sw)*S,(sy+sh)*S)).resize((w*S,h*S),Image.NEAREST)
            img.paste(patch,(x*S,y*S))
    return img

zin=zipfile.ZipFile(SRC)
grounds={t:json.loads(zipfile.ZipFile(io.BytesIO(zin.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json')) for t in TYPES}
zout=zipfile.ZipFile(OUT,'w',zipfile.ZIP_DEFLATED)
ntbl=ntex=0
for it in zin.infolist():
    data=zin.read(it.filename)
    m=re.match(r'assets/iceandfire/models/tabula/(firedragon|icedragon|lightningdragon)/.*\.tbl$',it.filename)
    t=re.match(r'assets/iceandfire/textures/models/(firedragon|icedragon|lightningdragon)/.*\.png$',it.filename)
    if m:
        inner=zipfile.ZipFile(io.BytesIO(data)); buf=io.BytesIO()
        with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z2:
            for e in inner.infolist():
                b=inner.read(e.filename)
                if e.filename=='model.json':
                    b=json.dumps(chest.apply(json.loads(b),D)).encode()
                z2.writestr(e.filename,b)
        data=buf.getvalue(); ntbl+=1
    elif it.filename in ('assets/iceandfire/textures/models/dread/black_frost.png','assets/iceandfire/textures/models/dread/black_frost_eyes.png'):
        img=Image.open(io.BytesIO(data)).convert('RGBA'); img=paint(img,grounds['icedragon'])
        buf=io.BytesIO(); img.save(buf,'PNG'); data=buf.getvalue(); ntex+=1
    elif t:
        img=Image.open(io.BytesIO(data))
        if img.size==(512,256):
            mode=img.mode; img=paint(img.convert('RGBA'),grounds[t.group(1)])
            buf=io.BytesIO(); img.save(buf,'PNG'); data=buf.getvalue(); ntex+=1
    zi=zipfile.ZipInfo(it.filename,date_time=it.date_time); zi.compress_type=zipfile.ZIP_DEFLATED; zi.external_attr=it.external_attr
    zout.writestr(zi,data)
zout.close()
print('tbl alterados:',ntbl,'texturas alteradas:',ntex)
