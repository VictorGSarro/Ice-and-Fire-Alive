import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender
from PIL import Image
a,b,out=sys.argv[1:4]
skip=('membrane','finger','armR2','armL2','Claw','Tail2','Tail3','Tail4','Tail5','Club','Toe')
def jm(z,t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
S=560; views=('side','front','iso')
W=Image.new('RGB',(S*3,S*2),'white')
for k,jar in enumerate((a,b)):
    z=zipfile.ZipFile(jar); img=Image.open(io.BytesIO(z.read('assets/iceandfire/textures/models/firedragon/red_4.png')))
    q=[x for x in texrender.cube_quads(jm(z,'firedragon','ground'),jm(z,'firedragon','walk1')) if not x[0].startswith(skip) and not (x[0].startswith('spike') and int(''.join(c for c in x[0][5:] if c.isdigit()) or 0)>=10)]
    for i,v in enumerate(views):
        W.paste(texrender.render(q,img,v,S,f"{('ORIGINAL','NOVO')[k]} - {v}"),(i*S,k*S))
W.save(out)
