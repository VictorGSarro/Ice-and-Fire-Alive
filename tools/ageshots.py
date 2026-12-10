import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J,out=sys.argv[1:3]; z=zipfile.ZipFile(J)
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
rows=[]
for t,c in (('firedragon','red'),('icedragon','white'),('lightningdragon','electric')):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    g=jm('ground'); q=[x for x in texrender.cube_quads(g,jm('walk1')) if not x[0].startswith(('membrane','finger','armL','armR'))]
    rows.append((f'{t}: idades 1 a 5 (sem asas, mesmo tamanho pra comparar)','',[cs.fit(crop(texrender.render(q,Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{c}_{s}.png'))),'iso',1000,'')),w=285,h=200) for s in range(1,6)]))
cs.sheet(rows,out,W=1480)
