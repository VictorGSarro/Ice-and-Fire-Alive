import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png'))).convert('RGBA')
def armored(t,base,n):
    im=tex(t,base).copy()
    for part in ('tail','body','neck','head'):
        im.alpha_composite(tex(t,f'armor_{part}_{n}'))
    return im
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
T=(('firedragon','red_5','Fogo'),('icedragon','white_5','Gelo'),('lightningdragon','electric_5','Raio'))
rows=[]
for t,b,nm in T:
    g=jm(t,'ground'); q=[x for x in texrender.cube_quads(g,jm(t,'walk1')) if not x[0].startswith(NOW)]
    qa=texrender.cube_quads(g,jm(t,'walk1'))
    img=armored(t,b,{'firedragon':2,'icedragon':4,'lightningdragon':3}[t])
    rows.append((f'{nm} com armadura completa - de lado (sem asas) | diagonal (com asas)','',[cs.fit(crop(texrender.render(q,img,'side',1200,'')),w=820),cs.fit(crop(texrender.render(qa,img,'iso',1000,'')),w=600)]))
    rows.append((f'{nm} com armadura - de cima (sem asas)','',[cs.fit(crop(texrender.render(q,img,'top',1300,'')),w=1440)]))
cs.sheet(rows,out,W=1480)
