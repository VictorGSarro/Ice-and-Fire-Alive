import sys, io, json, zipfile, os; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, texrender
from tbl import proj
from PIL import Image
jar, t, tex, outdir = sys.argv[1:5]; PPU=16
z=zipfile.ZipFile(jar)
g=json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json'))
img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{tex}.png'))).convert('RGBA')
idx={}
def w(cs):
    for c in cs: idx[c['name']]=c; w(c.get('children',[]))
w(g['cubes'])
def part(name, keep_children):
    c=json.loads(json.dumps(idx[name]))
    c['position']=[0,0,0]; c['rotation']=[0,0,0]
    if keep_children=='all': pass
    else: c['children']=[ch for ch in c.get('children',[]) if ch['name'].startswith(keep_children)]
    return {'cubes':[c]}
PARTS=[('01_cabeca','Head','all'),('02_pescoco1','Neck1',('spike',)),('03_pescoco2','Neck2',('spike',)),
       ('04_pescoco3','Neck3',('spike',)),('05_peito','BodyUpper',('spike',)),('06_quadril','BodyLower',('spike',)),
       ('07_cauda1','Tail1',('spike',)),('08_cauda2','Tail2',('spike',)),('09_cauda3','Tail3',('spike',)),
       ('10_cauda4','Tail4',('spike',)),('11_cauda5','Tail5',('spike',)),('12_ponta_cauda','Club',('spike',)),
       ('13_perna','ThighR','all')]
P=proj('side')
def render(model):
    q=texrender.cube_quads(model,None)
    pts=np.array([P(v) for _,qq,_ in q for v in qq]); mn,mx=pts.min(0),pts.max(0)
    W=int(np.ceil((mx[0]-mn[0])*PPU))+4; H=int(np.ceil((mx[1]-mn[1])*PPU))+4
    T=np.array(img,float); TH,TW=T.shape[:2]; S=TW/256
    out=np.zeros((H,W,4)); zb=np.full((H,W),np.inf); yy,xx=np.mgrid[0:H,0:W]+0.5
    light=np.array([0.4,-0.8,-0.45]); light/=np.linalg.norm(light)
    for name,qd,uvs in q:
        qd=np.array(qd); n=np.cross(qd[1]-qd[0],qd[3]-qd[0]); nn=np.linalg.norm(n)
        if nn<1e-9: continue
        sh=0.6+0.5*abs(np.dot(n/nn,light))
        p=np.array([P(v) for v in qd]); p[:,0]=(p[:,0]-mn[0])*PPU+2; p[:,1]=(p[:,1]-mn[1])*PPU+2
        uv=np.array(uvs,float)*S
        for tri in ((0,1,2),(0,2,3)):
            t_=p[list(tri)]; tu=uv[list(tri)]
            x0,x1=int(max(0,t_[:,0].min())),int(min(W-1,t_[:,0].max()))+1; y0,y1=int(max(0,t_[:,1].min())),int(min(H-1,t_[:,1].max()))+1
            if x1<=x0 or y1<=y0: continue
            X=xx[y0:y1,x0:x1]; Y=yy[y0:y1,x0:x1]; (ax,ay,az),(bx,by,bz),(cx,cy,cz)=t_
            den=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy)
            if abs(den)<1e-9: continue
            l1=((by-cy)*(X-cx)+(cx-bx)*(Y-cy))/den; l2=((cy-ay)*(X-cx)+(ax-cx)*(Y-cy))/den; l3=1-l1-l2
            ins=(l1>=-1e-6)&(l2>=-1e-6)&(l3>=-1e-6); Z=l1*az+l2*bz+l3*cz
            U=np.clip((l1*tu[0,0]+l2*tu[1,0]+l3*tu[2,0]).astype(int),0,TW-1); V=np.clip((l1*tu[0,1]+l2*tu[1,1]+l3*tu[2,1]).astype(int),0,TH-1)
            col=T[V,U]; zs=zb[y0:y1,x0:x1]; upd=ins&(Z<=zs+1e-4)&(col[...,3]>25)
            zs[upd]=Z[upd]; o=out[y0:y1,x0:x1]; o[...,:3][upd]=np.clip(col[...,:3][upd]*sh,0,255); o[...,3][upd]=255
    return Image.fromarray(out.astype(np.uint8),'RGBA')
os.makedirs(outdir,exist_ok=True); ims=[]
for fn,name,keep in PARTS:
    c=idx[name]; im=render(part(name,keep)); im.save(f'{outdir}/{fn}.png'); ims.append((fn,im))
    print(fn, name, 'dims (larg,alt,compr)=',c['dimensions'], 'png',im.size)
# overview sheet: parts laid out left->right, head first
from PIL import ImageDraw
gap=24; Wt=sum(im.width for _,im in ims)+gap*(len(ims)+1); Ht=max(im.height for _,im in ims)+60
sheet=Image.new('RGBA',(Wt,Ht),(245,245,245,255)); d=ImageDraw.Draw(sheet); x=gap
for fn,im in ims:
    sheet.alpha_composite(im,(x,30+(Ht-60-im.height)//2)); d.text((x,8),fn[3:],fill=(0,0,0,255)); x+=im.width+gap
sheet.convert('RGB').save(f'{outdir}/../pecas_visao_geral.png')
