import sys,glob,os; sys.path.insert(0,'/home/claude/priv/tools'); import tbl, reshape
t=sys.argv[1]; base=f'/home/claude/iaf/assets/iceandfire/models/tabula/{t}/{t}_'
g=tbl.load(base+'ground.tbl'); P=reshape.plan(g); g2=reshape.apply(g,P)
for pose in ('walk1','walk2','walk3','walk4','ground','sitting','sleeping','roar1','bite1','swim1'):
    if not os.path.exists(base+pose+'.tbl'): continue
    p=tbl.load(base+pose+'.tbl')
    r=[]
    for mm,pp in ((g,p),(g2,reshape.apply(p,P))):
        bx=tbl.boxes(mm,pp)
        hind=max(b[:,1].max() for n,b in bx if n.startswith('Toe'))
        claw=max(b[:,1].max() for n,b in bx if n.startswith('Claw'))
        wing=max(b[:,1].max() for n,b in bx if n.startswith(('finger','membrane','arm')))
        r.append(f'pe {hind:5.1f} garra {claw:5.1f} asa {wing:5.1f}')
    print(f'{pose:9s} ORIG {r[0]} | NOVO {r[1]}')
