import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; z=zipfile.ZipFile(J)
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
COL={'firedragon':('Fogo',['red','green','bronze','gray']),'icedragon':('Gelo',['white','blue','sapphire','silver']),'lightningdragon':('Raio (skin nova)',['electric','amythest','copper','black'])}
WING=('membrane','finger','armL','armR')
A=[];B=[]
for t,(nm,cols) in COL.items():
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    tex=lambda n: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
    g=jm('ground'); qh=texrender.cube_quads(g,jm('hovering')); qw=texrender.cube_quads(g,jm('walk1'))
    A.append((f'{nm}: {" | ".join(cols)} (pairando, 3/4)','',[cs.fit(crop(texrender.render(qh,tex(f'{c}_5'),'iso',1100,'')),w=360,h=250) for c in cols]))
    wn=set()
    def sub(cs,inw):
        for c in cs:
            i=inw or c['name'] in ('armR1','armL1'); 
            if i: wn.add(c['name'])
            sub(c.get('children',[]),i)
    sub(g['cubes'],False)
    nw=[x for x in qw if x[0] not in wn]
    B.append((f'{nm}: idades 1 a 5, sem asas','',[cs.fit(crop(texrender.render(nw,tex(f'{cols[0]}_{s}'),'side',1000,'')),w=268,h=150) for s in range(1,6)]))
    B.append((f'{nm}: adulto de cima, sem asas (pescoco e cauda)','',[cs.fit(crop(texrender.render(nw,tex(f'{cols[0]}_5'),'top',1800,'')),w=1440,h=230)]))
cs.sheet(A,'/home/claude/priv/out/skins_v20.png',W=1480)
cs.sheet(B,'/home/claude/priv/out/idades_v20.png',W=1480)
