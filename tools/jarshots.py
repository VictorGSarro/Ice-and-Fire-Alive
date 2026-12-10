import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def shot(t,texn,pose,view,S,skip=(),only=None):
    g=jm(t,'ground'); q=texrender.cube_quads(g,jm(t,pose))
    if skip: q=[x for x in q if not x[0].startswith(skip)]
    if only: q=[x for x in q if x[0] in only]
    im=texrender.render(q,tex(t,texn),view,S,''); bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
tipnames={'Tail4','Tail5','Club'}
g=jm('firedragon','ground')
def w(cs_,inh=False):
    for c in cs_:
        if inh or c['name']=='Club': tipnames.add(c['name'])
        w(c.get('children',[]), inh or c['name']=='Club')
w(g['cubes'])
rows=[
 ('Fogo - de lado (andando, sem asas)','',[cs.fit(shot('firedragon','red_4','walk1','side',1100,NOW),w=900)]),
 ('Fogo - de cima (sem asas)','larguras: peito 9, quadril 7, pescoco 6-6-5, cauda 6-5-5-5-4, ponta 3',[cs.fit(shot('firedragon','red_4','walk1','top',1100,NOW),w=900)]),
 ('Fogo - diagonal com asas | ponta da cauda (espinhos nos 4 lados)','',[cs.fit(shot('firedragon','red_4','walk1','iso',1000),w=700),
     cs.fit(shot('firedragon','red_4','ground','front',600,only=tipnames),h=300), cs.fit(shot('firedragon','red_4','ground','iso',600,only=tipnames),h=300)]),
 ('Gelo e Raio - de lado (andando, sem asas)','',[cs.fit(shot('icedragon','blue_4','walk1','side',1000,NOW),w=700),cs.fit(shot('lightningdragon','electric_4','walk1','side',1000,NOW),w=700)]),
]
cs.sheet(rows,out,W=1460)
