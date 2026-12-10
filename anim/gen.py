import json, numpy as np
from scipy.interpolate import PchipInterpolator
from scipy.ndimage import gaussian_filter1d
from scipy.spatial.transform import Rotation as Rot

src = json.load(open('giro_original.json'))
model = json.load(open('/home/claude/priv/editor/model.json'))
rest = {c['n']: c['rot'] for c in model['cubes']}
STEP = 0.05
LEAD = 0.25                      # the head starts turning before the body
NECK = ['Neck1', 'Neck2', 'Neck3', 'Head']
ARMS = ['armL1', 'armL2', 'armR1', 'armR2']

def R(e): return Rot.from_euler('ZYX', [e[2], e[1], e[0]], degrees=True)
def euler_zyx(rot, prev):
    """ZYX euler (x,y,z deg) of rot; of the two solutions, the one nearest prev"""
    z, y, x = rot.as_euler('ZYX', degrees=True)
    cands = [(x, y, z), (x + 180, 180 - y, z + 180)]
    best = None
    for c in cands:
        c = [((v - p + 180) % 360) - 180 + p for v, p in zip(c, prev)]
        dist = sum((v - p) ** 2 for v, p in zip(c, prev))
        if best is None or dist < best[0]: best = (dist, c)
    return best[1]

keys = src['frames']
kt = np.array([f['time'] for f in keys]) + LEAD
kt = np.concatenate([[0.0], kt])
def key_delta(n):
    out = [[0, 0, 0]]
    for f in keys: out.append(f['bones'].get(n, [0, 0, 0]))
    return np.array(out, float)

# body: the turn (yaw) and a small lean, read cleanly from the rotation (no euler flips near 90 degrees)
r0 = R(rest['BodyUpper'])
body = [[0, 0, 0]]
for f in keys:
    d = f['bones'].get('BodyUpper', [0, 0, 0])
    D = R([rest['BodyUpper'][i] + d[i] for i in range(3)]) * r0.inv()
    yaw, pitch, roll = D.as_euler('YXZ', degrees=True)
    body.append([yaw, pitch, roll])
body = np.array(body)

def curve(t_keys, v_keys, t, sigma):
    v = PchipInterpolator(t_keys, v_keys)(np.clip(t, t_keys[0], t_keys[-1]))
    if sigma > 0: v = gaussian_filter1d(v, sigma / STEP, mode='nearest')
    return v

def build(angle, tscale, name):
    length = LEAD + (kt[-1] - LEAD) * tscale
    tk = np.concatenate([[0.0], LEAD + (kt[1:] - LEAD) * tscale])
    t = np.arange(0, length + 1e-9, STEP)
    s = angle / 90.0
    yaw = curve(tk, body[:, 0] * s, t, 0.06); yaw[0] = 0
    yaw = yaw * (-angle / yaw[-1])                         # ends exactly on the turn
    pitch = curve(tk, body[:, 1] * min(1.3, s), t, 0.1)
    roll = curve(tk, body[:, 2] * min(1.3, s), t, 0.1)
    # neck: the head looks round to where the body is going first, then the neck unwinds as the body catches up
    look = -angle * (1 - np.exp(-np.maximum(0, t) / (0.22 * tscale)))
    look = look + (-angle * 0.06) * np.sin(np.clip(t / (0.9 * tscale), 0, 1) * np.pi)     # a slight overshoot
    rel = np.clip(look - yaw, -110, 110)
    rel[-int(0.35 / STEP):] *= np.linspace(1, 0, int(0.35 / STEP)) ** 2               # settles straight
    rel = gaussian_filter1d(rel, 0.05 / STEP, mode='nearest')
    nk = {n: key_delta(n) for n in NECK}
    sumX = curve(tk, sum(nk[n][:, 0] for n in NECK), t, 0.15) * 0.8
    headZ = curve(tk, nk['Head'][:, 2], t, 0.15)
    wy, wx = [0.12, 0.24, 0.32, 0.32], [0.10, 0.30, 0.30, 0.30]
    lagT = [0.12, 0.08, 0.04, 0.0]                         # the base of the neck follows a beat behind the head
    neck = {}
    for i, n in enumerate(NECK):
        lag = int(lagT[i] * tscale / STEP)
        ry = np.concatenate([np.zeros(lag), rel[:len(rel) - lag]]) * wy[i]
        rx = sumX * wx[i]
        rz = headZ if n == 'Head' else np.zeros_like(t)
        rz = rz * np.where(t > length - 0.35, np.clip((length - t) / 0.35, 0, 1), 1)
        rx = rx * np.where(t > length - 0.35, np.clip((length - t) / 0.35, 0, 1), 1)
        neck[n] = np.stack([rx, ry * 1.0, rz], 1)
    if angle != 90:
        for n in NECK: neck[n][:, 1] *= 1.0
    arms = {n: np.stack([curve(tk, key_delta(n)[:, k], t, 0.08) for k in range(3)], 1) for n in ARMS}
    return t, yaw, pitch, roll, neck, arms, length

for angle, tscale in [(90, 1.0), (180, 1.35)]:
    t, yaw, pitch, roll, neck, arms, length = build(angle, tscale, 'giro')
    # game clip: body turn and lean as their own channels, neck as offsets (deg); left turn (mirrored in game)
    game = {'format': 'iafvivo-turn-1', 'name': f'giro_{angle}', 'step': STEP, 'length': round(float(t[-1]), 3), 'angle': -angle,
            'yaw': [round(float(v), 2) for v in yaw], 'pitch': [round(float(v), 2) for v in pitch], 'roll': [round(float(v), 2) for v in roll],
            'bones': {n: [[round(float(x), 2) for x in row] for row in neck[n]] for n in NECK}}
    json.dump(game, open(f'giro_{angle}.json', 'w'), separators=(',', ':'))
    # editor file: every 0.05 s a frame, body as its real rotation (turn + lean)
    frames = []; prev = [0, 0, 0]
    r0 = R(rest['BodyUpper'])
    for k, tt in enumerate(t):
        D = Rot.from_euler('YXZ', [yaw[k], pitch[k], roll[k]], degrees=True)
        e = euler_zyx(D * r0, [prev[0] + rest['BodyUpper'][0], prev[1], prev[2]])
        bu = [e[0] - rest['BodyUpper'][0], e[1], e[2]]; prev = bu
        bones = {'BodyUpper': [round(v, 2) for v in bu]}
        for n in NECK: bones[n] = [round(float(v), 2) for v in neck[n][k]]
        for n in ARMS: bones[n] = [round(float(v), 2) for v in arms[n][k]]
        frames.append({'time': round(float(tt), 3), 'bones': bones, 'lift': 0})
    ed = {'format': 'iafvivo-anim-1', 'name': f'giro_{angle}', 'loop': False,
          'note': 'graus, mudanca sobre a pose de descanso (eixos do Tabula); lift em unidades do modelo, + = sobe',
          'frames': frames, 'length': round(float(t[-1]) + STEP, 3)}
    json.dump(ed, open(f'giro_{angle}_editor.json', 'w'), indent=1)
    print(angle, 'length', round(length, 2), 'frames', len(t), 'yaw@', [round(float(yaw[int(x / STEP)]), 1) for x in [0.25, 0.6, 1.0, 1.5, 2.0] if x / STEP < len(t)],
          'neckY sum', [round(float(sum(neck[n][int(x / STEP), 1] for n in NECK)), 1) for x in [0.1, 0.3, 0.6, 1.0, 1.5, 2.0] if x / STEP < len(t)])
