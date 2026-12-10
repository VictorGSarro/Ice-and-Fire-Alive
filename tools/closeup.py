import sys, zipfile, io; sys.path.insert(0,'/home/claude/priv/tools')
import tbl, texprev
from PIL import Image
a,b,out=sys.argv[1:4]
skip=('membrane','finger','Tail3','Tail4','Tail5','Club')
S=520; views=('side','front','iso')
W=Image.new('RGB',(S*3,S*2),'white')
for k,jar in enumerate((a,b)):
    z=zipfile.ZipFile(jar); img=Image.open(io.BytesIO(z.read('assets/iceandfire/textures/models/firedragon/red_4.png')))
    m=texprev.jarmodel(z,'firedragon','ground'); p=texprev.jarmodel(z,'firedragon','walk1')
    bx=[x for x in texprev.colored(m,p,img) if not x[0].startswith(skip) and not (x[0].startswith('spike') and int(x[0][5:] or 0)>=10)]
    for i,v in enumerate(views):
        W.paste(tbl.render(bx,v,S,title=f"{('ORIGINAL','NOVO')[k]} - {v}"),(i*S,k*S))
W.save(out)
