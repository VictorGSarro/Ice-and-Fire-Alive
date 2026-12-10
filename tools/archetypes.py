import sys; sys.path.insert(0,'/home/claude/priv/tools')
import concept, concept_sheets as cs
ARCH=[
 ('Pesado', 'peito enorme, pescoco curto e grosso, cauda curta e forte; cabeca baixa, a frente',
  {'BodyUpper':(10,10,10),'Neck1':(7,7,5),'Neck2':(7,6,5),'Neck3':(6,6,5),'BodyLower':(8,8,8),
   'Tail1':(7,6,8),'Tail2':(6,5,8),'Tail3':(5,4,8),'Tail4':(4,4,7),'Tail5':(4,3,7),'Club':(3,3,7)},
  [('Neck1',8),('Neck2',2),('Neck3',-6),('HeadFront',8)], [('Tail1',3),('Tail2',4),('Tail3',2),('Tail4',0),('Tail5',-2),('Club',-4)], 1.35),
 ('Agil', 'corpo fino e comprido, cauda longa e reta, pescoco medio; postura de caca',
  {'BodyUpper':(7,8,10),'Neck1':(5,5,6),'Neck2':(5,5,6),'Neck3':(4,5,6),'BodyLower':(6,6,9),
   'Tail1':(5,5,10),'Tail2':(5,4,10),'Tail3':(4,4,10),'Tail4':(4,3,9),'Tail5':(3,3,9),'Club':(3,3,8)},
  [('Neck1',0),('Neck2',-6),('Neck3',0),('HeadFront',10)], [('Tail1',-1),('Tail2',-2),('Tail3',-2),('Tail4',-2),('Tail5',-2),('Club',-2)], 1.2),
 ('Altivo', 'pescoco longo em S bem erguido, peito alto e estreito, cauda caida',
  {'BodyUpper':(8,10,10),'Neck1':(6,6,7),'Neck2':(5,5,8),'Neck3':(5,5,7),'BodyLower':(7,7,8),
   'Tail1':(6,5,9),'Tail2':(5,4,9),'Tail3':(4,4,9),'Tail4':(4,3,8),'Tail5':(3,3,8),'Club':(3,3,8)},
  [('Neck1',-15),('Neck2',-38),('Neck3',-12),('HeadFront',16)], [('Tail1',8),('Tail2',12),('Tail3',10),('Tail4',6),('Tail5',2),('Club',0)], 1.25),
]
rows=[]
for name,desc,spec,nt,tt,hs in ARCH:
    g,p,img=concept.make(spec,nt,tt,head=hs)
    a=cs.fit(concept.shot(g,p,img,'side',1100,wings=False),w=640)
    b=cs.fit(concept.shot(g,p,img,'iso',1000,wings=True),w=460)
    g2,p2,img2=concept.make(spec,[],[],pose='flight3',head=hs)
    c=cs.fit(concept.shot(g2,p2,img2,'top',1000,wings=True),w=300)
    rows.append((name,desc+'   (de lado sem asas | diagonal com asas | voando visto de cima)',[a,b,c]))
cs.sheet(rows,'/home/claude/priv/concepts/arquetipos.png',W=1480)
