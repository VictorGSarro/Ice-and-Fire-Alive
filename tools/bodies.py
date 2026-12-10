import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
TYPES=(('firedragon','red_4','Fogo'),('icedragon','white_4','Gelo'),('lightningdragon','electric_4','Raio'))
# same scale for all three in each view, so sizes compare directly
def quads(t,pose,skip):
    q=texrender.cube_quads(jm(t,'ground'),jm(t,pose))
    return [x for x in q if not x[0].startswith(skip)] if skip else q
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
rows=[]
for view,pose,skip,lab in (('side','walk1',NOW,'De lado, andando, sem asas'),('top','walk1',NOW,'De cima, sem asas'),('iso','walk1',(),'Diagonal, com asas')):
    Q=[quads(t,pose,skip) for t,_,_ in TYPES]
    P=tbl.proj(view); pts=np.array([P(v) for q in Q for _,qq,_ in q for v in qq]); bd=(pts.min(0),pts.max(0))
    ims=[]
    for (t,tx,nm),q in zip(TYPES,Q):
        ims.append(crop(texrender.render(q,tex(t,tx),view,1300,'',bounds=bd)))
    r=1440/sum(max(i.width,1) for i in ims) if view!='side' else None
    for (t,tx,nm),im in zip(TYPES,ims):
        rows.append((f'{nm} - {lab}','mesma escala para os tres',[cs.fit(im,w=int(1440*im.width/max(x.width for x in ims)))]))
cs.sheet(rows,out,W=1480)
