import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def tex(t,n): return Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png')))
def sub(g,roots):
    out=set()
    def w(cs_,inh=False):
        for c in cs_:
            h=inh or c['name'] in roots
            if h: out.add(c['name'])
            w(c.get('children',[]),h)
    w(g['cubes']); return out
def shot(t,texn,pose,view,S,only):
    g=jm(t,'ground'); q=[x for x in texrender.cube_quads(g,jm(t,pose)) if x[0] in only]
    im=texrender.render(q,tex(t,texn),view,S,''); bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
rows=[]
for t,tx in (('firedragon','red_4'),('icedragon','white_4'),('lightningdragon','electric_4')):
    g=jm(t,'ground'); only=sub(g,('Neck2',))
    rows.append((t,'cabeca+pescoco: lado | diagonal | frente | mordendo(lado)',[cs.fit(shot(t,tx,'walk1',v,700,only),h=280) for v in ('side','iso','front')]+[cs.fit(shot(t,tx,'bite2','side',700,only),h=280)]))
cs.sheet(rows,out,W=1500)
