#!/usr/bin/env python3
"""
Converte um modelo do Blockbench (.bbmodel, formato Modded Entity, Box UV) num rig do IaF Vivo
(assets/iafvivo/rigs/<nome>.json, formato iafvivo-rig-1), que o jogo monta sozinho (sem código novo por monstro).

Uso: python3 bbmodel_para_rig.py modelo.bbmodel saida.json [textura_saida.png]

O rig guarda tudo em coordenadas do Blockbench (como você vê no programa):
  bones: nome, pai, pivô (origin) e rotação (graus) de cada grupo
  cubes: o osso dono, from/to, uv (canto da caixa na textura), inflate, mirror, e pivô/rotação próprios
         quando o cubo foi girado sozinho (no jogo ele vira uma peça filha, como o Blockbench exporta)
  ground / top: o ponto mais baixo e o mais alto já com as rotações (o jogo encosta o mais baixo no chão
          e ajusta o tamanho para a altura da caixa de colisão do bicho)
O jogo converte para o espaço do Minecraft (x -> -x, y -> 24 - y, rotações -x, -y, z).
Avisos (nomes repetidos, cubos sobrepostos, peças sem textura) saem na tela.
"""
import base64, json, math, sys

def rot(v, r, o):
    """gira o ponto v em volta de o pelos ângulos r (graus, ordem Z*Y*X do Blockbench)"""
    x, y, z = v[0] - o[0], v[1] - o[1], v[2] - o[2]
    ax, ay, az = (math.radians(a) for a in r)
    # X
    y, z = y * math.cos(ax) - z * math.sin(ax), y * math.sin(ax) + z * math.cos(ax)
    # Y
    x, z = x * math.cos(ay) + z * math.sin(ay), -x * math.sin(ay) + z * math.cos(ay)
    # Z
    x, y = x * math.cos(az) - y * math.sin(az), x * math.sin(az) + y * math.cos(az)
    return [x + o[0], y + o[1], z + o[2]]

def main(src, out, tex_out=None):
    m = json.load(open(src, encoding='utf-8'))
    els = {e['uuid']: e for e in m.get('elements', [])}
    groups = {g['uuid']: g for g in m.get('groups', [])}      # Blockbench 5: grupos à parte, o outliner aponta por uuid
    bones, cubes, warn = [], [], []
    seen = {}

    def group_of(node):
        if isinstance(node, str):
            return groups.get(node)
        if isinstance(node, dict) and 'uuid' in node:
            return groups.get(node['uuid'], node)
        return None

    def walk(nodes, parent, chain):
        for n in nodes:
            uid = n if isinstance(n, str) else n.get('uuid')
            if uid in els:
                e = els[uid]
                if e.get('type', 'cube') != 'cube': continue
                c = {'bone': parent, 'name': e.get('name', 'cube'), 'from': e['from'], 'to': e['to'],
                     'uv': e.get('uv_offset', [0, 0]), 'inflate': e.get('inflate', 0), 'mirror': bool(e.get('mirror_uv'))}
                r = e.get('rotation', [0, 0, 0])
                if any(abs(a) > 1e-6 for a in r):
                    c['origin'] = e.get('origin', [0, 0, 0]); c['rot'] = r
                cubes.append(c)
                continue
            g = group_of(n)
            if g is None: continue
            name = g['name']
            if name in seen:
                k = 2
                while f"{name}_{k}" in seen: k += 1
                warn.append(f"osso '{name}' repetido: o segundo virou '{name}_{k}'")
                name = f"{name}_{k}"
            seen[name] = True
            bones.append({'name': name, 'parent': parent, 'pivot': g.get('origin', [0, 0, 0]), 'rot': g.get('rotation', [0, 0, 0])})
            kids = n.get('children', []) if isinstance(n, dict) else g.get('children', [])
            walk(kids, name, chain + [name])

    walk(m['outliner'], None, [])
    if any(c['bone'] is None for c in cubes):
        bones.insert(0, {'name': 'root', 'parent': None, 'pivot': [0, 0, 0], 'rot': [0, 0, 0]})
        for c in cubes:
            if c['bone'] is None: c['bone'] = 'root'
        for b in bones[1:]:
            if b['parent'] is None: b['parent'] = 'root'

    # o ponto mais baixo com todas as rotações (cubo, depois cada osso até a raiz)
    by = {b['name']: b for b in bones}
    low, high = 1e9, -1e9
    for c in cubes:
        f, t = c['from'], c['to']
        for i in range(8):
            p = [(t if i >> k & 1 else f)[k] for k in range(3)]
            if 'rot' in c: p = rot(p, c['rot'], c['origin'])
            b = by.get(c['bone'])
            while b is not None:
                p = rot(p, b['rot'], b['pivot'])
                b = by.get(b['parent'])
            low = min(low, p[1]); high = max(high, p[1])

    # avisos que ajudam a corrigir o modelo
    keys = {}
    for c in cubes:
        k = (c['bone'], tuple(round(v) for v in c['from']), tuple(round(v) for v in c['to']), tuple(round(v) for v in c.get('rot', [0, 0, 0])))
        if k in keys: warn.append(f"cubos '{keys[k]}' e '{c['name']}' em {c['bone']} quase no mesmo lugar (piscam no jogo)")
        else: keys[k] = c['name']
    res = m.get('resolution', {'width': 64, 'height': 64})
    rig = {'format': 'iafvivo-rig-1', 'name': m.get('name', ''), 'texture': [res['width'], res['height']],
           'ground': round(low, 4), 'top': round(high, 4), 'bones': bones, 'cubes': cubes}
    json.dump(rig, open(out, 'w', encoding='utf-8'), indent=1, ensure_ascii=False)
    if tex_out and m.get('textures'):
        src_tex = m['textures'][0].get('source', '')
        if src_tex.startswith('data:image/png;base64,'):
            open(tex_out, 'wb').write(base64.b64decode(src_tex.split(',', 1)[1]))
    print(f"{out}: {len(bones)} ossos, {len(cubes)} cubos, textura {res['width']}x{res['height']}, chão em y={low:.2f}")
    for w in warn: print('aviso:', w)

if __name__ == '__main__':
    main(*sys.argv[1:4])
