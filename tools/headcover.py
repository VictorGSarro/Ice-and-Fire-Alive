import sys, io, json, zipfile, glob; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, reshape, concept
from tbl import rotm
J=sys.argv[1]
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def world(model,pose):
    pc={}
    def idx(cs):
        for c in cs: pc[c['name']]=c; idx(c.get('children',[]))
    idx(pose['cubes']); out={}
    def w(cs,M,T):
        for c in cs:
            s=pc.get(c['name'],c); T2=T+M@np.array(s['position'],float); M2=M@rotm(*np.radians(s['rotation']))
            out[c['name']]=(M2,T2); w(c.get('children',[]),M2,T2)
    w(model['cubes'],np.eye(3),np.zeros(3)); return out
for t in ('firedragon','icedragon','lightningdragon'):
    g=jm(t,'ground'); d,_=concept.idx(g); N=d['Neck3']; H=d['Head']
    print(t,'Head',H['dimensions'],H['offset'],'mcScale',H.get('mcScale'),'| Neck3',N['dimensions'],N['offset'])
    poses=sorted(f.split('/')[-1][len(t)+1:-4] for f in z.namelist() if f.startswith(f'assets/iceandfire/models/tabula/{t}/') and f.endswith('.tbl'))
    req={}
    for p in poses:
        if p.startswith('base'): continue
        W=world(g,jm(t,p)); Mn,Tn=W['Neck3']; Mh,Th=W['Head']
        o=np.array(N['offset']); dd=np.array(N['dimensions'])
        cap=[o+dd*np.array([i,j,0]) for i in (0,1) for j in (0,1)]     # front face (min z) of neck3
        ph=[Mh.T@((Tn+Mn@c)-Th) for c in cap]                          # in head frame
        ph=np.array(ph); req[p]=(ph.min(0),ph.max(0))
    for name,sel in (('parado/andando',['ground','walk1','walk2','walk3','walk4']),('todas',list(req))):
        mn=np.min([req[p][0] for p in sel if p in req],axis=0); mx=np.max([req[p][1] for p in sel if p in req],axis=0)
        print('   ',name,'x %.2f..%.2f  y %.2f..%.2f  z %.2f..%.2f'%(mn[0],mx[0],mn[1],mx[1],mn[2],mx[2]))
    worst=sorted(req.items(),key=lambda kv:-(kv[1][1][1]))[:4]
    print('    piores (y max):',[(k,round(v[1][1],2)) for k,v in worst])
