import sys, io, json, zipfile, copy; sys.path.insert(0,'/home/claude/priv/tools')
import texrender
from PIL import Image, ImageDraw
J='/home/claude/out/iceandfire-neoforge-2.1.13-beta.17-1.21.1-GoT.jar'
z=zipfile.ZipFile(J)
def jm(t,p): return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{p}.tbl'))).read('model.json'))
def edit(pose, deltas):
    p=copy.deepcopy(pose)
    def w(cs):
        for c in cs:
            if c['name'] in deltas: c['rotation']=[a+b for a,b in zip(c['rotation'],deltas[c['name']])]
            w(c.get('children',[]))
    w(p['cubes']); return p
if __name__=='__main__':
    t='firedragon'; g=jm(t,'ground'); img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/red_4.png')))
    variants=json.loads(sys.argv[1]); out=sys.argv[2]; pose=sys.argv[3] if len(sys.argv)>3 else 'walk1'
    S=450; W=Image.new('RGB',(S*len(variants),S),'white')
    for i,(lab,d) in enumerate(variants):
        q=texrender.cube_quads(g,edit(jm(t,pose),d))
        W.paste(texrender.render(q,img,'side',S,lab),(i*S,0))
    W.save(out)
