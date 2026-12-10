"""Rider placement exactly as the mod computes it (EntityDragonBase.getRiderPosition / positionRider),
drawn in model space with a generic player-sized mannequin."""
import sys, io, json, zipfile, math; sys.path.insert(0,'/home/claude/priv/tools')
import re, numpy as np, texrender, concept_sheets as cs
from PIL import Image, ImageChops, ImageDraw
J=sys.argv[1]; out=sys.argv[2]
z=zipfile.ZipFile(J)
import os
A,Bq,C=json.load(open('/home/claude/priv/ride_consts.json')) if os.environ.get('NEWRIDE') else (0.00223789,0.23313718,1.7179043)
def ride_h(s): return A*s*s + Bq*s - C      # getRideHeightBase
def ride_x(s): return 0.00336283*s*s + 0.19342425*s - 0.026221339    # getRideHorizontalBase (forward)
def cube(name, pos, off, dims, rot, tx):
    return {'name':name,'position':list(pos),'offset':list(off),'dimensions':list(dims),'rotation':list(rot),
            'txOffset':list(tx),'txMirror':False,'children':[],'hidden':False}
def mannequin(s):
    k=3.0/s                                   # model units per player pixel (1/16 block)
    B=48.0/s                                  # model units per block
    hip_y=24-(ride_h(s)+1.8+0.75)*B           # feet at rider pos + passenger height; sitting hips 12 px above
    zc=-ride_x(s)*B
    body=cube('mBody',(0,hip_y,zc),(-4*k,-12*k,-2*k),(8*k,12*k,4*k),(0,0,0),(0,130))
    head=cube('mHead',(0,hip_y-12*k,zc),(-4*k,-8*k,-4*k),(8*k,8*k,8*k),(0,0,0),(100,130))
    legs=[cube(f'mLeg{i}',(sx*2*k,hip_y,zc),(-2*k,0,-2*k),(4*k,12*k,4*k),(-81,sx*5,0),(200,130)) for i,sx in enumerate((-1,1))]
    arms=[cube(f'mArm{i}',(sx*6*k,hip_y-10*k,zc),(-2*k,-2*k,-2*k),(4*k,12*k,4*k),(-36,0,0),(0,130)) for i,sx in enumerate((-1,1))]
    return {'cubes':[body,head]+legs+arms}
def canvas(tex):
    W,H=tex.size; c=Image.new('RGBA',(W,int(W/256*200)),(0,0,0,0)); c.paste(tex,(0,0))
    d=ImageDraw.Draw(c); S=W/256
    d.rectangle([0,130*S,95*S,195*S],fill=(40,200,90,255))      # body / arms: grey
    d.rectangle([100*S,130*S,195*S,195*S],fill=(250,210,60,255)) # head: light grey
    d.rectangle([200*S,130*S,255*S,195*S],fill=(30,120,60,255))   # legs: dark grey
    return c
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
SIZES=[(7.0,'estagio 3 (50 dias) - ja da pra montar'),(12.5,'estagio 4 (75 dias)'),(20.0,'estagio 5 (100 dias)'),(30.0,'tamanho maximo (125+ dias)')]
rows=[]
for t,base,nm in (('firedragon','red_5','Fogo'),('icedragon','white_5','Gelo'),('lightningdragon','electric_5','Raio')):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    stage_tex={7.0:3,12.5:4,20.0:5,30.0:5}
    g=jm('ground'); pose=jm('ground')
    def hide(cs_):
        for c in cs_:
            if re.match(r'(?i)(wing|finger|membrane)',c['name']) and 'Upper' not in c['name']: c['hidden']=True
            hide(c.get('children',[]))
    hide(g['cubes'])
    dq=texrender.cube_quads(g,pose)
    ims=[]; zooms=[]
    for s,lab in SIZES:
        tex=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{base[:-2]}_{stage_tex[s]}.png'))).convert('RGBA')
        q=dq+texrender.cube_quads(mannequin(s),None)
        big=crop(texrender.render(q,canvas(tex),'side',900,''))
        mq=texrender.cube_quads(mannequin(s),None); P=texrender.proj('side')
        pts=np.array([P(v) for _,qq,_ in mq for v in qq])[:,:2]; c=(pts.min(0)+pts.max(0))/2
        h=3.2*48.0/s; c=c+np.array([0,0.9*48.0/s])
        zoom=texrender.render(q,canvas(tex),'side',500,'',bounds=(c-h,c+h))
        ims.append(cs.fit(big,w=350,h=200)); zooms.append(cs.fit(zoom,w=350,h=230))
    rows.append((f'{nm} - zoom no assento','mesmos 4 tamanhos',zooms)) if False else None
    rows.append((f'{nm} parado com um jogador montado (asas escondidas pra ver o assento)','  |  '.join(l for _,l in SIZES),ims)); rows.append((f'{nm} - zoom no assento','zoom com o jogador sempre do mesmo tamanho (quadro de ~6 blocos)',zooms))
cs.sheet(rows,out,W=1480)
for s,_ in SIZES: print(s,'altura do assento (blocos, pes do jogador):',round(ride_h(s)+1.8,2),'a frente do centro:',round(ride_x(s),2))
