import sys, io, json, zipfile, copy; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, texrender, tbl
from PIL import Image, ImageDraw
J='/home/claude/priv/out/iceandfire-neoforge-2.1.13-beta.17-1.21.1-GoT.jar'
z=zipfile.ZipFile(J); t='firedragon'
def jm(p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
g=jm('ground'); img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/red_4.png')))
def lerp(a,b,f):
    out=copy.deepcopy(a)
    def idx(cs,d):
        for c in cs: d.setdefault(c['name'],[]).append(c); idx(c.get('children',[]),d)
    da={}; db={}; idx(out['cubes'],da); idx(b['cubes'],db)
    for n,lst in da.items():
        if n not in db: continue
        for i,c in enumerate(lst):
            cb=db[n][min(i,len(db[n])-1)]
            c['rotation']=[x+(y-x)*f for x,y in zip(c['rotation'],cb['rotation'])]
            c['position']=[x+(y-x)*f for x,y in zip(c['position'],cb['position'])]
    return out
def cycle(poses, steps, view, S, out, bounds_pad=1.05, ms=60):
    P=[jm(p) for p in poses]; frames=[]
    allq=[]
    seq=[]
    for i in range(len(P)):
        a,b=P[i],P[(i+1)%len(P)]
        for s in range(steps):
            f=s/steps; f=0.5-0.5*np.cos(np.pi*f)   # ease
            seq.append(lerp(a,b,f))
    qs=[texrender.cube_quads(g,p) for p in seq]
    Pj=tbl.proj(view); pts=np.array([Pj(v) for q in qs for _,qq,_ in q for v in qq]); bd=(pts.min(0),pts.max(0))
    for q in qs: frames.append(texrender.render(q,img,view,S,'',bounds=bd).convert('P',palette=Image.ADAPTIVE,colors=128))
    frames[0].save(out,save_all=True,append_images=frames[1:],duration=ms,loop=0,disposal=2)
    return len(frames)
if __name__=='__main__':
    print(cycle(['walk1','walk2','walk3','walk4'],6,'side',420,'/home/claude/priv/out/anim_andando.gif',ms=70))
    print(cycle(['flight1','flight2','flight3','flight4','flight5','flight6'],4,'iso',420,'/home/claude/priv/out/anim_voando.gif',ms=60))
