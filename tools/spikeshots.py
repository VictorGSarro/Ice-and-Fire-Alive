import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
def shot(t,tx,pose,view,S,skip=NOW):
    q=[x for x in texrender.cube_quads(jm(t,'ground'),jm(t,pose)) if not x[0].startswith(skip)]
    return crop(texrender.render(q,tex(t,tx),view,S,''))
rows=[]
for t,c,nm in (('firedragon','red','Fogo'),('icedragon','white','Gelo'),('lightningdragon','electric','Raio')):
    rows.append((f'{nm} adulto (idade 5) - de lado','',[cs.fit(shot(t,f'{c}_5','walk1','side',1300),w=1440)]))
    rows.append((f'{nm} adulto - diagonal (fileiras laterais)','',[cs.fit(shot(t,f'{c}_5','walk1','iso',1300),w=1100)]))
# ages, fire
ims=[cs.fit(shot('firedragon',f'red_{s}','walk1','side',900),w=470) for s in (1,3,5)]
rows.append(('Fogo por idade: filhote (1) | jovem (3) | adulto (5)','na escala real o filhote e bem menor; aqui estao do mesmo tamanho pra comparar os espinhos',ims))
cs.sheet(rows,out,W=1480)
