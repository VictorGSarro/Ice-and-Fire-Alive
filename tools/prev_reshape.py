import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import tbl, reshape, repack, texrender
from PIL import Image
base='/home/claude/iaf/assets/iceandfire/'
def models(t, pose, tex):
    g=tbl.load(f'{base}models/tabula/{t}/{t}_ground.tbl'); p=tbl.load(f'{base}models/tabula/{t}/{t}_{pose}.tbl')
    P=reshape.plan(g); nt,gr=repack.allocate(g,{n:v[0] for n,v in P.items()})
    img=Image.open(f'{base}textures/models/{t}/{tex}.png').convert('RGBA')
    img2=repack.paint(img.copy(),gr,nt)
    return (g,p,img),(reshape.apply(g,P,nt),reshape.apply(p,P),img2)
if __name__=='__main__':
    t,tex,poses,views,out=sys.argv[1],sys.argv[2],sys.argv[3].split(','),sys.argv[4].split(','),sys.argv[5]
    S=int(sys.argv[6]) if len(sys.argv)>6 else 500
    W=Image.new('RGB',(S*len(views)*2,S*len(poses)),'white')
    for r,pose in enumerate(poses):
        ms=models(t,pose,tex); qs=[texrender.cube_quads(g,p) for g,p,_ in ms]
        for i,v in enumerate(views):
            P=tbl.proj(v); import numpy as np
            pts=np.array([P(x) for q in qs for _,qq,_ in q for x in qq]); b=(pts.min(0),pts.max(0))
            for k,((g,p,img),q) in enumerate(zip(ms,qs)):
                W.paste(texrender.render(q,img,v,S,f"{t} {pose} {('ORIGINAL','NOVO')[k]} {v}",bounds=b),((k*len(views)+i)*S,r*S))
    W.save(out)
