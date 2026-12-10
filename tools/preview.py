import sys; sys.path.insert(0,'/home/claude/priv/tools'); import tbl, chest
from PIL import Image
def body(bx):
    skip=('membrane','finger','Claw','Tail3','Tail4','Tail5','spike1','spike2','spike3','spike4','spike2','Club')
    return [b for b in bx if not b[0].startswith(skip) and not (b[0].startswith('spike') and int(''.join(ch for ch in b[0] if ch.isdigit()) or 0)>9)]
def run(typ, poses, out, design=None):
    design=design or chest.DESIGN
    base=f'assets/iceandfire/models/tabula/{typ}/{typ}_'
    m=tbl.load(base+'ground.tbl'); D=chest.assign_tx(design); m2=chest.apply(m,D); hl=[d[1] for d in D]
    S=420; W=Image.new('RGB',(S*3,S*2*len(poses)),'white')
    for j,pose in enumerate(poses):
        p=tbl.load(base+pose+'.tbl'); p2=chest.apply(p,D)
        for k,(mm,pp,lab) in enumerate(((m,p,'original'),(m2,p2,'novo'))):
            for i,v in enumerate(('side','front','iso')):
                W.paste(tbl.render(body(tbl.boxes(mm,pp)),v,S,highlight=hl,title=f'{typ} {pose} {v} - {lab}'),(i*S,(j*2+k)*S))
    W.save(out)
if __name__=='__main__':
    run(sys.argv[1], sys.argv[2].split(','), sys.argv[3])
