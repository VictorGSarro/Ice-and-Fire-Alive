import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, texrender, concept_sheets as cs
from PIL import Image
from scipy import ndimage
J=sys.argv[1]; out=sys.argv[2]; stage=sys.argv[3] if len(sys.argv)>3 else '5'
z=zipfile.ZipFile(J); W=('membrane','finger','armL','armR')
def mark(t,c,p,v):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    g=jm('ground'); tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{c}_{stage}.png')))
    q=[x for x in texrender.cube_quads(g,jm(p)) if x[0].startswith(W)]
    im=np.asarray(texrender.render(q,tex,v,800,'').convert('RGB')).copy()
    bg=(np.abs(im.astype(int)-245).sum(2)<6); lab,n=ndimage.label(bg)
    border=set(np.unique(np.concatenate([lab[0],lab[-1],lab[:,0],lab[:,-1]])))
    for i in range(1,n+1):
        if i not in border: im[lab==i]=(0,220,0)
    return Image.fromarray(im)
rows=[]
for t,c in (('firedragon','red'),('icedragon','white'),('lightningdragon','electric')):
    rows.append((t+' buracos em verde: pairando de cima | voando de baixo | parado de cima','',[cs.fit(mark(t,c,p,v),w=480,h=330) for p,v in (('hovering','top'),('flying','below'),('ground','top'))]))
cs.sheet(rows,out,W=1480)
