import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]; which=sys.argv[3] if len(sys.argv)>3 else 'all'
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
NOW=('membrane','finger','armL','ClawL','armR','ClawR')
def sub(g,roots):
    out=set()
    def w(cs_,inh=False):
        for c in cs_:
            h=inh or c['name'] in roots
            if h: out.add(c['name'])
            w(c.get('children',[]),h)
    w(g['cubes']); return out
def shot(t,texn,pose,view,S,skip=(),only=None):
    g=jm(t,'ground'); q=texrender.cube_quads(g,jm(t,pose))
    if skip: q=[x for x in q if not x[0].startswith(skip)]
    if only: q=[x for x in q if x[0] in only]
    im=texrender.render(q,tex(t,texn),view,S,''); bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
rows=[]
for t,tx in (('firedragon','red_4'),('icedragon','white_4'),('lightningdragon','electric_4')):
    g=jm(t,'ground'); head=sub(g,('Head','Neck3'))-{n for n in sub(g,('Neck3',)) if n.startswith('spike') and n not in ('spike1','spike2')}
    tail=sub(g,('Tail5',))
    ims=[cs.fit(shot(t,tx,'walk1','side',1100,NOW),w=560),
         cs.fit(shot(t,tx,'walk1','side',600,only=head),h=190), cs.fit(shot(t,tx,'walk1','iso',600,only=head),h=190),
         cs.fit(shot(t,tx,'ground','iso',600,only=tail),h=150)]
    rows.append((t,'de lado sem asas | cabeca de lado | cabeca diagonal | ponta da cauda',ims))
    rows.append(('', 'diagonal com asas | voando de cima', [cs.fit(shot(t,tx,'walk1','iso',1000),w=560), cs.fit(shot(t,tx,'flight3','top',1000),w=360)]))
cs.sheet(rows,out,W=1500)
