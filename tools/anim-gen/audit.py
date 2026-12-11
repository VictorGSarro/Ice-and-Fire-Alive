import json, math, numpy as np, render, kin, sys
A='/home/user/repo/mod/src/main/resources/assets/iafvivo/anims/'
PAR={c['n']:c['p'] for c in render.CUBES}
def major(n):
    while n and not n.startswith(('arm','Tail','Club','Neck','Head','Thigh','Body')): n=PAR[n]
    return n or 'BodyUpper'
def parts(bones,lift):
    low={}
    for n0,b in render.boxes(bones,lift):
        n=major(n0); key=('wing' if n.startswith(('arm','finger','Claw','membrane')) else 'tail' if n.startswith(('Tail','Club','TailTip')) or 'Tail' in n else 'neck/head' if n.startswith(('Neck','Head','Jaw','Horn','Teeth')) else 'legs' if n.startswith(('Thigh','Leg','Toe')) else 'body')
        low[key]=min(low.get(key,99),b[:,1].min())
    return low
def headpitch(bones,lift):
    W=render.world(bones,lift); a=kin.pt(W,'Head',[0,0,0]); b=kin.pt(W,'Head',[0,0,-6])
    d=b-a; return math.degrees(math.atan2(d[1],math.hypot(d[0],d[2])))
def report(name,bones,lift):
    p=parts(bones,lift); W=render.world(bones,lift)
    club=kin.pt(W,'Club',[0,0,7])[1]
    print('%-34s lift%5.1f headpitch%6.1f clubY%5.1f '%(name,lift,headpitch(bones,lift),club)+' '.join('%s%5.1f'%(k,v) for k,v in sorted(p.items())))
if __name__=='__main__':
    for n in sys.argv[1:]:
        f=json.load(open(n if '/' in n else A+n+'.json'))
        fr=f['frames']
        for i in sorted(set([0,len(fr)//2,len(fr)-1])):
            report(f['name']+'@%.2f'%fr[i]['time'],fr[i]['bones'],fr[i].get('lift',0))
