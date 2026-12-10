import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender
from PIL import Image, ImageDraw
a,b,out=sys.argv[1:4]
skip=('membrane','finger','arm','Claw','Tail','Club','Thigh','Leg','Toe','BodyLower')
def jm(z,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/firedragon/firedragon_{p}.tbl'))).read('model.json'))
S=460; views=('side','iso','top')
W=Image.new('RGB',(S*3,S*2),'white')
data=[]
for jar in (a,b):
    z=zipfile.ZipFile(jar); img=Image.open(io.BytesIO(z.read('assets/iceandfire/textures/models/firedragon/red_4.png')))
    q=[x for x in texrender.cube_quads(jm(z,'ground'),jm(z,'walk1')) if not x[0].startswith(skip) and not (x[0].startswith('spike') and int(''.join(c for c in x[0][5:] if c.isdigit()) or 99)>7)]
    data.append((q,img))
for i,v in enumerate(views):
    P=tbl.proj(v); pts=np.array([P(x) for q,_ in data for _,qq,_ in q for x in qq]); bd=(pts.min(0),pts.max(0))
    for k,(q,img) in enumerate(data):
        W.paste(texrender.render(q,img,v,S,f"{('ORIGINAL','NOVO')[k]} - {v}",bounds=bd),(i*S,k*S))
W.save(out)
