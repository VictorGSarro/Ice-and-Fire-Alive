import copy, random, string
# new cubes, relative to parent pivot. (parent, name, dims, offset, position, rotation, tx)
TX0=200
DESIGN=[
 # parent,      name,            dims,       offset,             position,        rotation
 ('BodyUpper', 'ChestMain',     [8,6,6],   [-4.0, 0.0,-0.5],   [0.0, 0.0, 0.0], [0,0,0]),
 ('BodyUpper', 'ChestLow',      [6,2,5],   [-3.0, 0.0, 0.0],   [0.0, 5.5, 0.0], [-8,0,0]),
 ('BodyUpper', 'ChestFront',    [6,5,2],   [-3.0, 0.0,-2.0],   [0.0, 1.5, 0.0], [12,0,0]),
 ('BodyUpper', 'ChestFrontLow', [4,2,2],   [-2.0, 0.0,-1.5],   [0.0, 5.0, 0.0], [20,0,0]),
 ('BodyUpper', 'ShoulderR',     [2,4,5],   [-1.0,-1.0,-2.5],   [-4.2, 0.6, 2.8],[0,0,8]),
 ('BodyUpper', 'ShoulderL',     [2,4,5],   [-1.0,-1.0,-2.5],   [ 4.2, 0.6, 2.8],[0,0,-8]),
 ('Neck1',     'NeckBase',      [6,6,3],   [-3.0,-1.5,-3.2],   [0.0, 0.0, 0.0], [0,0,0]),
]
def _id():
    return ''.join(random.choice(string.ascii_letters+string.digits) for _ in range(20))
def assign_tx(design, x0=TX0):
    # pack islands in column x>=x0, top to bottom, then next column
    out=[]; x=x0; y=0; colw=0
    for p,n,d,o,pos,r in design:
        w=2*(d[0]+d[2]); h=d[1]+d[2]
        if y+h>128: x+=colw+1; y=0; colw=0
        out.append((p,n,d,o,pos,r,[x,y])); y+=h+1; colw=max(colw,w)
    assert x+colw<=256, 'sem espaco'
    return out
def find(cs,name):
    for c in cs:
        if c['name']==name: return c
        r=find(c.get('children',[]),name)
        if r: return r
def apply(model, design_tx, mirror_names=('ShoulderL',)):
    m=copy.deepcopy(model)
    random.seed(42)
    for p,n,d,o,pos,r,tx in design_tx:
        par=find(m['cubes'],p)
        assert par, p
        if find(m['cubes'],n): continue
        par.setdefault('children',[]).append({
            'name':n,'dimensions':d,'position':pos,'offset':o,'rotation':r,'scale':[1.0,1.0,1.0],
            'txOffset':tx,'txMirror':n in mirror_names,'mcScale':0.0,'opacity':100.0,'hidden':False,
            'children':[],'parentIdentifier':par['identifier'],'identifier':_id()})
    m['cubeCount']=m.get('cubeCount',0)+len(design_tx)
    return m
