import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
out=sys.argv[1]; jars=sys.argv[2:]
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
rows=[]
for t,b,n in (('icedragon','white_5',4),('lightningdragon','electric_5',3)):
    for jar in jars:
        z=zipfile.ZipFile(jar)
        jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
        tx=lambda nm: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{nm}.png'))).convert('RGBA')
        g=jm('ground'); keep=set()
        def w(cs_,par=None):
            for c in cs_:
                if c['name'] in ('BodyUpper','Neck1','Neck2','Neck3','Head','HeadFront','Jaw') or (par in ('Neck1','Neck2','Neck3','Head','HeadFront','Jaw') ): keep.add(c['name'])
                w(c.get('children',[]),c['name'])
        w(g['cubes'])
        img=tx(b).copy()
        for part in ('tail','body','neck','head'): img.alpha_composite(tx(f'armor_{part}_{n}'))
        q=[x for x in texrender.cube_quads(g,jm('walk1')) if x[0] in keep]
        lab='original' if 'uploads' in jar else 'novo'
        rows.append((f'{t} {lab}','lado | diagonal | cima',[cs.fit(crop(texrender.render(q,img,v,700,'')),w=470) for v in ('side','iso','top')]))
cs.sheet(rows,out,W=1480)
