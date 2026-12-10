import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
WING=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
rows=[]
for t,base,nm,n in (('firedragon','red_5','Fogo',2),('icedragon','white_5','Gelo',4),('lightningdragon','electric_5','Raio',3)):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    tx=lambda nn: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{nn}.png'))).convert('RGBA')
    g=jm('ground')
    walk=[x for x in texrender.cube_quads(g,jm('walk1')) if not x[0].startswith(WING)]
    fly=texrender.cube_quads(g,jm('flight3'))
    plain=tx(base); arm=plain.copy()
    for part in ('tail','body','neck','head'): arm.alpha_composite(tx(f'armor_{part}_{n}'))
    for lab,img in (('sem armadura',plain),('com armadura',arm)):
        rows.append((f'{nm} - {lab}','andando, de lado (asas ocultas) | voando, na diagonal',
                     [cs.fit(crop(texrender.render(walk,img,'side',1000,'')),w=860,h=300),
                      cs.fit(crop(texrender.render(fly,img,'iso',900,'')),w=560,h=300)]))
cs.sheet(rows,out,W=1480)
