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
T=(('firedragon','red','Fogo'),('icedragon','white','Gelo'),('lightningdragon','electric','Raio'))
Q=[[x for x in texrender.cube_quads(jm(t,'ground'),jm(t,'walk1')) if not x[0].startswith(NOW)] for t,_,_ in T]
P=tbl.proj('top'); pts=np.array([P(v) for q in Q for _,qq,_ in q for v in qq]); bd=(pts.min(0),pts.max(0))
rows=[]
for (t,c,nm),q in zip(T,Q):
    rows.append((f'{nm} adulto - de cima, sem asas','mesma escala para os tres',[cs.fit(crop(texrender.render(q,tex(t,f'{c}_5'),'top',1500,'',bounds=bd)),w=1440)]))
ims=[cs.fit(crop(texrender.render(Q[0],tex('firedragon',f'red_{s}'),'side',900,'')),w=280) for s in (1,2,3,4,5)]
rows.append(('Fogo por idade, de lado: 1 | 2 | 3 | 4 | 5','todos do mesmo tamanho aqui so pra comparar os espinhos',ims))
ims=[cs.fit(crop(texrender.render(Q[2],tex('lightningdragon','electric_5'),'side',1300,'')),w=1440)]
rows.append(('Raio adulto, de lado (espinhos menores)','',ims))
cs.sheet(rows,out,W=1480)
