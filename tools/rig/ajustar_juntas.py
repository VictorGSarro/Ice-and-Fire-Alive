#!/usr/bin/env python3
"""
Refaz as juntas de um rig (iafvivo-rig-1) sem mudar o desenho: cada osso pode ganhar outro pai e outro pivô
(dado no lugar em que ele aparece, com todas as rotações de descanso), e cada cubo pode mudar de osso. Os cubos
são reescritos para ficarem exatamente onde estavam.

Uso: python3 ajustar_juntas.py rig.json juntas.json saida.json

juntas.json:
  {"bones": [{"name": "Costas", "parent": "UpperBody", "at": [0, 43, 1], "rot": [0, 0, 0]}, ...],   # na ordem final
   "cubes": {"UpperBody_1": "Costas"}}                                                            # cubo (nome) -> osso
  "at" pode ser [x, y, z] (lugar visto), "center:CUBO" (centro do cubo), "keep" (onde já está) ou
  "end:CUBO:0|1:recuo" (centro de uma das pontas do cubo no seu eixo mais longo, recuado para dentro).
  "rot" ausente: a rotação de descanso de antes.
"""
import json, math, sys
import numpy as np

def R(r):
    x, y, z = np.radians(r)
    Rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    Ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    Rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return Rz @ Ry @ Rx

def euler(M):
    y = math.asin(max(-1.0, min(1.0, -M[2, 0])))
    if abs(M[2, 0]) < 0.99999:
        x = math.atan2(M[2, 1], M[2, 2]); z = math.atan2(M[1, 0], M[0, 0])
    else:
        x = math.atan2(-M[1, 2], M[1, 1]); z = 0.0
    return [math.degrees(x), math.degrees(y), math.degrees(z)]

class Chain:
    """as rotações de descanso de um osso e dos pais dele, como transformação rígida (M p + t)"""
    def __init__(self, bones, name):
        self.M, self.t = np.eye(3), np.zeros(3)
        b = bones.get(name)
        while b is not None:            # o próprio osso primeiro, depois cada pai
            o = np.array(b['pivot'], float); r = R(b['rot'])
            self.M, self.t = r @ self.M, r @ (self.t - o) + o
            b = bones.get(b['parent'])
    def __call__(self, p): return self.M @ np.asarray(p, float) + self.t
    def inv(self, q): return self.M.T @ (np.asarray(q, float) - self.t)

def cube_tf(c):
    if c.get('rot'):
        r = R(c['rot']); o = np.array(c['origin'], float)
        return r, o - r @ o
    return np.eye(3), np.zeros(3)

def main(src, spec, out):
    rig = json.load(open(src, encoding='utf-8')); sp = json.load(open(spec, encoding='utf-8'))
    old = {b['name']: b for b in rig['bones']}
    cubes = {c.get('name'): c for c in rig['cubes']}

    def at(v, b):
        if v == 'keep':
            return Chain(old, b['parent'])(b['pivot']) if b['parent'] else np.array(b['pivot'], float)
        if isinstance(v, str) and v.startswith('center:'):
            c = cubes[v[7:]]; M, t = cube_tf(c); f, to = np.array(c['from'], float), np.array(c['to'], float)
            return Chain(old, c['bone'])(M @ ((f + to) / 2) + t)
        if isinstance(v, str) and v.startswith('end:'):
            _, cn, k, back = v.split(':'); c = cubes[cn]; M, t = cube_tf(c)
            f, to = np.array(c['from'], float), np.array(c['to'], float); d = to - f; a = int(np.argmax(np.abs(d)))
            m = (f + to) / 2; e = m.copy(); e[a] = (f if k == '0' else to)[a]
            e = e + (m - e) / np.linalg.norm(m - e) * float(back)
            return Chain(old, c['bone'])(M @ e + t)
        return np.array(v, float)

    new, order = {}, []
    for s in sp['bones']:
        b0 = old.get(s['name'], {'name': s['name'], 'parent': None, 'pivot': [0, 0, 0], 'rot': [0, 0, 0]})
        parent = s.get('parent', b0['parent'])
        w = at(s.get('at', 'keep'), b0)
        p = Chain(new, parent).inv(w) if parent else w
        nb = {'name': s['name'], 'parent': parent, 'pivot': [round(float(x), 4) for x in p], 'rot': s.get('rot', b0['rot'])}
        new[nb['name']] = nb; order.append(nb)
    missing = set(old) - set(new)
    if missing: sys.exit('ossos sem lugar no juntas.json: ' + ', '.join(sorted(missing)))

    out_cubes = []
    for c in rig['cubes']:
        nb = sp.get('cubes', {}).get(c.get('name'), c['bone'])
        M0, t0 = cube_tf(c); A = Chain(old, c['bone']); B = Chain(new, nb)
        Q = B.M.T @ A.M @ M0                                   # a rotação do cubo, já no osso novo
        f, to = np.array(c['from'], float), np.array(c['to'], float); cen = (f + to) / 2
        nc = B.inv(A(M0 @ cen + t0))                           # o centro do cubo, no osso novo
        d = dict(c); d['bone'] = nb
        half = (to - f) / 2
        d['from'] = [round(float(x), 4) for x in nc - half]; d['to'] = [round(float(x), 4) for x in nc + half]
        d.pop('rot', None); d.pop('origin', None)
        if np.abs(Q - np.eye(3)).max() > 1e-5:
            d['origin'] = [round(float(x), 4) for x in nc]; d['rot'] = [round(v, 4) for v in euler(Q)]
        out_cubes.append(d)
    res = dict(rig); res['bones'] = order; res['cubes'] = out_cubes
    # conferência: cada canto de cada cubo no mesmo lugar
    worst = 0.0
    for c0, c1 in zip(rig['cubes'], out_cubes):
        for cc, bones in ((c0, old), (c1, new)):
            M, t = cube_tf(cc); ch = Chain(bones, cc['bone']); f, to = np.array(cc['from'], float), np.array(cc['to'], float)
            pts = [ch(M @ np.array([(to if i >> k & 1 else f)[k] for k in range(3)]) + t) for i in range(8)]
            if cc is c0: a = pts
            else: worst = max(worst, max(np.linalg.norm(x - y) for x, y in zip(a, pts)))
    json.dump(res, open(out, 'w', encoding='utf-8'), indent=1, ensure_ascii=False)
    print(f'{out}: {len(order)} ossos, {len(out_cubes)} cubos, maior diferença de desenho {worst:.5f}')

if __name__ == '__main__':
    main(*sys.argv[1:4])
