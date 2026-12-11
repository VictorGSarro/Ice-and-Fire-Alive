import json, settle, audit, copy, sys
A='/home/user/repo/mod/src/main/resources/assets/iafvivo/anims/'
OUT='/home/user/repo/anim/para-aprovar/'
def fix(name, opt, note):
    f=json.load(open(A+name+'.json')); cache={}
    for fr in f['frames']:
        key=json.dumps([fr['bones'],fr.get('lift',0)],sort_keys=True)
        if key not in cache: cache[key]=settle.settle(fr['bones'],fr.get('lift',0),opt,iters=25)[:2]
        b,l=cache[key]; fr['bones']=b; fr['lift']=l
    f['note']=f.get('note','')+' | Revisada: assentada no chao (nada atravessa), queixo apoiado, pescoco e cauda deitados.'
    json.dump(f,open(OUT+name+'.json','w'),indent=1)
    fr=f['frames'][0]; audit.report(name,fr['bones'],fr['lift'])
for n in sys.argv[1:]:
    if n=='dormir_em_cima': fix(n,{'pitch':-20,'rest':{},'nopen':1},'')
    else: fix(n,{'pitch':-4},'')
