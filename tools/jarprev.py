import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender
from PIL import Image
a,b,out=sys.argv[1:4]
rows=[('firedragon','red_4','flight3','top'),('firedragon','red_4','walk1','iso'),
      ('icedragon','blue_4','flight3','iso'),('lightningdragon','electric_4','hovering','front')]
S=480
def jm(z,t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
W=Image.new('RGB',(S*2,S*len(rows)),'white')
za,zb=zipfile.ZipFile(a),zipfile.ZipFile(b)
for r,(t,tex,pose,v) in enumerate(rows):
    data=[]
    for z in (za,zb):
        img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{tex}.png')))
        data.append((texrender.cube_quads(jm(z,t,'ground'),jm(z,t,pose)),img))
    P=tbl.proj(v); pts=np.array([P(x) for q,_ in data for _,qq,_ in q for x in qq]); bd=(pts.min(0),pts.max(0))
    for k,(q,img) in enumerate(data):
        W.paste(texrender.render(q,img,v,S,f"{('ORIGINAL','NOVO')[k]} - {t} {pose}",bounds=bd),(k*S,r*S))
W.save(out)
