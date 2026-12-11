"""Let a lying pose settle onto the ground: nothing through the floor, the chin resting, the neck and tail lying down,
with as little change to the pose as possible (coordinate descent on the bones that can give)."""
import json, math, copy, numpy as np, render, kin
def group(n):
    if n.startswith(('arm','finger','Claw','membrane')): return 'wing'
    if n.startswith(('Tail','Club','TailTip')) or 'Tail' in n: return 'tail'
    if n.startswith(('Neck','Head','Jaw','Horn','Teeth','HeadFront')) or n.startswith('spike') and n[5:].isdigit() and int(n[5:])<=4: return 'neck'
    if n.startswith(('Thigh','Leg','Toe')): return 'legs'
    return 'body'
OWN={}  # cube -> nearest posable bone name for 'rest' targets
for c in render.CUBES: OWN[c['n']]=c['p']
def lows(bones,lift):
    out={}
    for n,b in render.boxes(bones,lift): out[n]=b[:,1].min()
    return out
REST_CH={'Neck2':0.8,'Neck3':0.4,'Head':0.0,'Jaw':0.0,'Tail2':0.3,'Tail3':0.0,'Tail4':0.0,'Tail5':0.0,'Club':0.0}
def cost(bones,lift,orig,olift,opt):
    L=lows(bones,lift); c=0.0
    if not opt.get('nopen'):
        for n,y in L.items():
            if y<-0.2: c+=40*(y+0.2)**2
    for n,t in opt.get('rest',REST_CH).items():
        if n in L: c+=opt.get('wrest',3.0)*(L[n]-t)**2
    if 'pitch' in opt:
        hp=headpitch(bones,lift); c+=0.02*(hp-opt['pitch'])**2
    for k,v in bones.items():
        o=orig.get(k,[0,0,0]); c+=0.002*sum((v[i]-o[i])**2 for i in range(3))
    c+=0.5*(lift-olift)**2
    return c
def headpitch(bones,lift):
    W=render.world(bones,lift); a=kin.pt(W,'Head',[0,0,0]); b=kin.pt(W,'Head',[0,0,-6])
    d=b-a; return math.degrees(math.atan2(d[1],math.hypot(d[0],d[2])))
VARS=[('Neck1',0),('Neck2',0),('Neck3',0),('Head',0),('Head',2),('Tail1',0),('Tail2',0),('Tail3',0),('Tail4',0),('Tail5',0),('Club',0),
      ('armR1',0),('armR1',1),('armR1',2),('armR2',2),('armL1',0),('armL1',1),('armL1',2),('armL2',2),('BodyUpper',0),('BodyLower',0),('lift',0)]
def settle(bones,lift,opt={},iters=30,vars=VARS):
    b=copy.deepcopy(bones); l=lift; orig=copy.deepcopy(bones)
    step=6.0
    cur=cost(b,l,orig,lift,opt)
    for it in range(iters):
        moved=False
        for n,ax in vars:
            for sg in (1,-1):
                if n=='lift': tl=l+sg*step*0.15; tb=b
                else:
                    tb=copy.deepcopy(b); v=list(tb.get(n,[0,0,0])); v[ax]+=sg*step; tb[n]=v; tl=l
                c=cost(tb,tl,orig,lift,opt)
                if c<cur-1e-6: cur=c; b=tb; l=tl; moved=True; break
        if not moved:
            step*=0.5
            if step<0.4: break
    return {k:[round(x,2) for x in v] for k,v in b.items()}, round(l,2), cur
