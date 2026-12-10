import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, uv, features
from PIL import Image
J=sys.argv[1]; z=zipfile.ZipFile(J)
for t,c in (('firedragon','red'),('icedragon','white'),('lightningdragon','electric')):
    g=json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json'))
    a=np.asarray(Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{c}_5.png'))).convert('RGBA')).astype(float); S=a.shape[1]//256
    nm=features.all_named(g)
    thick=[n for n,cb in nm.items() if n.startswith(('spike','spk')) and '_a' not in n and cb['dimensions'][0]>=2]
    bad=[]
    for n,cb in nm.items():
        if n.startswith(('membrane','Teeth','spike','spk','finger')) : continue
        f=uv.faces(cb['txOffset'],cb['dimensions']); m={}
        for k,(x,y,w,h) in f.items():
            if w>0 and h>0:
                r=a[y*S:(y+h)*S,x*S:(x+w)*S]; r=r[r[...,3]>0]
                if len(r): m[k]=r[:,:3].mean(0)
        if 'right' in m and 'left' in m:
            d=np.abs(m['right']-m['left']).max()
            if d>20: bad.append((n,'dir/esq',int(d)))
        sides=[m[k] for k in ('right','left','front','back') if k in m]
        if 'top' in m and sides and (0.299*m['top'][0]+0.587*m['top'][1]) > 1.6*np.mean([0.299*s[0]+0.587*s[1] for s in sides])+10: bad.append((n,'topo claro'))
    print(t,'espinhos grossos:',thick,'| faces destoando:',bad)
