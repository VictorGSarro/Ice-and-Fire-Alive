#!/usr/bin/env python3
"""
Prévia em GIF de uma animação num rig (ciclope e futuros monstros), sem abrir o jogo.
Uso: python3 previa_gif.py rig.json textura.png animacao.json saida.gif [graus_de_giro_da_camera]
Desenha os cubos com a cor média da textura de cada um, luz simples, vista 3/4.
As animações estão nos eixos do modelo do jogo (x e y trocados de sinal em relação ao Blockbench).
"""
import json, math, sys
import numpy as np
from PIL import Image, ImageDraw

def R(r):
    x, y, z = np.radians(r)
    Rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    Ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    Rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return Rz @ Ry @ Rx

def cr(p0, p1, p2, p3, t):
    t2, t3 = t * t, t * t * t
    return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3)

def sample(a, t):
    fr = a['frames']; n = len(fr); L = a.get('length', fr[-1]['time'])
    if a.get('loop') and L > 0: t %= L
    i, s = n - 1, 0.0
    if not (t >= fr[-1]['time'] and not a.get('loop')):
        for k in range(n):
            end = fr[k + 1]['time'] if k + 1 < n else L
            if t < end or k == n - 1:
                i = k; s = min(1, max(0, (t - fr[k]['time']) / (end - fr[k]['time']))) if end > fr[k]['time'] else 0; break
    idx = (lambda k: k % n) if a.get('loop') else (lambda k: min(max(k, 0), n - 1))
    A, Bf, C, D = fr[idx(i - 1)], fr[i], fr[idx(i + 1)], fr[idx(i + 2)]
    curve = a.get('smooth') and n > 2
    se = s * s * (3 - 2 * s)
    names = set()
    for f in fr: names |= set(f['bones'])
    out = {}
    def g(f, b):
        return f['bones'].get(b, [0, 0, 0])
    for b in names:
        out[b] = [cr(g(A, b)[j], g(Bf, b)[j], g(C, b)[j], g(D, b)[j], s) if curve else g(Bf, b)[j] + (g(C, b)[j] - g(Bf, b)[j]) * se for j in range(3)]
    lift = cr(A.get('lift', 0), Bf.get('lift', 0), C.get('lift', 0), D.get('lift', 0), s) if curve else Bf.get('lift', 0) + (C.get('lift', 0) - Bf.get('lift', 0)) * se
    return out, lift

FACES = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]

def frame(rig, tex, pose, lift, yaw, size=360):
    bones = {b['name']: b for b in rig['bones']}
    first = rig['bones'][0]['name']
    def world(name, p):
        b = bones.get(name)
        while b is not None:
            d = pose.get(b['name'], [0, 0, 0])
            r = [b['rot'][0] - d[0], b['rot'][1] - d[1], b['rot'][2] + d[2]]      # modelo do jogo -> Blockbench
            o = np.array(b['pivot'], float)
            p = o + R(r) @ (p - o)
            if b['name'] == first: p = p + np.array([0, lift, 0])
            b = bones.get(b['parent'])
        return p
    cam = R([18, yaw, 0])
    light = np.array([0.4, 0.8, -0.45]); light /= np.linalg.norm(light)
    items = []
    for c in rig['cubes']:
        f, t = np.array(c['from'], float), np.array(c['to'], float)
        inf = c.get('inflate', 0); f -= inf; t += inf
        V = []
        for i in range(8):
            p = np.array([(t if i >> k & 1 else f)[k] for k in range(3)])
            if 'rot' in c: o = np.array(c['origin'], float); p = o + R(c['rot']) @ (p - o)
            V.append(cam @ world(c['bone'], p))
        u, v = c['uv']; w, h, dd = t - f
        col = np.array([150, 147, 142], float)
        if tex is not None:
            x0, y0 = int(u + dd), int(v + dd)
            reg = tex[max(0, y0):max(y0 + 1, int(y0 + h)), max(0, x0):max(x0 + 1, int(x0 + w))]
            reg = reg.reshape(-1, reg.shape[-1]) if reg.size else reg
            if reg.size:
                op = reg[reg[:, 3] > 10] if reg.shape[1] == 4 else reg
                if len(op): col = op[:, :3].mean(0)
        for fc in FACES:
            Q = [V[i] for i in fc]
            nrm = np.cross(Q[1] - Q[0], Q[2] - Q[0]); ln = np.linalg.norm(nrm)
            if ln < 1e-6: continue
            nrm /= ln
            sh = 0.55 + 0.45 * abs(float(nrm @ light))
            items.append((np.mean([q[2] for q in Q]), Q, tuple(int(min(255, x * sh)) for x in col)))
    img = Image.new('RGB', (size, size), (236, 236, 232))
    dr = ImageDraw.Draw(img)
    S = size / max(40.0, (rig.get("top", 64) - rig.get("ground", 0)) * 1.35)
    for _, Q, colr in sorted(items, key=lambda k: -k[0]):
        dr.polygon([(size / 2 + q[0] * S, size - 40 - (q[1] - rig.get('ground', 0)) * S) for q in Q], fill=colr, outline=tuple(int(x * 0.7) for x in colr))
    dr.line([(0, size - 40 + 1), (size, size - 40 + 1)], fill=(170, 170, 165))
    return img

if __name__ == '__main__':
    rig = json.load(open(sys.argv[1], encoding='utf-8'))
    tex = np.array(Image.open(sys.argv[2]).convert('RGBA')) if sys.argv[2] != '-' else None
    a = json.load(open(sys.argv[3], encoding='utf-8'))
    yaw = float(sys.argv[5]) if len(sys.argv) > 5 else 150
    L = a.get('length', a['frames'][-1]['time'])
    n = max(2, int(L * 15) + 1)
    frames = [frame(rig, tex, *sample(a, L * i / (n - 1) if not a.get('loop') else L * i / n), yaw) for i in range(n)]
    frames[0].save(sys.argv[4], save_all=True, append_images=frames[1:], duration=int(1000 / 15), loop=0)
    print(sys.argv[4], n, 'quadros')
