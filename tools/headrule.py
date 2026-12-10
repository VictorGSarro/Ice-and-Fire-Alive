import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs, features
from PIL import Image, ImageChops
A,B,out=sys.argv[1:4]
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
def load(J,t):
    z=zipfile.ZipFile(J)
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    tex=lambda n: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
    g=jm('ground'); H=features.find(g['cubes'],'Head'); names=set(features.all_named({'cubes':[H]}))
    return [x for x in texrender.cube_quads(g,g) if x[0] in names],tex
rows=[]
for t,b,nm in (('firedragon','red','Fogo'),('icedragon','white','Gelo'),('lightningdragon','electric','Raio')):
    qa,ta=load(A,t); qb,tb=load(B,t)
    ims=[cs.fit(crop(texrender.render(qa,ta(f'{b}_5'),'side',600,'')),w=230,h=180),cs.fit(crop(texrender.render(qb,tb(f'{b}_5'),'side',600,'')),w=230,h=180)]
    ims+=[cs.fit(crop(texrender.render(qb,tb(f'{b}_{s}'),'iso',600,'')),w=170,h=180) for s in (1,2,3,4,5)]
    rows.append((f'{nm}: antes | depois (de lado) || idades 1 2 3 4 5 (3/4)','',ims))
cs.sheet(rows,out,W=1480)
