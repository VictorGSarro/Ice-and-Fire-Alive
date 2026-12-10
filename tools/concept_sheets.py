import sys; sys.path.insert(0,'/home/claude/priv/tools')
import concept
from PIL import Image, ImageDraw
CONCEPTS = [
 ('1 - Escadinha', 'cada bloco 1 menor que o anterior', {'BodyUpper':(8,9,10),'Neck1':(6,7,6),'Neck2':(5,6,6),'Neck3':(4,5,6),
   'BodyLower':(7,8,8),'Tail1':(6,7,8),'Tail2':(5,6,8),'Tail3':(4,5,8),'Tail4':(3,4,8),'Tail5':(3,3,8),'Club':(3,2,8)}),
 ('2 - Blocos iguais', 'poucos tamanhos repetidos, estilo Ender Dragon', {'BodyUpper':(8,8,10),'Neck1':(5,5,6),'Neck2':(5,5,6),'Neck3':(5,5,6),
   'BodyLower':(8,8,8),'Tail1':(4,4,8),'Tail2':(4,4,8),'Tail3':(4,4,8),'Tail4':(3,3,8),'Tail5':(3,3,8),'Club':(3,2,8)}),
 ('3 - Robusto', 'peito alto, pescoco grosso, cauda curta', {'BodyUpper':(8,10,10),'Neck1':(7,7,5),'Neck2':(6,6,5),'Neck3':(5,6,5),
   'BodyLower':(8,8,7),'Tail1':(6,6,7),'Tail2':(5,5,7),'Tail3':(4,4,7),'Tail4':(3,3,7),'Tail5':(3,3,6),'Club':(3,2,6)}),
 ('4 - Esguio', 'corpo fino e comprido, pescoco longo', {'BodyUpper':(7,9,10),'Neck1':(5,6,7),'Neck2':(5,5,7),'Neck3':(4,5,7),
   'BodyLower':(6,7,8),'Tail1':(5,5,9),'Tail2':(4,4,9),'Tail3':(3,4,9),'Tail4':(3,3,8),'Tail5':(2,3,8),'Club':(3,2,8)}),
]
ANGLES = [
 ('A - Reto', 'tudo em linha, bem Minecraft', [('Neck1',0),('Neck2',0),('Neck3',0),('HeadFront',8)],
   [('Tail1',0),('Tail2',0),('Tail3',0),('Tail4',0),('Tail5',0),('Club',0)]),
 ('B - Curva suave', 'pescoco atual; cauda desce e a ponta sobe', [('Neck1',0),('Neck2',-16),('Neck3',0),('HeadFront',12)],
   [('Tail1',4),('Tail2',6),('Tail3',4),('Tail4',0),('Tail5',-5),('Club',-10)]),
 ('C - Orgulhoso', 'pescoco em S erguido; cauda caida', [('Neck1',-12),('Neck2',-32),('Neck3',-8),('HeadFront',14)],
   [('Tail1',6),('Tail2',10),('Tail3',10),('Tail4',6),('Tail5',2),('Club',0)]),
 ('D - Cacador', 'cabeca baixa a frente; cauda reta erguida', [('Neck1',8),('Neck2',2),('Neck3',-6),('HeadFront',6)],
   [('Tail1',-3),('Tail2',-4),('Tail3',-4),('Tail4',-4),('Tail5',-4),('Club',-4)]),
]
def sheet(rows, out, W=1500):
    # rows: list of (title, subtitle, [images])
    lines=[]
    for t,s,ims in rows:
        h=max(i.height for i in ims); lines.append((t,s,ims,h))
    H=sum(h+50 for *_,h in lines)+10
    O=Image.new('RGB',(W,H),(245,245,245)); d=ImageDraw.Draw(O); y=5
    for t,s,ims,h in lines:
        d.text((12,y),t,fill=(0,0,0)); d.text((12,y+16),s,fill=(90,90,90)); x=12
        for im in ims: O.paste(im,(x,y+36)); x+=im.width+20
        y+=h+50
    O.save(out)
def fit(im, w=None, h=None):
    r=min((w/im.width) if w else 9e9,(h/im.height) if h else 9e9); return im.resize((int(im.width*r),int(im.height*r)),Image.LANCZOS)
if __name__=='__main__':
    which=sys.argv[1]
    if which=='moldes':
        rows=[]; _,_,nt,tt=ANGLES[1]
        for t,s,spec in CONCEPTS:
            g,p,img=concept.make(spec,nt,tt)
            a=fit(concept.shot(g,p,img,'side',1100,wings=False),w=860)
            b=fit(concept.shot(g,p,img,'iso',900,wings=True),h=a.height*1.6)
            rows.append((t,s+'  (angulo B; esquerda: de lado sem asas | direita: diagonal com asas)',[a,b]))
        sheet(rows,'/home/claude/priv/concepts/moldes.png')
    else:
        rows=[]; spec=CONCEPTS[int(sys.argv[2])][2]
        for t,s,nt,tt in ANGLES:
            g,p,img=concept.make(spec,nt,tt)
            a=fit(concept.shot(g,p,img,'side',1100,wings=False),w=860)
            b=fit(concept.shot(g,p,img,'side',1000,wings=True),w=560)
            rows.append((t,s,[a,b]))
        sheet(rows,f'/home/claude/priv/concepts/angulos.png')
