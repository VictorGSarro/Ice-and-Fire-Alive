import sys; sys.path.insert(0,'/home/claude/priv/tools')
import numpy as np, re, seatgap as sg
from tbl import rotm
J=sys.argv[1]
for t in ('firedragon','icedragon','lightningdragon'):
    g=sg.load(J,t,'ground'); out=[]
    def walk(cs,M,T,par):
        for c in cs:
            T2=T+M@np.array(c['position'],float); M2=M@rotm(*np.radians(c['rotation']))
            if re.match(r'(spike\d+$|spk\w+[cRL]\d+$)',c['name']) and par in ('Neck2','Neck1','BodyUpper','BodyLower','Tail1','Tail2'):
                tip=T2+M2@(np.array(c['offset'])+np.array([c['dimensions'][0]/2,c['dimensions'][1]/2,c['dimensions'][2]]))
                out.append((round(T2[2],1),par,c['name'],c['dimensions'][2],round(T2[1]-tip[1],1)))
            walk(c.get('children',[]),M2,T2,c['name'])
    walk(g['cubes'],np.eye(3),np.zeros(3),None)
    print(t)
    for o in sorted(out): 
        if o[0]<8: print('   z%6.1f %-9s %-16s len %d  sobe %.1f'%o)
