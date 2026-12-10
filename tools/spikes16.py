import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, tbl, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]; z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
rows=[]
for t,c,nm,txt in (('firedragon','red','Fogo','intercalado: pescoço 2 meio maior | assento baixo | peito meio maior | quadril laterais maiores | cauda 1 meio | cauda 2 laterais | cauda 3 meio'),
                   ('icedragon','white','Gelo','fileira do meio sempre maior'),
                   ('lightningdragon','electric','Raio','laterais sempre maiores que o meio')):
    q=[x for x in texrender.cube_quads(jm(t,'ground'),jm(t,'walk1')) if not x[0].startswith(NOW)]
    a=cs.fit(crop(texrender.render(q,tex(t,f'{c}_5'),'side',1300,'')),w=480,h=230)
    b=cs.fit(crop(texrender.render(q,tex(t,f'{c}_5'),'iso',1300,'')),w=480,h=230)
    c3=cs.fit(crop(texrender.render(q,tex(t,f'{c}_5'),'top',1300,'')),w=480,h=230)
    rows.append((f'{nm} adulto, sem asas: de lado | em 3/4 | de cima',txt,[a,b,c3]))
cs.sheet(rows,out,W=1480)
