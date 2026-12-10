import sys; sys.path.insert(0,'/home/claude/priv/tools')
import concept, concept_sheets as cs
from PIL import Image
NT,TT=cs.ANGLES[1][2],cs.ANGLES[1][3]
# mix: tail of 'Esguio' with a thicker tip, neck of 'Blocos iguais', body of 'Esguio'
MIX={'BodyUpper':(7,9,10),'Neck1':(5,5,6),'Neck2':(5,5,6),'Neck3':(5,5,6),
     'BodyLower':(6,7,8),'Tail1':(5,5,9),'Tail2':(4,4,9),'Tail3':(3,4,9),'Tail4':(3,3,8),'Tail5':(3,3,8),'Club':(3,3,8)}
def widths(spec, w):   # w: dict name->width ; keep heights/lengths
    s=dict(spec)
    for n,v in w.items(): s[n]=(v,)+tuple(s[n][1:])
    return s
TOP=[
 ('Mistura (cauda do Esguio com ponta mais grossa + pescoco dos Blocos iguais)', 'larguras: peito 7, quadril 6, pescoco 5, cauda 5-4-3-3-3, ponta 3', MIX),
 ('Largura T1 - Afinamento suave', 'peito 7, quadril 6, pescoco 5, cauda 5-5-4-4-4, ponta 4',
   widths(MIX,{'Tail2':5,'Tail3':4,'Tail4':4,'Tail5':4,'Club':4})),
 ('Largura T2 - Quase constante', 'peito 7, quadril 7, pescoco 6-6-5, cauda 6-5-5-5-4, ponta 4',
   widths(MIX,{'BodyLower':7,'Neck1':6,'Neck2':6,'Tail1':6,'Tail2':5,'Tail3':5,'Tail4':5,'Tail5':4,'Club':4})),
 ('Largura T3 - Tubo', 'tudo 5 de largura, so o peito 6',
   widths(MIX,{'BodyUpper':6,'BodyLower':5,'Tail1':5,'Tail2':5,'Tail3':5,'Tail4':5,'Tail5':5,'Club':5})),
]
rows=[]
for t,s,spec in TOP:
    g,p,img=concept.make(spec,NT,TT,pose='walk1')
    top=cs.fit(concept.shot(g,p,img,'top',1100,wings=False),w=820)
    side=cs.fit(concept.shot(g,p,img,'side',1000,wings=False),w=600)
    rows.append((t,s+'   (esquerda: vista de cima sem asas | direita: de lado)',[top,side]))
cs.sheet(rows,'/home/claude/priv/concepts/mistura_cima.png',W=1480)
g,p,img=concept.make(MIX,NT,TT,pose='walk1')
a=cs.fit(concept.shot(g,p,img,'iso',1000,wings=True),w=700)
g2,p2,img2=concept.make(MIX,NT,TT,pose='flight3')
b=cs.fit(concept.shot(g2,p2,img2,'top',1000,wings=True),w=700)
cs.sheet([('Mistura com asas','andando (diagonal) e voando (de cima)',[a,b])],'/home/claude/priv/concepts/mistura_asas.png',W=1460)
