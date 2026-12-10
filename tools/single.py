import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import texrender
from PIL import Image
jar,t,tex,pose,view,out=sys.argv[1:7]; S=int(sys.argv[7]) if len(sys.argv)>7 else 900
skip=tuple(sys.argv[8].split(',')) if len(sys.argv)>8 and sys.argv[8] else ()
z=zipfile.ZipFile(jar)
def jm(p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{tex}.png')))
q=[x for x in texrender.cube_quads(jm('ground'),jm(pose)) if not (skip and x[0].startswith(skip))]
texrender.render(q,img,view,S,'').save(out)
