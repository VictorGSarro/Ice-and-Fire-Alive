import math, copy, sys, numpy as np, json
from life import *
REST = ({}, 0.0)
SIT = clipframe('sentado', 0)
SLEEP = (json.load(open('/tmp/tbl/sleepdiff.json')), -6.0)
SLEEP[0]['Head'] = [SLEEP[0]['Head'][0] + 15.5, SLEEP[0]['Head'][1], SLEEP[0]['Head'][2]]   # the chin down, as in the game now
def grp(n):
    if n == 'lift' or n.startswith('Body'): return 'body'
    if n.startswith(('Thigh', 'Leg', 'Toe')): return 'legs'
    if n.startswith(('Neck', 'Head', 'Jaw')): return 'neck'
    if n.startswith(('Tail', 'Club')): return 'tail'
    return 'wings'
NECK = ['Neck1', 'Neck2', 'Neck3', 'Head']; TAIL = ['Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club']
FING = ['finger%s%d.%d' % (s, i, j) for s in 'RL' for i in (1, 2, 3, 4) for j in (1, 2)]

def build(name, length, A_, B_, W, extra, contacts, note, springs_on=True, dt=0.05, hold=0.35):
    """W: group -> curve 0..1 from A_ to B_; extra(t, bones) adds offsets; contacts: limb -> target(t) or None"""
    n = int(round(length / dt)); frames = []
    startEnds = {l: endpos(A_[0], A_[1], l) for l in LIMBS}; endEnds = {l: endpos(B_[0], B_[1], l) for l in LIMBS}
    for k in range(n + 1):
        t = k * dt
        b, l = mixpose(A_, B_, lambda bn: W[grp(bn)](t))
        b = {x: list(v) for x, v in b.items()}
        l += extra(t, b) or 0.0
        frames.append([b, l])
    if springs_on:
        springs(frames, [(TAIL, 9.0, 0.55), (NECK, 12.0, 0.6), (FING, 16.0, 0.5)], dt)
    floor(frames, A_, B_)
    for k, (b, l) in enumerate(frames):                     # limbs on the ground where they stand (after the body has moved)
        t = k * dt
        for limb, f in contacts.items():
            if f is None: continue
            tgt = f(t, startEnds[limb], endEnds[limb])
            if tgt is not None: frames[k][0] = b = ik(b, l, limb, np.array(tgt))
    # the last moments come exactly to the end pose (so the next clip starts where this one ends)
    m = int(hold / dt)
    for j in range(m + 1):
        k = n - m + j; w = ss(j / m)
        b, l = frames[k]; frames[k] = list(mixpose((b, l), B_, w))
    return write(name, length, frames, dt, note)

import audit
LIFTFIX = 0.0
def floor(frames, A_, B_):
    """nothing goes deeper into the ground than it is at the start or the end: the body rides up, the tail lifts"""
    pa = audit.parts(*A_); pb = audit.parts(*B_)
    lim = {k: min(pa[k], pb[k]) - 0.3 for k in pa}
    for fr in frames:
        for it in range(12):
            p = audit.parts(fr[0], fr[1]); moved = False
            d = lim['body'] - p['body']
            if d > 0.05: fr[1] += d; moved = True
            d = lim['tail'] - p['tail']
            if d > 0.05 and lim['body'] - p['body'] <= 0.05:
                keep = {x: list(fr[0].get(x, [0, 0, 0])) for x in TAIL}
                for x, w in zip(TAIL, (0.4, 0.5, 0.6, 0.7, 0.8, 0.8)): add(fr[0], x, [min(5.0, 2.0 * d) * w, 0, 0])
                if lim['tail'] - audit.parts(fr[0], fr[1])['tail'] > d - 0.1:   # no help (it is the tail's root): the hips ride up a little
                    fr[0].update(keep); fr.append(d) if len(fr) == 2 else None
                else: moved = True
            d = lim['neck/head'] - p['neck/head']
            if d > 0.05: add(fr[0], 'Neck1', [-1.5 * d, 0, 0]); moved = True
            if not moved: break
    # where only riding up helps (the tail's root under the hips), the hips ride up smoothly, not in a jump
    need = [fr[2] if len(fr) > 2 else 0.0 for fr in frames]
    for fr in frames: del fr[2:]
    n = len(need); r = 6
    mx = [max(need[max(0, i - r):i + r + 1]) for i in range(n)]
    sm = [sum(mx[max(0, i - r):i + r + 1]) / len(mx[max(0, i - r):i + r + 1]) for i in range(n)]
    for fr, c in zip(frames, sm): fr[1] += c * LIFTFIX

def planted(*steps):
    """a limb planted at its start, then stepping: steps = [(t0, t1, height, frac)] (frac 0..1 of the way start -> end)"""
    def f(t, p0, p1):
        prev = 0.0; at = None
        for (t0, t1, h, fr) in steps:
            a = p0 + (p1 - p0) * prev; b_ = p0 + (p1 - p0) * fr
            if t < t0: return a
            if t <= t1: return step(a, b_, t0, t1, h)(t)
            prev = fr
        return p0 + (p1 - p0) * prev
    return f

def bump(t, t0, t1, v):   # a smooth hump from t0 to t1 peaking v
    if t <= t0 or t >= t1: return 0.0
    return v * math.sin(math.pi * (t - t0) / (t1 - t0)) ** 2

# ======================================================== sit down
def sit_in():
    W = {'body': K([(0, 0), (1.05, 0.05), (1.7, 1.0)]), 'legs': K([(0, 0), (1.7, 1)]), 'tail': K([(0, 0), (1.0, 0.1), (1.9, 1.0)]),
         'neck': K([(0, 0), (1.3, 0.15), (2.1, 1.0)]), 'wings': K([(0, 0), (1.5, 0.3), (2.2, 1.0)])}
    def ex(t, b):
        # weight forward onto the wings first, the head dipping as a counterweight while the hind legs step up
        lean = bump(t, 0.0, 1.25, 1.0)
        add(b, 'BodyUpper', [5 * lean, 0, 0]); add(b, 'Neck1', [8 * lean, 0, 0]); add(b, 'Neck3', [-6 * lean, 0, 0]); add(b, 'Head', [6 * lean, 0, 0])
        add(b, 'Tail1', [5 * lean, 0, 0]); add(b, 'Tail2', [3 * lean, 0, 0])           # tail up to balance
        # hips sway off the leg that steps: right steps at 0.3, left at 0.75
        sway = bump(t, 0.2, 0.75, 1.0) - bump(t, 0.65, 1.2, 1.0)
        add(b, 'BodyLower', [0, 3 * sway, -5 * sway]); add(b, 'BodyUpper', [0, 0, -2 * sway])
        add(b, 'Tail1', [0, -5 * sway, 0]); add(b, 'Neck1', [0, 3 * sway, 0])
        # letting the weight down: the hips sink a little past and come back
        drop = bump(t, 1.45, 2.05, 1.0)
        add(b, 'BodyLower', [-1.0 * drop, 0, 0])
        # sitting up: the neck lifts and the chest takes a breath
        add(b, 'BodyUpper', [-1.5 * bump(t, 2.0, 2.6, 1.0), 0, 0])
        return -0.25 * lean - 0.35 * drop
    C = {'footR': planted((0.25, 0.65, 2.4, 1.0)), 'footL': planted((0.7, 1.1, 2.4, 1.0)),
         'handR': planted((1.75, 2.05, 1.2, 1.0)), 'handL': planted((1.9, 2.2, 1.2, 1.0))}
    return build('sentar_entrar', 2.7, REST, SIT, W, ex, C,
                 'Transicao de pe para sentado: joga o peso para frente nas asas (a cabeca desce e a cauda sobe de contrapeso), '
                 'pisa com a pata direita e depois a esquerda para frente, balancando o quadril para o lado da que fica, solta o peso '
                 'e o quadril afunda e volta, a cauda assenta no chao, ajeita as asas uma de cada vez e ergue o pescoco respirando.')

# ======================================================== stand up from sitting
def sit_out():
    W = {'body': K([(0, 0), (0.45, 0.05), (1.25, 0.85), (1.7, 1.0)]), 'legs': K([(0, 0), (1.9, 1)]), 'tail': K([(0, 0), (0.9, 0.1), (1.9, 1.0)]),
         'neck': K([(0, 0), (0.5, 0.35), (1.8, 1.0)]), 'wings': K([(0, 0), (1.6, 1.0)])}
    def ex(t, b):
        # head and chest forward over the wings first (to get the weight off the hips), then a push
        lean = bump(t, 0.0, 1.4, 1.0)
        add(b, 'BodyUpper', [7 * lean, 0, 0]); add(b, 'Neck1', [10 * lean, 0, 0]); add(b, 'Neck3', [-6 * lean, 0, 0]); add(b, 'Head', [5 * lean, 0, 0])
        push = bump(t, 0.55, 1.05, 1.0)                                   # the effort: a short hold before the hips come up
        add(b, 'BodyLower', [3 * push, 0, 0])
        sway = bump(t, 1.0, 1.5, 1.0) - bump(t, 1.4, 1.95, 1.0)
        add(b, 'BodyLower', [0, 3 * sway, -5 * sway]); add(b, 'Tail1', [0, -6 * sway, 0])
        add(b, 'Tail1', [6 * bump(t, 1.2, 2.2, 1.0), 0, 0])             # the tail swings up off the ground last
        return -0.3 * lean + 0.2 * bump(t, 1.0, 1.6, 1.0)
    C = {'handR': planted((0.15, 0.4, 1.0, 1.0)), 'handL': planted((0.3, 0.55, 1.0, 1.0)),
         'footR': planted((1.05, 1.45, 2.2, 1.0)), 'footL': planted((1.45, 1.85, 2.2, 1.0))}
    return build('sentar_sair', 2.3, SIT, REST, W, ex, C,
                 'Transicao de sentado para de pe: apoia bem as asas no chao (uma, depois a outra), joga o peito e a cabeca para '
                 'frente para tirar o peso do quadril, segura um instante fazendo forca e empurra; o quadril sobe, as patas de '
                 'tras dao um passo para tras uma de cada vez, e a cauda sai do chao por ultimo.')

# ======================================================== lie down to sleep
def lie_down():
    W = {'body': K([(0, 0), (1.0, 0.05), (1.6, 0.45), (2.3, 1.0)]), 'legs': K([(0, 0), (1.1, 0.3), (2.2, 1)]),
         'tail': K([(0, 0), (1.6, 0.15), (3.3, 1.0)]), 'neck': K([(0, 0), (1.9, 0.2), (3.0, 1.0)]),
         'wings': K([(0, 0), (1.5, 0.1), (2.6, 1.0)])}
    def ex(t, b):
        sniff = bump(t, 0.0, 1.2, 1.0)                                    # looks down at the spot, sniffs it
        add(b, 'Neck1', [14 * sniff, 0, 0]); add(b, 'Neck3', [-4 * sniff, 0, 0]); add(b, 'Head', [12 * sniff, 0, 0])
        add(b, 'Jaw', [3 * bump(t, 0.5, 0.75, 1.0) + 3 * bump(t, 0.8, 1.05, 1.0), 0, 0])
        add(b, 'Tail1', [4 * sniff, 0, 0])
        sway = bump(t, 0.35, 0.8, 1.0) - bump(t, 0.75, 1.2, 1.0)
        add(b, 'BodyLower', [0, 3 * sway, -5 * sway]); add(b, 'Tail1', [0, -5 * sway, 0])
        drop = bump(t, 1.9, 2.45, 1.0)                                    # lets itself down: a soft thump onto the belly
        add(b, 'BodyUpper', [-1.5 * drop, 0, 0])
        sigh = bump(t, 3.2, 4.0, 1.0)                                     # and a long sigh once it is down
        add(b, 'BodyUpper', [-1.5 * sigh, 0, 0]); add(b, 'Neck1', [-1.0 * sigh, 0, 0])
        return -0.5 * drop + 0.35 * sigh
    C = {'footR': planted((0.35, 0.8, 2.4, 1.0)), 'footL': planted((0.8, 1.25, 2.4, 1.0)),
         'handL': planted((1.35, 1.7, 1.5, 1.0)), 'handR': planted((1.5, 1.85, 1.0, 1.0))}
    return build('dormir_deitar', 4.2, REST, SLEEP, W, ex, C,
                 'Transicao de pe para dormir: baixa a cabeca e cheira o lugar, pisa para frente com uma pata de tras e depois a outra '
                 '(o quadril balanca), avanca uma asa e a outra, solta o peso e deita a barriga no chao com um baque leve, dobra as '
                 'asas, enrola o pescoco de lado ate o queixo encostar no chao, a cauda varre em volta e assenta por ultimo, e '
                 'solta um suspiro longo.')

# ======================================================== get up from sleep
def get_up():
    W = {'neck': K([(0, 0), (0.3, 0.1), (1.0, 0.75), (2.4, 1.0)]), 'wings': K([(0, 0), (0.7, 0.1), (1.4, 0.8), (2.0, 1.0)]),
         'body': K([(0, 0), (1.2, 0.05), (2.0, 0.8), (2.5, 1.0)]), 'legs': K([(0, 0), (1.5, 0.2), (2.7, 1)]),
         'tail': K([(0, 0), (1.6, 0.1), (3.2, 1.0)])}
    def ex(t, b):
        lift = bump(t, 0.0, 1.0, 1.0)                                     # the head comes up first, blinking awake, and looks around
        add(b, 'Neck1', [-6 * lift, 0, 0]); add(b, 'Head', [-6 * lift, 0, 0])
        look = bump(t, 0.9, 1.6, 1.0) - bump(t, 1.5, 2.2, 1.0)
        add(b, 'Neck3', [0, 12 * look, 0]); add(b, 'Head', [0, 10 * look, 0])
        push = bump(t, 1.3, 2.0, 1.0)                                     # the wings planted, the chest pushed up hard
        add(b, 'BodyUpper', [-5 * push, 0, 0]); add(b, 'Neck1', [6 * push, 0, 0])
        sway = bump(t, 1.8, 2.3, 1.0) - bump(t, 2.2, 2.7, 1.0)
        add(b, 'BodyLower', [0, 3 * sway, -5 * sway]); add(b, 'Tail1', [0, -6 * sway, 0])
        shake = bump(t, 2.7, 3.4, 1.0) * math.sin((t - 2.7) * 28)         # a shake of the head, fully awake
        add(b, 'Head', [0, 0, 9 * shake]); add(b, 'Neck3', [0, 0, -4 * shake])
        return 0.6 * push
    C = {'handR': planted((1.0, 1.35, 3.0, 1.0)), 'handL': planted((1.1, 1.45, 3.0, 1.0)),
         'footR': planted((1.75, 2.2, 2.4, 1.0)), 'footL': planted((2.2, 2.65, 2.4, 1.0))}
    return build('dormir_levantar', 3.6, SLEEP, REST, W, ex, C,
                 'Transicao de dormindo para de pe: a cabeca sobe primeiro e olha em volta, as asas desdobram e se apoiam no chao, '
                 'o peito empurra para cima fazendo forca, o quadril sobe e as patas de tras pisam para tras uma de cada vez, a '
                 'cauda levanta por ultimo, e ele sacode a cabeca no fim.')

# ======================================================== wings in flight
def keyed(keys, t, delay):
    """pose at t through keyed poses [(time, (bones, lift))], each bone group late by delay[group] seconds"""
    def at(tt):
        if tt <= keys[0][0]: return keys[0][1]
        for i in range(len(keys) - 1):
            if keys[i][0] <= tt <= keys[i + 1][0]:
                s = (tt - keys[i][0]) / (keys[i + 1][0] - keys[i][0]); return mixpose(keys[i][1], keys[i + 1][1], ss(s))
        return keys[-1][1]
    out = {}; lift = 0.0
    names = set()
    for _, (b, _) in keys: names |= set(b)
    cache = {}
    for n in names | {'lift'}:
        d = delay.get(grp(n), 0.0)
        if d not in cache: cache[d] = at(t - d)
        b, l = cache[d]
        if n == 'lift': lift = l
        else: out[n] = list(b.get(n, [0, 0, 0]))
    return out, lift

def wings(name, length, keys, note, dt=0.04):
    delay = {'wings': 0.0, 'body': 0.08, 'neck': 0.12, 'tail': 0.18, 'legs': 0.1}
    n = int(round(length / dt)); frames = []
    prevY = None; heave = 0.0; hv = 0.0
    for k in range(n + 1):
        t = k * dt
        b, l = keyed(keys, t, delay)
        # the body answers the wings: a downstroke lifts it and tips the nose down a touch, an upstroke lets it sink
        y = (endpos(b, l, 'handR')[1] + endpos(b, l, 'handL')[1]) / 2
        vy = 0.0 if prevY is None else (y - prevY) / dt; prevY = y
        tgt = max(-1.2, min(1.2, -0.012 * vy))
        hv += (40 * (tgt - heave) - 9 * hv) * dt; heave += hv * dt
        l += heave; add(b, 'BodyUpper', [-1.2 * heave, 0, 0]); add(b, 'Neck1', [1.0 * heave, 0, 0]); add(b, 'Tail1', [0.8 * heave, 0, 0])
        frames.append([b, l])
    springs(frames, [(TAIL, 8.0, 0.5), (NECK, 11.0, 0.6), (FING, 22.0, 0.75)], dt)
    m = int(0.2 / dt)
    for j in range(m + 1):
        kk = n - m + j; frames[kk] = list(mixpose(tuple(frames[kk]), keys[-1][1], ss(j / m)))
    for j in range(m + 1):
        frames[j] = list(mixpose(keys[0][1], tuple(frames[j]), ss(j / m)))
    return write(name, length, frames, dt, note)

def tweak(p, ch):
    b = {k: list(v) for k, v in p[0].items()}; l = p[1]
    for n, d in ch.items():
        if n == 'lift': l += d; continue
        if '*' not in n: add(b, n, d); continue
        for s in ('R', 'L'):
            bn = n.replace('*', s); sg = 1 if s == 'R' else -1
            add(b, bn, [d[0], d[1] * sg, d[2] * sg])
    return (b, l)

def flight():
    TOP = clipframe('bater_asas', 0); MIDDOWN = clipframe('bater_asas', 2); BOTTOM = clipframe('bater_asas', 3)
    GLIDE = clipframe('planar', 0); DIVE = clipframe('mergulho', 0)
    fing = lambda a: {'finger*%d.1' % i: [a * (0.6 + 0.15 * i), 0, 0] for i in (1, 2, 3, 4)}
    wings('asas_planar_para_bater', 1.3, [
        (0.0, GLIDE),
        (0.3, tweak(GLIDE, {'arm*1': [0, 0, -6], 'arm*2': [0, 0, 4], **fing(-4)})),        # the wing gives a little: getting ready
        (0.7, tweak(mix3(GLIDE, TOP, 0.65), {'arm*2': [0, 0, -6]})),                     # up, the hand trailing (the air on it)
        (1.0, tweak(TOP, {'arm*2': [0, 0, 4]})),
        (1.3, TOP)],
        'Transicao planando para batendo as asas: a asa cede um pouco (preparo), sobe com a mao ficando para tras pelo ar, '
        'os dedos acompanham com atraso e firmam no alto; o corpo responde ao movimento e a batida comeca dali.')
    wings('asas_bater_para_planar', 1.5, [
        (0.0, TOP),
        (0.35, tweak(mix3(TOP, MIDDOWN, 0.7), fing(5))),                                 # the last stroke, slower, pressing the air
        (0.7, tweak(GLIDE, {'arm*1': [0, 0, -7], **fing(4)})),                              # spread out, a little low
        (1.0, tweak(GLIDE, {'arm*1': [0, 0, 3], **fing(-2)})),                              # swings past, then holds firm
        (1.25, tweak(GLIDE, {'arm*1': [0, 0, -1]})),
        (1.5, GLIDE)],
        'Transicao batendo para planando: a ultima batida desce mais devagar empurrando o ar (os dedos arqueiam com a forca e '
        'ficam firmes), as asas abrem esticadas, passam um pouco do ponto e firmam; o corpo sobe com a batida e assenta.')
    wings('asas_abrir_do_mergulho', 1.5, [
        (0.0, DIVE),
        (0.3, tweak(mix3(DIVE, GLIDE, 0.5), {'lift': 0.4})),                              # the wings come out of the fold
        (0.55, tweak(TOP, {'arm*1': [0, 0, 10], 'BodyUpper': [-8, 0, 0], **fing(-6), 'lift': 1.0})),   # wide open, chest up: braking, the air full in them
        (0.85, tweak(BOTTOM, {'arm*1': [0, 0, -6], **fing(7)})),                         # one hard stroke down
        (1.15, tweak(TOP, {'arm*2': [0, 0, 3]})),
        (1.5, TOP)],
        'Saindo do mergulho: as asas saem da dobra, abrem bem para cima com o peito levantando para frear (os dedos arqueiam com o '
        'ar), uma batida forte para baixo e volta ao bater normal.')
    wings('asas_fechar_para_mergulho', 1.2, [
        (0.0, GLIDE),
        (0.25, tweak(GLIDE, {'arm*1': [0, 0, 9], **fing(-3)})),                            # a small lift of the wings
        (0.6, tweak(mix3(GLIDE, DIVE, 0.6), {'Neck1': [-4, 0, 0]})),                       # folding back along the body, the neck reaching on
        (0.9, tweak(DIVE, {'arm*2': [0, 0, -3]})),
        (1.2, DIVE)],
        'Entrando no mergulho: as asas sobem um pouco, dobram para tras rente ao corpo (os dedos fecham por ultimo) e o pescoco '
        'estica para frente.')

def mix3(a, b, k): return mixpose(a, b, k)

if __name__ == '__main__':
    import audit
    fns = {'sit_in': sit_in, 'sit_out': sit_out, 'lie_down': lie_down, 'get_up': get_up, 'flight': lambda: flight() or json.load(open(OUT + 'asas_abrir_do_mergulho.json'))}
    for a in sys.argv[1:]:
        js = fns[a]()
        fr = js['frames']
        for i in range(0, len(fr), max(1, len(fr) // 8)): audit.report(js['name'] + '@%.2f' % fr[i]['time'], fr[i]['bones'], fr[i]['lift'])

