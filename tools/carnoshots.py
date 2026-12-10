import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs, features
from PIL import Image, ImageChops
out=sys.argv[3]
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
def load(J):
    z=zipfile.ZipFile(J); t='lightningdragon'
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    tex=lambda n: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
    g=jm('ground'); H=features.find(g['cubes'],'Head'); names=set(features.all_named({'cubes':[H]}))
    q=[x for x in texrender.cube_quads(g,g) if x[0] in names]
    full=[x for x in texrender.cube_quads(g,jm('walk1')) if not x[0].startswith(('membrane','finger','armL','ClawL','armR','ClawR'))]
    return q,full,tex
rows=[]
qa,fa,ta=load(sys.argv[1]); qb,fb,tb=load(sys.argv[2])
rows.append(('Cabeca do raio adulto: antes | depois (de lado)','',[cs.fit(crop(texrender.render(qa,ta('electric_5'),'side',700,'')),w=360,h=260),
             cs.fit(crop(texrender.render(qb,tb('electric_5'),'side',700,'')),w=360,h=260)]))
rows.append(('Depois: 3/4 | de frente | de cima','',[cs.fit(crop(texrender.render(qb,tb('electric_5'),v,700,'')),w=360,h=260) for v in ('iso','front','top')]))
rows.append(('Por idade (3/4): 1 | 2 | 3 | 4 | 5','1 e 2 so o chifrinho; do 3 em diante os chifres grandes crescendo',
             [cs.fit(crop(texrender.render(qb,tb(f'electric_{s}'),'iso',600,'')),w=270,h=220) for s in (1,2,3,4,5)]))
rows.append(('Raio adulto inteiro, sem asas','',[cs.fit(crop(texrender.render(fb,tb('electric_5'),'side',1300,'')),w=1100,h=300)]))
cs.sheet(rows,out,W=1480)
