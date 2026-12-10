import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender
from PIL import Image, ImageChops, ImageDraw
J=sys.argv[1]; out=sys.argv[2]; T=sys.argv[3] if len(sys.argv)>3 else 'firedragon'; TEX=sys.argv[4] if len(sys.argv)>4 else 'red_5'
z=zipfile.ZipFile(J)
def jm(p):
    return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{T}/{T}_{p}.tbl'))).read('model.json'))
tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{T}/{TEX}.png')))
def shot(pose,view,S):
    g=jm('ground'); q=texrender.cube_quads(g,jm(pose))
    im=texrender.render(q,tex,view,S,''); bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
tiles=[('aberta (voando) - de cima',shot('flying','top',900)),('aberta - de frente',shot('flying','front',700)),
       ('fechada (no chao) - de lado',shot('ground','side',700)),('fechada - de cima',shot('ground','top',700))]
H=380; ims=[]
for t,im in tiles:
    im=im.copy(); im.thumbnail((620,H)); c=Image.new('RGB',(im.width,H+28),(255,255,255)); c.paste(im,(0,28)); ImageDraw.Draw(c).text((6,6),t,fill=(0,0,0)); ims.append(c)
W=sum(i.width for i in ims[:2])+10; W=max(W,sum(i.width for i in ims[2:])+10)
sheet=Image.new('RGB',(W,2*(H+28)+10),(255,255,255)); x=0
for i in ims[:2]: sheet.paste(i,(x,0)); x+=i.width+10
x=0
for i in ims[2:]: sheet.paste(i,(x,H+38)); x+=i.width+10
sheet.save(out)
