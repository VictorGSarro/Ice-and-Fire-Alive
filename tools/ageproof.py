import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, uv, spikeages, texrender, concept_sheets as cs
from PIL import Image, ImageChops
J,t,col,out=sys.argv[1:5]
z=zipfile.ZipFile(J)
jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
g=jm('ground'); cubes=[]
def w(cs_):
    for c in cs_: cubes.append(c); w(c.get('children',[]))
w(g['cubes'])
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
qw=texrender.cube_quads(g,jm('walk1')); qh=texrender.cube_quads(g,jm('hovering')); wn=set()
def sub(cs_,inw):
    for c in cs_:
        i=inw or c['name'] in ('armR1','armL1')
        if i: wn.add(c['name'])
        sub(c.get('children',[]),i)
sub(g['cubes'],False)
nw=[x for x in qw if x[0] not in wn]
back=[x for x in texrender.cube_quads(g,g) if x[0].startswith(('spike','spk','Tail1','Tail2','Body','Neck','Head','Horn','Jaw','Teeth'))]
rows=[]
for s in range(1,6):
    tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{col}_{s}.png')))
    a=np.asarray(tex.convert('RGBA'))[:,:,3]; S=a.shape[1]//256
    vis=part=spk=0
    for cb in cubes:
        n=cb['name']; fr=[(a[y*S:(y+h)*S,x*S:(x+ww)*S]>0).mean() for x,y,ww,h in uv.faces(cb['txOffset'],cb['dimensions']).values() if ww>0 and h>0]
        if not fr or max(fr)==0: continue
        vis+=1; spk+=spikeages.is_spike(n) or bool(spikeages.SUF.search(n))
        if min(fr)<1 and not n.startswith(('Teeth','membrane')): part+=1
    big=crop(texrender.render(back,tex,'iso',2200,'')); W,H=big.size
    rows.append((f'Idade {s}: {vis} pecas visiveis, {spk} espinhos (1 modelo cada), {part} pecas com face vazia  |  pairando, andando sem asas, zoom','',[
        cs.fit(crop(texrender.render(qh,tex,'iso',1100,'')),w=470,h=230),
        cs.fit(crop(texrender.render(nw,tex,'side',1100,'')),w=470,h=230),
        cs.fit(big.crop((int(W*0.45),0,W,int(H*0.75))),w=470,h=230)]))
cs.sheet(rows,out,W=1480)
