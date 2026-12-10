import sys, io, json, zipfile; sys.path.insert(0,'/home/claude/priv/tools')
import tbl, uv, numpy as np
from PIL import Image, ImageDraw
# FACES order in tbl: (x=0 face),(x=1),(y=0),(y=1),(z=0),(z=1) given corner index i*4+j*2+k
# corner index = i(x)*4 + j(y)*2 + k(z)
# FACES[0]=(0,1,3,2): x=0 ; [1]: x=1 ; [2]=(0,1,5,4): y=0 (top) ; [3]: y=1 (bottom); [4]=(0,2,6,4): z=0 (front/-z) ; [5]: z=1 (back)
FACE_UV=['left','right','top','bottom','front','back']  # x=0 -> MC 'west'... approx
def mean_col(img,S,r):
    x,y,w,h=r; a=np.array(img.crop((x*S,y*S,(x+w)*S,(y+h)*S)).convert('RGBA'),float).reshape(-1,4)
    a=a[a[:,3]>0]
    return tuple(a[:,:3].mean(0)) if len(a) else (120,120,120)
def colored(model,pose,img):
    S=img.size[0]//256; info={}
    def f(cs):
        for c in cs: info[c['name']]=c; f(c.get('children',[]))
    f(model['cubes'])
    out=[]
    for name,b in tbl.boxes(model,pose):
        c=info[name]; fc=uv.faces(c['txOffset'],c['dimensions'])
        cols=[mean_col(img,S,fc[k]) for k in FACE_UV]
        if c.get('txMirror'): cols[0],cols[1]=cols[1],cols[0]
        out.append((name,b,cols))
    return out
def jarmodel(z,t,pose):
    return json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_{pose}.tbl'))).read('model.json'))
if __name__=='__main__':
    a,b,out=sys.argv[1:4]
    combos=[('firedragon','red_4','walk1'),('icedragon','blue_4','walk1'),('lightningdragon','electric_4','walk1')]
    S=380; views=('side','front','iso')
    W=Image.new('RGB',(S*3*2,S*len(combos)),'white')
    for r,(t,tex,pose) in enumerate(combos):
        for k,jar in enumerate((a,b)):
            z=zipfile.ZipFile(jar); img=Image.open(io.BytesIO(z.read(f'assets/iceandfire/textures/models/{t}/{tex}.png')))
            m=jarmodel(z,t,'ground'); p=jarmodel(z,t,pose)
            bx=[x for x in colored(m,p,img) if not x[0].startswith('membrane')]
            for i,v in enumerate(views):
                W.paste(tbl.render(bx,v,S,title=f"{t} {('ORIGINAL','NOVO')[k]} {v}"),((k*3+i)*S,r*S))
    W.save(out)
