import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender, concept_sheets as cs
from PIL import Image, ImageChops, ImageDraw
J=sys.argv[1]; outdir=sys.argv[2]
z=zipfile.ZipFile(J)
NAMES={1:'Ferro',2:'Ouro',3:'Diamante',4:'Prata',5:'Netherite',6:'Aco de dragao (gelo)',7:'Cobre',8:'Aco de dragao (raio)'}
POSES=(('walk1','side','andando (asas recolhidas ocultas)',True),('sitting','iso','sentado (asas ocultas)',True),('epic_roar2','side','rugido em pe (asas ocultas)',True),('hovering','below','pairando, visto por baixo',False))
WING=('membrane','finger','armL','ClawL','armR','ClawR')
def crop(im):
    bg=Image.new('RGB',im.size,(245,245,245)); return im.crop(ImageChops.difference(im,bg).getbbox())
for t,base,nm in (('firedragon','red_5','Fogo'),('icedragon','white_5','Gelo'),('lightningdragon','electric_5','Raio')):
    jm=lambda p: json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
    tx=lambda n: Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{n}.png'))).convert('RGBA')
    g=jm('ground'); Q={p:[x for x in texrender.cube_quads(g,jm(p)) if not (hide and x[0].startswith(WING))] for p,_,_,hide in POSES}
    rows=[]
    for n in range(1,9):
        img=tx(base).copy()
        for part in ('tail','body','neck','head'): img.alpha_composite(tx(f'armor_{part}_{n}'))
        ims=[cs.fit(crop(texrender.render(Q[p],img,v,560,'')),w=350,h=240) for p,v,_,_ in POSES]
        rows.append((f'{nm} - armadura {n}', ' | '.join(l for _,_,l,_ in POSES), ims))
    cs.sheet(rows,f'{outdir}/armaduras_{t}.png',W=1480)
    print(t,'ok')
