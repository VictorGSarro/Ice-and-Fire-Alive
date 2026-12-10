import sys, io, json, zipfile, math; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np
from PIL import Image, ImageDraw
from tbl import rotm, proj

def cube_quads(model, pose):
    pc={}
    def idx(cs):
        for c in cs: pc[c['name']]=c; idx(c.get('children',[]))
    if pose: idx(pose['cubes'])
    out=[]
    def walk(cs,M,T):
        for c in cs:
            s=pc.get(c['name'],c)
            T2=T+M@np.array(s['position'],float); M2=M@rotm(*np.radians(s['rotation']))
            ms=float(c.get('mcScale',0) or 0)
            o=np.array(c['offset'],float)-ms; d=np.array(c['dimensions'],float)+2*ms
            x0,y0,z0=o; x1,y1,z1=o+d
            if c.get('txMirror'): x0,x1=x1,x0
            V=[(x0,y0,z0),(x1,y0,z0),(x1,y1,z0),(x0,y1,z0),(x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)]
            gs=np.array(c.get('gscale',(1,1,1)),float)   # runtime box scale (like AdvancedModelBox.scaleX/Y/Z)
            V=[T2+M2@(np.array(v)*gs) for v in V]
            u,v=c['txOffset']; w,h,dd=[math.floor(x) for x in c['dimensions']]
            u0=u;u1=u+dd;u2=u+dd+w;u3=u+dd+w+w;u4=u+dd+w+dd;u5=u+dd+w+dd+w
            v0=v;v1=v+dd;v2=v+dd+h
            polys=[([5,4,0,1],u1,v0,u2,v1),([2,3,7,6],u2,v1,u3,v0),([0,4,7,3],u0,v1,u1,v2),
                   ([1,0,3,2],u1,v1,u2,v2),([5,1,2,6],u2,v1,u4,v2),([4,5,6,7],u4,v1,u5,v2)]
            if not c.get('hidden'):
                for vi,a,b,cc,dv in polys:
                    uvs=[(cc,b),(a,b),(a,dv),(cc,dv)]
                    out.append((c['name'],[V[i] for i in vi],uvs))
            walk(c.get('children',[]),M2,T2)
    walk(model['cubes'],np.eye(3),np.zeros(3))
    return out

def render(quads, tex, view, size, title='', tw=256, th=128, bounds=None):
    P=proj(view); T=np.array(tex.convert('RGBA'),float); TH,TW=T.shape[:2]; S=TW/tw
    light=np.array([0.4,-0.8,-0.45]); light/=np.linalg.norm(light)
    pts=np.array([P(v) for _,q,_ in quads for v in q]); mn,mx=(pts.min(0),pts.max(0)) if bounds is None else bounds
    span=max(mx[0]-mn[0],mx[1]-mn[1])*1.06; sc=size/span; cx=(mn[0]+mx[0])/2; cy=(mn[1]+mx[1])/2
    img=np.full((size,size,3),245.0); zb=np.full((size,size),np.inf)
    yy,xx=np.mgrid[0:size,0:size]+0.5
    for name,q,uvs in quads:
        q=np.array(q); n=np.cross(q[1]-q[0],q[3]-q[0]); nn=np.linalg.norm(n)
        if nn<1e-9: continue
        sh=0.6+0.5*abs(np.dot(n/nn,light))
        p=np.array([P(v) for v in q]); p[:,0]=(p[:,0]-cx)*sc+size/2; p[:,1]=(p[:,1]-cy)*sc+size/2
        uv=np.array(uvs,float)*S
        for tri in ((0,1,2),(0,2,3)):
            t=p[list(tri)]; tu=uv[list(tri)]
            x0,x1=int(max(0,t[:,0].min())),int(min(size-1,t[:,0].max()))+1
            y0,y1=int(max(0,t[:,1].min())),int(min(size-1,t[:,1].max()))+1
            if x1<=x0 or y1<=y0: continue
            X=xx[y0:y1,x0:x1]; Y=yy[y0:y1,x0:x1]
            (ax,ay,az),(bx,by,bz),(qx,qy,qz)=t
            den=(by-qy)*(ax-qx)+(qx-bx)*(ay-qy)
            if abs(den)<1e-9: continue
            l1=((by-qy)*(X-qx)+(qx-bx)*(Y-qy))/den; l2=((qy-ay)*(X-qx)+(ax-qx)*(Y-qy))/den; l3=1-l1-l2
            ins=(l1>=-1e-6)&(l2>=-1e-6)&(l3>=-1e-6)
            Z=l1*az+l2*bz+l3*qz
            U=l1*tu[0,0]+l2*tu[1,0]+l3*tu[2,0]; V=l1*tu[0,1]+l2*tu[1,1]+l3*tu[2,1]
            ui=np.clip(U.astype(int),0,TW-1); vi=np.clip(V.astype(int),0,TH-1)
            col=T[vi,ui]
            zs=zb[y0:y1,x0:x1]; upd=ins&(Z<=zs+1e-4)&(col[...,3]>25)
            zs[upd]=Z[upd]; img[y0:y1,x0:x1][upd]=np.clip(col[...,:3][upd]*sh,0,255)
    im=Image.fromarray(img.astype(np.uint8)); d=ImageDraw.Draw(im)
    if title: d.text((8,8),title,fill=(0,0,0))
    return im
