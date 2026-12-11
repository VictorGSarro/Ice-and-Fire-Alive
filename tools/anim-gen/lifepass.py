"""A pass over a whole clip for weight and life: dense frames, the tail and body balancing the neck, follow-through on the
tail, neck and wing fingers, and nothing deeper into the ground than the clip already had."""
import json, sys, math, copy
from life import *
import audit
NECK = ['Neck1', 'Neck2', 'Neck3', 'Head']; TAIL = ['Tail1', 'Tail2', 'Tail3', 'Tail4', 'Tail5', 'Club']
FING = ['finger%s%d.%d' % (s, i, j) for s in 'RL' for i in (1, 2, 3, 4) for j in (1, 2)]
def cr(p0, p1, p2, p3, t):
    t2 = t * t; t3 = t2 * t
    return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3)
def sampler(f):
    fr = f['frames']; loop = bool(f.get('loop')); L = f['length']
    keys = [(x['time'], x['bones'], x.get('lift', 0.0)) for x in fr]
    if loop and len(keys) > 1 and abs(keys[-1][0] - L) < 1e-6: keys = keys[:-1]      # the end is the start again
    names = set();  [names.update(k[1]) for k in keys]
    n = len(keys)
    def at(t):
        if loop: t = t % L
        else: t = min(max(t, 0), L)
        # the segment
        for i in range(n):
            t0 = keys[i][0]; t1 = keys[i + 1][0] if i + 1 < n else (L if loop else keys[i][0])
            if t0 <= t <= t1 or i == n - 1:
                s = 0 if t1 <= t0 else (t - t0) / (t1 - t0)
                g = (lambda k: keys[k % n]) if loop else (lambda k: keys[max(0, min(n - 1, k))])
                a, b, c, d = g(i - 1), g(i), g(i + 1), g(i + 2)
                bo = {m: [cr(a[1].get(m, [0, 0, 0])[x], b[1].get(m, [0, 0, 0])[x], c[1].get(m, [0, 0, 0])[x], d[1].get(m, [0, 0, 0])[x], s) for x in range(3)] for m in names}
                return bo, cr(a[2], b[2], c[2], d[2], s)
        return keys[-1][1], keys[-1][2]
    return at

def balance(b, base):
    """the head dipping lifts the tail; the neck swinging to one side swings the hips and tail the other way"""
    dn = sum(b.get(m, [0, 0, 0])[0] - base.get(m, [0, 0, 0])[0] for m in NECK[:3])
    dy = sum(b.get(m, [0, 0, 0])[1] - base.get(m, [0, 0, 0])[1] for m in NECK[:3])
    dn = max(-40, min(40, dn)); dy = max(-50, min(50, dy))
    add(b, 'Tail1', [0.18 * dn, -0.2 * dy, 0]); add(b, 'Tail2', [0.08 * dn, -0.1 * dy, 0])
    add(b, 'BodyLower', [0, -0.08 * dy, 0])

def run(name, springsOn=True, bal=True, neckSpring=True, tailSpring=True, ground=True, dt=0.05, src=None):
    f = src or json.load(open(A + name + '.json')); L = f['length']; loop = bool(f.get('loop'))
    at = sampler(f); n = int(round(L / dt))
    lim = None
    if ground:
        lows = [audit.parts(x['bones'], x.get('lift', 0)) for x in f['frames']]
        lim = {k: min(l[k] for l in lows) - 0.3 for k in lows[0]}
        if min(lim.values()) > 4: lim = None                    # all off the ground (flying): nothing to keep above
    base = at(0)[0]
    cycles = 2 if loop else 1
    frames = []
    for c in range(cycles):
        for k in range(n + (0 if loop else 1)):
            b, l = at(k * dt); b = {m: list(v) for m, v in b.items()}
            if bal: balance(b, base)
            frames.append([b, l])
    ch = []
    if tailSpring: ch.append((TAIL, 10.0, 0.6))
    if neckSpring: ch.append((NECK, 16.0, 0.7))
    ch.append((FING, 18.0, 0.55))
    raw = [{x: list(fr[0].get(x, [0, 0, 0])) for x in FING} for fr in frames]
    if springsOn: springs(frames, ch, dt)
    if loop: frames = frames[n:]; raw = raw[n:]                   # the second time round: the springs have wrapped
    if lim:
        for fr, rw in zip(frames, raw):
            if lim['wing'] - audit.parts(fr[0], fr[1])['wing'] > 0.05: fr[0].update(copy.deepcopy(rw))   # a wing on the ground: its fingers stay as they were
            for it in range(10):
                p = audit.parts(fr[0], fr[1]); moved = False
                d = lim['tail'] - p['tail']
                if d > 0.05:
                    keep = {x: list(fr[0].get(x, [0, 0, 0])) for x in TAIL}
                    for x, w in zip(TAIL, (0.4, 0.5, 0.6, 0.7, 0.8, 0.8)): add(fr[0], x, [min(5.0, 2.0 * d) * w, 0, 0])
                    if lim['tail'] - audit.parts(fr[0], fr[1])['tail'] > d - 0.1: fr[0].update(keep)
                    else: moved = True
                d = lim['neck/head'] - p['neck/head']
                if d > 0.05: add(fr[0], 'Neck1', [-min(5.0, 1.5 * d), 0, 0]); moved = True
                if not moved: break
    if not loop:                                                  # starts and ends exactly as the clip does
        m = min(4, n // 4); b0, l0 = at(0); b1, l1 = at(L)
        for j in range(m + 1):
            w = ss(j / m); frames[j] = list(mixpose((b0, l0), tuple(frames[j]), w)); frames[n - j] = list(mixpose((b1, l1), tuple(frames[n - j]), w))
    else: frames.append(copy.deepcopy(frames[0]))
    out = [{'time': round(i * dt, 3), 'bones': {k: [round(x, 2) for x in v] for k, v in b.items() if any(abs(x) > 0.01 for x in v)}, 'lift': round(l, 2)} for i, (b, l) in enumerate(frames)]
    f['frames'] = out
    f['note'] = f.get('note', '') + ' | Revisada (vida): quadros a cada 0,05 s; a cauda e o quadril equilibram o pescoco (contrapeso), cauda, pescoco e dedos das asas acompanham com atraso e balanco; nada entra no chao mais do que antes.'
    json.dump(f, open(OUT + name + '.json', 'w'), indent=1)
    return f

STRIKES = {'mordida': dict(neckSpring=False), 'abocanhar_sacudir': dict(neckSpring=False), 'rabada': dict(tailSpring=False),
           'cabecada': dict(neckSpring=False), 'cabecada_dir': dict(neckSpring=False)}
if __name__ == '__main__':
    for nm in sys.argv[1:]:
        src = None
        if nm == 'levantar':                       # gets up from the fallen pose as it is now revised
            src = json.load(open(A + nm + '.json')); old = json.load(open(A + 'caido.json'))['frames'][0]; new = json.load(open(OUT + 'caido.json'))['frames'][0]
            for x in src['frames']:
                if x['bones'] == old['bones']: x['bones'] = copy.deepcopy(new['bones']); x['lift'] = new['lift']
        run(nm, src=src, **STRIKES.get(nm, {}))
        print('ok', nm)
