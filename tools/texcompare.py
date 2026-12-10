import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, texrender
from tbl import proj
from PIL import Image
a,b,out=sys.argv[1:4]
combos=[('firedragon','red_4'),('icedragon','white_4'),('lightningdragon','copper_4')]
skip=('membrane','finger','Tail3','Tail4','Tail5','Club','Thigh','Leg','Toe')
views=('side','front','iso')
S=440
def jm(z,t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
W=Image.new('RGB',(S*len(views)*2,S*len(combos)),'white')
for r,(t,tex) in enumerate(combos):
    for k,jar in enumerate((a,b)):
        z=zipfile.ZipFile(jar); img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{tex}.png')))
        q=[x for x in texrender.cube_quads(jm(z,t,'ground'),jm(z,t,'walk1')) if not x[0].startswith(skip) and not (x[0].startswith('spike') and int(''.join(ch for ch in x[0][5:] if ch.isdigit()) or 0)>=10)]
        for i,v in enumerate(views):
            P=proj(v); pts=np.array([P(p) for _,qq,_ in q for p in qq])
            W.paste(texrender.render(q,img,v,S,f"{t} {tex} {('ORIGINAL','NOVO')[k]} {v}"),((k*len(views)+i)*S,r*S))
W.save(out)
