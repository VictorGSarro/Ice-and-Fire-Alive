import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J,out=sys.argv[1:3]; z=zipfile.ZipFile(J)
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
rows=[]
for t,cols in (('firedragon',['red','green']),('icedragon',['white','blue','sapphire','silver']),('lightningdragon',['electric','amythest','copper','black'])):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    g=jm('ground'); wn=set()
    def sub(cs_,inw):
        for c in cs_:
            i=inw or c['name'] in ('armR1','armL1')
            if i: wn.add(c['name'])
            sub(c.get('children',[]),i)
    sub(g['cubes'],False)
    q=[x for x in texrender.cube_quads(g,g) if x[0] not in wn and not x[0].startswith(('spike','spk','TailTip'))]
    ims=[]
    for c in cols:
        tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{c}_5.png')))
        ims.append(cs.fit(crop(texrender.render(q,tex,'iso',1000,'')),w=360,h=200))
    rows.append((f'{t}: {" | ".join(cols)} sem asas e sem espinhos (3/4 de cima)','',ims))
cs.sheet(rows,out,W=1480)
