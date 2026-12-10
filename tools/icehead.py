import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops
J,out=sys.argv[1:3]; z=zipfile.ZipFile(J); t='icedragon'
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); bb=ImageChops.difference(im,bg).getbbox(); return im.crop(bb) if bb else im
g=json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json'))
q=[x for x in texrender.cube_quads(g,g) if x[0].startswith(('Neck','Head','Horn','Jaw','Teeth','BodyUpper'))]
rows=[]
for c in ('white','blue','sapphire','silver'):
    tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{c}_5.png')))
    ims=[]
    for v in ('side','iso','front'):
        im=crop(texrender.render(q,tex,v,1800,'')); W,H=im.size
        if v!='front': im=im.crop((int(W*0.45),0,W,H))
        ims.append(cs.fit(im,w=470,h=240))
    rows.append((f'gelo {c}: lado | 3/4 | frente','',ims))
cs.sheet(rows,out,W=1480)
