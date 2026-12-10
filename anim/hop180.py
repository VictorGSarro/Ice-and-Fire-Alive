# the 180 degree standing turn as a hop: crouch, spring up turning in the air, land on all fours, settle
import json, numpy as np
from scipy.interpolate import PchipInterpolator
from scipy.ndimage import gaussian_filter1d
from scipy.spatial.transform import Rotation as Rot
from scipy.optimize import least_squares

model = json.load(open('/home/claude/priv/editor/model.json'))
C = {c['n']: c for c in model['cubes']}
rest = {n: c['rot'] for n, c in C.items()}
STEP = 0.05
NECK = ['Neck1', 'Neck2', 'Neck3', 'Head']
ANGLE = 180
T_AIR = (0.42, 1.02)                  # feet off the ground
LENGTH = 1.75

def R(e): return Rot.from_euler('ZYX', [e[2], e[1], e[0]], degrees=True)
def euler_zyx(rot, prev):
    z, y, x = rot.as_euler('ZYX', degrees=True)
    best = None
    for c in [(x, y, z), (x + 180, 180 - y, z + 180)]:
        c = [((v - p + 180) % 360) - 180 + p for v, p in zip(c, prev)]
        dist = sum((v - p) ** 2 for v, p in zip(c, prev))
        if best is None or dist < best[0]: best = (dist, c)
    return best[1]

def keyed(keys, t, sigma):
    kt, kv = zip(*keys)
    v = PchipInterpolator(kt, kv)(np.clip(t, kt[0], kt[-1]))
    return gaussian_filter1d(v, sigma / STEP, mode='nearest') if sigma else v

t = np.arange(0, LENGTH + 1e-9, STEP)
# heading: winds up a little crouching, swings round in the air, settles after landing (a touch past, then back)
yaw = keyed([(0, 0), (0.15, -4), (0.38, -20), (0.45, -28), (0.72, -100), (0.98, -165), (1.12, -178), (1.3, -182.5), (1.55, -180), (LENGTH, -180)], t, 0.04)
yaw[0] = 0; yaw[-1] = -ANGLE
# height of the body (model units, + = up): crouch, spring, flight, landing squash, small rebound
lift = keyed([(0, 0), (0.12, -0.4), (0.34, -1.8), (0.42, 0.2), (0.72, 4.5), (1.02, 0.0), (1.12, -2.2), (1.3, 0.3), (1.5, -0.1), (1.65, 0), (LENGTH, 0)], t, 0.03)
lift[0] = lift[-1] = 0
# pitch (deg, + = nose down): loads the front, chest up on the spring, nose down to land front first, settles
pitch = keyed([(0, 0), (0.3, 3), (0.42, -8), (0.72, -1), (0.98, 6), (1.12, 3.5), (1.4, -0.5), (1.6, 0), (LENGTH, 0)], t, 0.04)
# roll (deg): banks into the turn in the air (sign as in the hand-made turn)
src = json.load(open('giro_original.json'))
r0 = R(rest['BodyUpper'])
rolls = []
for f in src['frames']:
    d = f['bones'].get('BodyUpper', [0, 0, 0])
    rolls.append((R([rest['BodyUpper'][i] + d[i] for i in range(3)]) * r0.inv()).as_euler('YXZ', degrees=True)[2])
bank = np.sign(np.mean(rolls)) or 1.0
roll = keyed([(0, 0), (0.42, 2 * bank), (0.72, 9 * bank), (1.02, 4 * bank), (1.3, -1 * bank), (1.55, 0), (LENGTH, 0)], t, 0.04)
pitch[0] = roll[0] = pitch[-1] = roll[-1] = 0

# neck: the head looks round first and leads; it lags behind the jumps (dips on the spring and on landing, floats in the air)
look = -ANGLE * (1 - np.exp(-t / 0.18)) + (-ANGLE * 0.05) * np.sin(np.clip(t / 0.9, 0, 1) * np.pi)
rel = np.clip(look - yaw, -100, 100)
fade = np.clip((LENGTH - t) / 0.45, 0, 1) ** 2
rel = gaussian_filter1d(rel * fade, 0.05 / STEP, mode='nearest')
acc = np.gradient(np.gradient(gaussian_filter1d(lift, 0.05 / STEP, mode='nearest'), STEP), STEP)
lagN = int(0.06 / STEP)
acc = np.concatenate([np.zeros(lagN), acc[:-lagN]])
nod = 14 * acc / np.max(np.abs(acc))                  # deg over the whole neck, + = head down
nod -= pitch * 0.6                                    # and takes back most of the body's pitch
nod = gaussian_filter1d(nod, 0.04 / STEP, mode='nearest')
wy, wx, lagT = [0.12, 0.24, 0.32, 0.32], [0.15, 0.25, 0.3, 0.3], [0.12, 0.08, 0.04, 0.0]
neck = {}
for i, n in enumerate(NECK):
    lag = int(lagT[i] / STEP)
    ry = np.concatenate([np.zeros(lag), rel[:len(rel) - lag]]) * wy[i]
    rx = np.concatenate([np.zeros(lag), nod[:len(nod) - lag]]) * wx[i]
    rz = (-0.25 * roll if n == 'Head' else np.zeros_like(t))
    neck[n] = np.stack([rx, ry, rz], 1)

# ---- game clip
k0, k1 = T_AIR
game = {'format': 'iafvivo-turn-1', 'name': 'giro_180', 'step': STEP, 'length': round(float(t[-1]), 3), 'angle': -ANGLE,
        'air': [k0, k1],
        'yaw': [round(float(v), 2) for v in yaw], 'pitch': [round(float(v), 2) for v in pitch], 'roll': [round(float(v), 2) for v in roll],
        'lift': [round(float(v), 3) for v in lift],
        'bones': {n: [[round(float(x), 2) for x in row] for row in neck[n]] for n in NECK}}
json.dump(game, open('giro_180.json', 'w'), separators=(',', ':'))

# ---- editor file: the limbs posed too (on the ground the feet stay down while the body crouches; in the air they tuck)
def local(n, d, lift_=0):
    c = C[n]
    p = np.array(c['pos'], float)
    if n == 'BodyUpper': p[1] -= lift_
    M = np.eye(4); M[:3, :3] = R([c['rot'][i] + d[i] for i in range(3)]).as_matrix(); M[:3, 3] = p
    return M
def chain_world(names, deltas, lift_):
    M = np.eye(4)
    for n in names: M = M @ local(n, deltas.get(n, [0, 0, 0]), lift_)
    return M
FOOT = np.array([0, 6.5, 1.0, 1])
LIMBS = {
    'R': (['BodyUpper', 'BodyLower', 'ThighR', 'LegR'], FOOT, 3.0),
    'L': (['BodyUpper', 'BodyLower', 'ThighL', 'LegL'], FOOT, 3.0),
    'wR': (['BodyUpper', 'armR1', 'armR2'], np.array(C['ClawR']['pos'] + [1]), 2.5),
    'wL': (['BodyUpper', 'armL1', 'armL2'], np.array(C['ClawL']['pos'] + [1]), 2.5),
}
pivot = np.array(C['BodyUpper']['pos'], float)
# the body pitches about the hips in the game (the chest pivot is moved down by -z*sin(pitch)); same here
liftE = lift - (-C['BodyUpper']['pos'][2]) * np.sin(np.radians(pitch))
frames = []; prev = [0, 0, 0]; sol = {k: np.zeros(6) for k in LIMBS}
for k, tt in enumerate(t):
    D = Rot.from_euler('YXZ', [yaw[k], pitch[k], roll[k]], degrees=True)
    e = euler_zyx(D * r0, [prev[0] + rest['BodyUpper'][0], prev[1], prev[2]])
    bu = [e[0] - rest['BodyUpper'][0], e[1], e[2]]; prev = bu
    bones = {'BodyUpper': [round(v, 2) for v in bu]}
    air = k0 <= tt <= k1
    kk = (tt - k0) / (k1 - k0) if air else 0
    for key, (names, end, tuck) in LIMBS.items():
        F0 = (chain_world(names, {}, 0) @ end)[:3]
        # where the limb is: held where it stood while crouching (the body winds up over it), carried round ahead of
        # the body in the air (wing-hands first) and set down at the new heading
        ki = 0.0 if tt < k0 else 1.0 if tt > k1 else np.clip(kk / (0.8 if key.startswith('w') else 1.0), 0, 1)
        ei = ki * ki * (3 - 2 * ki)
        Dy = Rot.from_euler('Y', -ANGLE * ei, degrees=True)
        tgt = pivot + Dy.apply(F0 - pivot)
        up = (max(0.0, lift[k]) + tuck * np.sin(np.pi * kk)) if air else 0.0
        tgt[1] = F0[1] - up
        j1, j2 = names[-2], names[-1]
        def res(x):
            dd = {'BodyUpper': bu, j1: list(x[:3]), j2: list(x[3:])}
            p = (chain_world(names, dd, liftE[k]) @ end)[:3]
            knee = [max(0.0, x[3] - 6.0) * 0.5] if key in ('R', 'L') else [0.0]      # the knee never bends the wrong way
            return np.concatenate([(p - tgt) * 4, (x - sol[key]) * np.array([0.05, 0.2, 0.2, 0.05, 0.2, 0.2]), x * (0.01 + 0.3 * np.clip((tt - 1.15) / 0.5, 0, 1)), knee])
        r = least_squares(res, sol[key])
        sol[key] = r.x
        bones[j1] = [round(float(v), 2) for v in r.x[:3]]
        bones[j2] = [round(float(v), 2) for v in r.x[3:]]
    for n in NECK: bones[n] = [round(float(v), 2) for v in neck[n][k]]
    frames.append({'time': round(float(tt), 3), 'bones': bones, 'lift': round(float(liftE[k]), 3)})
ed = {'format': 'iafvivo-anim-1', 'name': 'giro_180', 'loop': False,
      'note': 'graus, mudanca sobre a pose de descanso (eixos do Tabula); lift em unidades do modelo, + = sobe',
      'frames': frames, 'length': round(float(t[-1]) + STEP, 3)}
json.dump(ed, open('giro_180_editor.json', 'w'), indent=1)
print('frames', len(t), 'bank', bank, 'lift max', lift.max().round(2), 'min', lift.min().round(2))
for x in [0, 0.3, 0.42, 0.72, 1.02, 1.12, 1.4, 1.75]:
    i = int(round(x / STEP)); print(x, 'yaw', round(yaw[i], 1), 'lift', round(lift[i], 2), 'pitch', round(pitch[i], 1), 'nodsum', round(sum(neck[n][i, 0] for n in NECK), 1), 'legR', frames[i]['bones']['LegR'], 'armR2', frames[i]['bones']['armR2'])
