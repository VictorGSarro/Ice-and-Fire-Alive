import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J,out=sys.argv[1:3]; cols=sys.argv[3].split(',') if len(sys.argv)>3 else ['red','white','electric']
z=zipfile.ZipFile(J)
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
rows=[]
for t,c in zip(('firedragon','icedragon','lightningdragon'),cols):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    tex=lambda n: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
    g=jm('ground'); qw=texrender.cube_quads(g,jm('walk1')); qf=texrender.cube_quads(g,jm('hovering'))
    rows.append((f'{t} {c} adulto: andando de lado | 3/4 | pairando de cima','',[cs.fit(crop(texrender.render(qw,tex(f'{c}_5'),'side',1400,'')),w=480,h=260),
        cs.fit(crop(texrender.render(qw,tex(f'{c}_5'),'iso',1400,'')),w=480,h=260),cs.fit(crop(texrender.render(qf,tex(f'{c}_5'),'top',1400,'')),w=480,h=260)]))
cs.sheet(rows,out,W=1480)
