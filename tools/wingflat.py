import sys, io, json, zipfile, copy; sys.path.insert(0,'/home/claude/priv/tools')
import texrender
from PIL import Image, ImageChops, ImageDraw
J,out=sys.argv[1:3]; T='firedragon'
z=zipfile.ZipFile(J)
def jm(p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{T}/{T}_{p}.tbl'))).read('model.json'))
tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{T}/red_5.png')))
def idx(m):
    D={}
    def w(cs):
        for c in cs: D[c['name']]=c; w(c.get('children',[]))
    w(m['cubes']); return D
import os
OPEN={1:12,2:36,3:60,4:84}; FOLD=json.loads(os.environ.get('FOLD','{"1":166,"2":170,"3":174,"4":178}')); FOLD={int(k):v for k,v in FOLD.items()}
def accordion(g,p):   # what IaF Vivo does at runtime: membranes narrow down as their finger folds
    G=idx(g); P=idx(p)
    for side in 'RL':
        for k in (1,2,3,4,5,6):
            f=P.get(f'finger{side}{min(k,4)}.1'); m=G.get(f'membrane{side}{k}')
            if not f or not m: continue
            kk=min(k,4); t=max(0,min(1,(FOLD[kk]-f['rotation'][0])/(FOLD[kk]-OPEN[kk])))
            m['dimensions'][2]=max(1,round(m['dimensions'][2]*(0.12+0.88*t)))
def shot(pose,view,S,tweak=None):
    g=copy.deepcopy(jm('ground')); p=jm(pose); accordion(g,p)
    if tweak: tweak(idx(p))
    q=texrender.cube_quads(g,p); im=texrender.render(q,tex,view,S,''); bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
def flat(D):  # lower the raised wings to horizontal for a true top view of the outline
    D['armR1']['rotation'][2]-=28; D['armL1']['rotation'][2]+=28
tiles=[('aberta, asa deitada - de cima',shot('flying','top',1400,flat)),('aberta - pairando, de cima',shot('hovering','top',1000,flat)),('fechada - de lado',shot('ground','side',800)),
       ('fechada - de cima',shot('ground','top',800)),('fechada - diagonal',shot('ground','iso',800)),('pairando - diagonal',shot('hovering','iso',800))]
H=360; ims=[]
for t,im in tiles:
    im=im.copy(); im.thumbnail((640,H)); c=Image.new('RGB',(im.width,H+26),(255,255,255)); c.paste(im,(0,26)); ImageDraw.Draw(c).text((6,6),t,fill=(0,0,0)); ims.append(c)
rows=[ims[:2],ims[2:]]
W=max(sum(i.width for i in r)+10*len(r) for r in rows)
sheet=Image.new('RGB',(W,len(rows)*(H+36)),(255,255,255)); y=0
for r in rows:
    x=0
    for i in r: sheet.paste(i,(x,y)); x+=i.width+10
    y+=H+36
sheet.save(out)
