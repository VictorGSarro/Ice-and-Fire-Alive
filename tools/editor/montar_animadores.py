#!/usr/bin/env python3
"""Monta o animador (um HTML só, editor/Animador.html) a partir de editor/template.html, com todos os modelos
do mod dentro; no animador se escolhe o modelo (ou se abre um .bbmodel do Blockbench).

  python3 tools/editor/montar_animadores.py

Modelos: Dragão (editor/model.json + editor/dragao.png, o mesmo modelo que vai para rigs/dragao.json),
Ciclope (rigs/ciclope.json + a textura do jogo) e Jogador (corpo do Minecraft, skin lisa).

Para um monstro novo: converta o .bbmodel com tools/rig/bbmodel_para_rig.py e
acrescente uma entrada em ANIMADORES (cadeias, pontas, nomes e pares de lados).
As animações exportadas (iafvivo-anim-1) vão para assets/iafvivo/anims/.
"""
import base64, json, os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ED = os.path.join(ROOT, 'editor')
RIGS = os.path.join(ROOT, 'mod/src/main/resources/assets/iafvivo/rigs')
TEX = os.path.join(ROOT, 'mod/src/main/resources/assets/iafvivo/textures/entity')
TOOLRIG = os.path.join(ROOT, 'tools/rig')


def rig_to_model(rig):
    """iafvivo-rig-1 (Blockbench, absoluto) -> MODEL do editor (espaço do Minecraft, relativo ao pai)."""
    bones = {b['name']: b for b in rig['bones']}
    cubes = {}
    for c in rig['cubes']:
        cubes.setdefault(c['bone'], []).append(c)
    out = []

    def box(c, o):
        f, t = c['from'], c['to']
        return dict(off=[o[0] - t[0], o[1] - t[1], f[2] - o[2]], dim=[t[i] - f[i] for i in range(3)],
                    tx=list(c['uv']), mir=bool(c.get('mirror')), sc=[1.0, 1.0, 1.0], mc=float(c.get('inflate', 0)))

    for b in rig['bones']:
        p, r = b['pivot'], b['rot']
        par = bones.get(b['parent']) if b['parent'] else None
        if par is None:
            pos = [-p[0], 24 - p[1], p[2]]
        else:
            pp = par['pivot']
            pos = [-(p[0] - pp[0]), -(p[1] - pp[1]), p[2] - pp[2]]
        own = cubes.get(b['name'], [])
        flat = [c for c in own if not c.get('rot')]
        turned = [c for c in own if c.get('rot')]
        first = box(flat[0], p) if flat else dict(off=[0, 0, 0], dim=[0, 0, 0], tx=[0, 0], mir=False, sc=[1.0, 1.0, 1.0], mc=0.0)
        out.append(dict(n=b['name'], p=b['parent'], pos=pos, rot=[-r[0], -r[1], r[2]], **first))
        k = 0
        for c in flat[1:]:
            out.append(dict(n=f"{b['name']}#{k}", p=b['name'], pos=[0, 0, 0], rot=[0, 0, 0], **box(c, p))); k += 1
        for c in turned:
            co, cr = c['origin'], c['rot']
            out.append(dict(n=f"{b['name']}#{k}", p=b['name'], pos=[-(co[0] - p[0]), -(co[1] - p[1]), co[2] - p[2]],
                            rot=[-cr[0], -cr[1], cr[2]], **box(c, co))); k += 1
    return dict(tw=rig['texture'][0], th=rig['texture'][1], cubes=out)


def data_url(path):
    return 'data:image/png;base64,' + base64.b64encode(open(path, 'rb').read()).decode()


def from_built(path):
    s = open(path, encoding='utf-8').read()
    m = re.search(r'const MODEL = (\{.*?\});\nconst SKIN = "(data:image/png;base64,[^"]*)";', s, re.S)
    if not m:
        sys.exit('não achei MODEL/SKIN em ' + path)
    return json.loads(m.group(1)), m.group(2)


def player_rig():
    """corpo do jogador (Steve, braço largo) no formato de rig, coordenadas do Blockbench"""
    B = [('root', None, [0, 14.4, 0]), ('body', 'root', [0, 24, 0]), ('head', 'root', [0, 24, 0]),
         ('right_arm', 'root', [5, 22, 0]), ('left_arm', 'root', [-5, 22, 0]),
         ('right_leg', 'root', [1.9, 12, 0]), ('left_leg', 'root', [-1.9, 12, 0])]
    C = [('body', [-4, 12, -2], [4, 24, 2], [16, 16]), ('head', [-4, 24, -4], [4, 32, 4], [0, 0]),
         ('right_arm', [4, 12, -2], [8, 24, 2], [40, 16]), ('left_arm', [-8, 12, -2], [-4, 24, 2], [32, 48]),
         ('right_leg', [-0.1, 0, -2], [3.9, 12, 2], [0, 16]), ('left_leg', [-3.9, 0, -2], [0.1, 12, 2], [16, 48])]
    return dict(format='iafvivo-rig-1', name='jogador', texture=[64, 64], ground=0, top=32,
                bones=[dict(name=n, parent=p, pivot=v, rot=[0, 0, 0]) for n, p, v in B],
                cubes=[dict(bone=b, name=b, **{'from': f}, to=t, uv=uv, inflate=0, mirror=False, origin=None) for b, f, t, uv in C])


def player_skin(path):
    """skin lisa: pele, camisa, calça e sapato em tons diferentes, para ver os membros"""
    from PIL import Image, ImageDraw
    im = Image.new('RGBA', (64, 64), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    skin, shirt, sleeve, pants, shoe, hair = (214, 168, 132, 255), (64, 150, 160, 255), (52, 124, 134, 255), (60, 70, 140, 255), (70, 70, 70, 255), (80, 55, 35, 255)
    d.rectangle([0, 0, 31, 15], fill=skin); d.rectangle([8, 0, 15, 7], fill=hair); d.rectangle([0, 8, 31, 9], fill=hair)
    d.rectangle([8, 12, 9, 12], fill=(255, 255, 255, 255)); d.rectangle([14, 12, 15, 12], fill=(255, 255, 255, 255))
    d.rectangle([16, 16, 39, 31], fill=shirt)
    for x0, y0 in ((40, 16), (32, 48)):
        d.rectangle([x0, y0, x0 + 15, y0 + 15], fill=sleeve); d.rectangle([x0, y0 + 12, x0 + 15, y0 + 15], fill=skin)
        d.rectangle([x0 + 8, y0, x0 + 11, y0 + 3], fill=skin)
    for x0, y0 in ((0, 16), (16, 48)):
        d.rectangle([x0, y0, x0 + 15, y0 + 15], fill=pants); d.rectangle([x0, y0 + 13, x0 + 15, y0 + 15], fill=shoe)
        d.rectangle([x0 + 8, y0, x0 + 11, y0 + 3], fill=shoe)
    im.save(path)


ANIMADORES = {
    'dragao': dict(title='Animador de Dragão', rig={}, source='built'),
    'jogador': dict(title='Animador de Jogador', source='player', rig=dict(
        store='player-anim',
        chains=dict(neck=['head'], armR=['right_arm'], armL=['left_arm'], legR=['right_leg'], legL=['left_leg']),
        ends=dict(neck='head', armR='right_arm', armL='left_arm', legR='right_leg', legL='left_leg'),
        body=['root', 'body'], extra=[], small=None, endPoints={}, liftBone='root',
        sliders=dict(bPitch=['root', 0, -1], bYaw=['root', 1, 1], bRoll=['root', 2, 1], bWaist=['body', 0, -1]),
        labels=dict(root='corpo inteiro (giro e altura)', body='tronco', head='cabeça', right_arm='mão D (braço inteiro)', left_arm='mão E (braço inteiro)',
                    right_leg='pé D (perna inteira)', left_leg='pé E (perna inteira)'),
        smallHelp='', pairs=[['right_arm', 'left_arm'], ['right_leg', 'left_leg']],
        rootY=24, cam=[42, 26, 48], target=[0, 15, 0], note='eixos do Minecraft; root gira o corpo todo', handle=0.7)),
    'ciclope': dict(title='Animador de Ciclope', source='rig', rigfile='ciclope.json', tex='ciclope.png', rig=dict(
        store='ciclope-anim',
        chains=dict(neck=['UpperBody', 'Costas', 'Head'], armR=['rightarm', 'rightarm2'], armL=['leftarm', 'leftarm2'],
                    legR=['rightleg', 'rightleg2'], legL=['leftleg', 'leftleg2']),
        ends=dict(neck='Head', armR='rightarm2', armL='leftarm2', legR='rightleg2', legL='leftleg2'),
        body=['body'], extra=['Jaw', 'Belly', 'Chest', 'Horn', 'rightear', 'Leftear', 'Eye'], small=None,
        endPoints={}, liftBone='body',
        sliders=dict(bPitch=['UpperBody', 0, -1], bYaw=['UpperBody', 1, 1], bRoll=['UpperBody', 2, 1], bWaist=['Costas', 0, -1]),
        labels=dict(body='quadril (corpo todo)', UpperBody='lombar (base da coluna)', Costas='costas (meio da coluna)', Belly='barriga', Chest='peito', Head='cabeça', Jaw='mandíbula',
                    Eye='olho', Eye_1='pupila', Horn='chifre', Horn2='ponta do chifre', rightear='orelha D', Leftear='orelha E',
                    rightarm='cotovelo D (braço)', rightarm2='mão D (antebraço)', leftarm='cotovelo E (braço)', leftarm2='mão E (antebraço)',
                    rightleg='joelho D (coxa)', rightleg2='pé D (canela)', leftleg='joelho E (coxa)', leftleg2='pé E (canela)',
                    topTeethR='dentes de cima D', topTeethL='dentes de cima E', bottomTeethR='dentes de baixo D', bottomTeethL='dentes de baixo E'),
        smallHelp='', pairs=[['rightarm', 'leftarm'], ['rightarm2', 'leftarm2'], ['rightleg', 'leftleg'], ['rightleg2', 'leftleg2'],
                             ['rightear', 'Leftear'], ['topTeethR', 'topTeethL'], ['bottomTeethR', 'bottomTeethL']],
        cam=[120, 70, 130], target=[0, 30, 0], note='eixos do Minecraft', handle=2.2)),
}


def main():
    tpl = open(os.path.join(ED, 'template.html'), encoding='utf-8').read()
    dmodel, dskin = json.load(open(os.path.join(ED, 'model.json'))), data_url(os.path.join(ED, 'dragao.png'))
    models = {}
    for key, a in ANIMADORES.items():
        rig = dict(a['rig'])
        if a['source'] == 'built':
            model, skin = dmodel, dskin
            # o mesmo modelo vai para o mod (rigs/dragao.json): as partes do corpo do dragão no jogo (escalada, golpes)
            json.dump(dmodel, open(os.path.join(RIGS, 'dragao.json'), 'w'), separators=(',', ':'))
        elif a['source'] == 'player':
            pr = player_rig(); json.dump(pr, open(os.path.join(TOOLRIG, 'jogador.json'), 'w'), indent=1)
            png = os.path.join(TOOLRIG, 'jogador.png'); player_skin(png)
            model, skin = rig_to_model(pr), data_url(png)
        else:
            r = json.load(open(os.path.join(RIGS, a['rigfile'])))
            model, skin = rig_to_model(r), data_url(os.path.join(TEX, a['tex']))
            rig.setdefault('rootY', round(24 - r['ground'], 3))
        models[key] = dict(title=a['title'], model=model, skin=skin, rig=rig)
        print('ok', a['title'], len(model['cubes']), 'partes')
    out = os.path.join(ED, 'Animador.html')
    open(out, 'w', encoding='utf-8').write(tpl.replace('__MODELS__', json.dumps(models, ensure_ascii=False, separators=(',', ':'))))
    print('ok', out)


if __name__ == '__main__':
    main()
