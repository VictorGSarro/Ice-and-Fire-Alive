import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
out=sys.argv[1]; jars=sys.argv[2:]
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
rows=[]
for t,c in (('firedragon','red'),('icedragon','white'),('icedragon','sapphire'),('lightningdragon','electric'),('lightningdragon','copper')):
    ims=[]
    for J in jars:
        z=zipfile.ZipFile(J)
        jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
        g=jm('ground'); tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{c}_5.png')))
        qh=[x for x in texrender.cube_quads(g,g) if x[0].startswith(('Neck','Head','Horn','Jaw','Teeth','BodyUpper'))]
        qt=[x for x in texrender.cube_quads(g,g) if x[0].startswith(('Tail','Club','BodyLower','TailFin'))]
        ims.append(cs.fit(crop(texrender.render(qh,tex,'iso',1500,'')),w=360,h=190))
        ims.append(cs.fit(crop(texrender.render(qt,tex,'iso',1500,'')),w=360,h=190))
    rows.append((f'{t} {c}: ' + ' || '.join(f'{J.split("/")[-1]} cabeca/pescoco | cauda' for J in jars),'',ims))
cs.sheet(rows,out,W=1480)
