import json, zipfile, math, sys
import numpy as np
from PIL import Image, ImageDraw

def load(path):
    with zipfile.ZipFile(path) as z:
        return json.loads(z.read('model.json'))

def rotm(rx, ry, rz):
    cx,sx=math.cos(rx),math.sin(rx); cy,sy=math.cos(ry),math.sin(ry); cz,sz=math.cos(rz),math.sin(rz)
    Rx=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
    Ry=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    Rz=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])
    return Rz@Ry@Rx  # MC: rotate Z, then Y, then X

def boxes(model, pose=None):
    """yield (name, 8 corners world) ; geometry from model, position/rotation from pose (if given)"""
    pcubes={}
    if pose:
        def idx(cs):
            for c in cs: pcubes[c['name']]=c; idx(c.get('children',[]))
        idx(pose['cubes'])
    out=[]
    def walk(cs, M, T):
        for c in cs:
            src=pcubes.get(c['name'],c)
            p=np.array(src['position'],float); r=np.radians(src['rotation'])
            T2=T+M@p; M2=M@rotm(*r)
            o=np.array(c['offset'],float); d=np.array(c['dimensions'],float)
            if not c.get('hidden'):
                cs8=[o+d*np.array([i,j,k]) for i in (0,1) for j in (0,1) for k in (0,1)]
                out.append((c['name'],np.array([T2+M2@v for v in cs8])))
            walk(c.get('children',[]),M2,T2)
    walk(model['cubes'],np.eye(3),np.zeros(3))
    return out

FACES=[(0,1,3,2),(4,5,7,6),(0,1,5,4),(2,3,7,6),(0,2,6,4),(1,3,7,5)]
PAL=[(220,110,50),(230,170,40),(200,80,120),(90,170,90),(80,150,220),(170,110,220),(220,200,80),(100,200,200)]
def proj(view):
    if view=='side': return lambda v:np.array([-v[2],v[1],v[0]])
    if view=='front': return lambda v:np.array([v[0],v[1],v[2]])
    if view=='top': return lambda v:np.array([-v[2],v[0],v[1]])
    if view=='below': return lambda v:np.array([-v[2],v[0],-v[1]])
    a,b=np.radians(35),np.radians(20)
    def P(v):
        x=-v[2]*np.cos(a)+v[0]*np.sin(a); z0=v[2]*np.sin(a)+v[0]*np.cos(a)
        y=v[1]*np.cos(b)-z0*np.sin(b); z=v[1]*np.sin(b)+z0*np.cos(b)
        return np.array([x,y,-z])
    return P
def render(bx, view='side', size=600, highlight=(), title='', bounds=None):
    P=proj(view); light=np.array([0.4,-0.8,-0.45]); light/=np.linalg.norm(light)
    allp=np.array([P(v) for it in bx for v in it[1]])
    mn=allp.min(0); mx=allp.max(0)
    if bounds is not None: mn,mx=bounds
    span=max(mx[0]-mn[0],mx[1]-mn[1])*1.08
    sc=size/span; cx=(mn[0]+mx[0])/2; cy=(mn[1]+mx[1])/2
    img=np.full((size,size,3),250,np.uint8); zb=np.full((size,size),np.inf)
    yy,xx=np.mgrid[0:size,0:size]+0.5
    hl=list(highlight)
    for item in bx:
        name,b=item[0],item[1]; fcols=item[2] if len(item)>2 else None
        cen=b.mean(0)
        base=np.array(PAL[hl.index(name)%len(PAL)] if name in hl else (150,158,168),float)
        for fi,f in enumerate(FACES):
            if fcols is not None: base=np.array(fcols[fi],float)
            pts=b[list(f)]
            n=np.cross(pts[1]-pts[0],pts[3]-pts[0]); nn=np.linalg.norm(n)
            if nn<1e-9: continue
            n/=nn
            if np.dot(n,pts.mean(0)-cen)<0: n=-n
            sh=0.55+0.6*max(0,np.dot(n,-light))
            col=np.clip(base*sh,0,255)
            q=np.array([P(v) for v in pts]); q[:,0]=(q[:,0]-cx)*sc+size/2; q[:,1]=(q[:,1]-cy)*sc+size/2
            for tri in ((0,1,2),(0,2,3)):
                t=q[list(tri)]
                x0,x1=int(max(0,t[:,0].min())),int(min(size-1,t[:,0].max()))+1
                y0,y1=int(max(0,t[:,1].min())),int(min(size-1,t[:,1].max()))+1
                if x1<=x0 or y1<=y0: continue
                X=xx[y0:y1,x0:x1]; Y=yy[y0:y1,x0:x1]
                (ax,ay,az),(bx_,by,bz),(cx_,cy_,cz)=t
                den=(by-cy_)*(ax-cx_)+(cx_-bx_)*(ay-cy_)
                if abs(den)<1e-9: continue
                l1=((by-cy_)*(X-cx_)+(cx_-bx_)*(Y-cy_))/den
                l2=((cy_-ay)*(X-cx_)+(ax-cx_)*(Y-cy_))/den
                l3=1-l1-l2
                ins=(l1>=-1e-6)&(l2>=-1e-6)&(l3>=-1e-6)
                Z=l1*az+l2*bz+l3*cz
                zs=zb[y0:y1,x0:x1]; upd=ins&(Z<zs-1e-6)
                zs[upd]=Z[upd]; img[y0:y1,x0:x1][upd]=col.astype(np.uint8)
    # outline edges
    edge=np.zeros((size,size),bool)
    zz=np.where(np.isinf(zb),1e9,zb)
    edge[1:,:]|=np.abs(np.diff(zz,axis=0))>0.6; edge[:,1:]|=np.abs(np.diff(zz,axis=1))>0.6
    c2=img.astype(int); dif=np.zeros((size,size),bool)
    dif[1:,:]|=np.abs(np.diff(c2,axis=0)).sum(2)>12; dif[:,1:]|=np.abs(np.diff(c2,axis=1)).sum(2)>12
    img[edge|dif]=(55,55,60)
    im=Image.fromarray(img); d=ImageDraw.Draw(im)
    if title: d.text((8,8),title,fill=(0,0,0))
    return im
