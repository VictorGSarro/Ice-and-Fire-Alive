import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; z=zipfile.ZipFile(J)
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png'))).convert('RGBA')
def comp(base,k):
    t,c=base; b=tex(t,f'{c}_5').copy()
    for part in ('head','neck','body','tail'):
        a=tex(t,f'armor_{part}_{k}').resize(b.size,Image.NEAREST); b.alpha_composite(a)
    return b
rows=[];srows=[]
for t,c,ks in (('firedragon','red',(1,4,8)),('icedragon','blue',(2,5,7)),('lightningdragon','electric',(3,6,8))):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    g=jm('ground'); q=texrender.cube_quads(g,jm('walk1'))
    wn=set()
    def sub(cs_,inw):
        for cc in cs_:
            i=inw or cc['name'] in ('armR1','armL1')
            if i: wn.add(cc['name'])
            sub(cc.get('children',[]),i)
    sub(g['cubes'],False); nw=[x for x in q if x[0] not in wn]
    rows.append((f'{t} {c} com armaduras '+' | '.join(map(str,ks))+' (sem asas, 3/4)','',[cs.fit(crop(texrender.render(nw,comp((t,c),k),'iso',1300,'')),w=470,h=230) for k in ks]))
    rows.append((f'{t} armadura {ks[0]}: de lado | por baixo | de cima','',[cs.fit(crop(texrender.render(nw,comp((t,c),ks[0]),v,1300,'')),w=470,h=200) for v in ('side','below','top')]))
    sk={'firedragon':'fire_skeleton','icedragon':'ice_skeleton','lightningdragon':'lightning_skeleton'}[t]
    qd=texrender.cube_quads(g,jm('dead'))
    srows.append((f'{t} esqueleto (pose morto): idades 1 | 3 | 5  + idade 5 de cima','',[cs.fit(crop(texrender.render(qd,tex(t,f'{sk}_{s}'),'iso',1200,'')),w=355,h=230) for s in (1,3,5)]+[cs.fit(crop(texrender.render(qd,tex(t,f'{sk}_5'),'top',1200,'')),w=355,h=230)]))
cs.sheet(rows,'/home/claude/priv/out/armaduras_v27.png',W=1480)
cs.sheet(srows,'/home/claude/priv/out/esqueletos_v27.png',W=1480)
