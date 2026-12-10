import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png'))).convert('RGBA')
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
T=(('firedragon','red_5','Fogo',2),('icedragon','white_5','Gelo',4),('lightningdragon','electric_5','Raio',3))
Q=[[x for x in texrender.cube_quads(jm(t,'ground'),jm(t,'walk1')) if not x[0].startswith(NOW)] for t,_,_,_ in T]
P=tbl.proj('below'); pts=np.array([P(v) for q in Q for _,qq,_ in q for v in qq]); bd=(pts.min(0),pts.max(0))
rows=[]
for (t,b,nm,n),q in zip(T,Q):
    plain=tex(t,b); arm=plain.copy()
    for p in ('tail','body','neck','head'): arm.alpha_composite(tex(t,f'armor_{p}_{n}'))
    rows.append((f'{nm} - por baixo, com armadura (sem asas)','mesma escala para os tres',[cs.fit(crop(texrender.render(q,arm,'below',1500,'',bounds=bd)),w=1440)]))
    rows.append((f'{nm} - por baixo, sem armadura','',[cs.fit(crop(texrender.render(q,plain,'below',1500,'',bounds=bd)),w=1440)]))
cs.sheet(rows,out,W=1480)
