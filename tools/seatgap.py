import sys, io, json, zipfile, re; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, texrender
SKIP=re.compile(r'(?i)spike|spk|collar|horn|tooth|teeth|wing|finger|membrane|fin|club|tail|leg|arm|thigh|toe|claw|foot|jaw|head|saddle|chest|bag|beard|frill|eye')
import json,os
A,Bq,C=json.load(open('/home/claude/priv/ride_consts.json')) if os.environ.get('NEWRIDE') else (0.00223789,0.23313718,1.7179043)
def ride_h(s): return A*s*s + Bq*s - C
def ride_x(s): return 0.00336283*s*s + 0.19342425*s - 0.026221339
def top_at(quads,x,z):
    best=None; who=None
    for n,q,_ in quads:
        if SKIP.search(n): continue
        q=np.array(q)
        for t in ((0,1,2),(0,2,3)):
            a,b,c=q[list(t)]
            den=(b[2]-c[2])*(a[0]-c[0])+(c[0]-b[0])*(a[2]-c[2])
            if abs(den)<1e-9: continue
            l1=((b[2]-c[2])*(x-c[0])+(c[0]-b[0])*(z-c[2]))/den; l2=((c[2]-a[2])*(x-c[0])+(a[0]-c[0])*(z-c[2]))/den; l3=1-l1-l2
            if min(l1,l2,l3)<-1e-6: continue
            y=l1*a[1]+l2*b[1]+l3*c[1]
            if best is None or y<best: best=y; who=n
    return best,who
def load(J,t,p):
    z=zipfile.ZipFile(J); return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
if __name__=='__main__':
    for J in sys.argv[1:]:
        print('==',J.split('/')[-1])
        for t in ('firedragon','icedragon','lightningdragon'):
            g=load(J,t,'ground'); q=texrender.cube_quads(g,g)
            row=[]
            for s in (7.0,12.5,20.0,25.0,30.0):
                B=48.0/s; zc=-ride_x(s)*B
                butt=(ride_h(s)+1.8+0.625)                      # blocks above ground
                y,who=top_at(q,0,zc); back=(24-y)/B
                row.append(f's{s:>4}: z{zc:6.1f} costas {back:5.2f} bunda {butt:5.2f} gap {butt-back:+.2f} ({who})')
            print(t); print('\n'.join('   '+r for r in row))
