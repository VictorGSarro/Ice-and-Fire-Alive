#!/usr/bin/env python3
"""
Animações provisórias do Ciclope e do jogador (escalada), no formato do editor (iafvivo-anim-1).
São só para o sistema funcionar: o Victor refaz no animador e elas são substituídas pelos arquivos dele.
Graus = mudança sobre a pose de descanso, nos eixos do modelo (os mesmos do editor):
  x negativo levanta braço/perna para a frente; x positivo no tronco inclina para a frente; cabeça x negativo olha para cima;
  queixo x positivo abre a boca; braço direito z positivo abre para o lado (o esquerdo é z negativo).
lift = o corpo inteiro sobe (unidades do modelo, negativo desce).
Uso: python3 provisorias_chefes.py pasta_anims
"""
import json, os, sys

def clip(name, length, frames, loop=False, smooth=True, note=''):
    out = []
    for t, lift, bones in frames:
        out.append({'time': round(t, 3), 'bones': {k: [float(a) for a in v] for k, v in bones.items()}, 'lift': float(lift)})
    return name, {'format': 'iafvivo-anim-1', 'name': name, 'loop': loop, 'smooth': smooth, 'length': length,
                  'note': note or 'provisória (sistema de chefes): o Victor refaz no animador', 'frames': out}

Z = [0, 0, 0]
def B(**k): return k

C = []   # ---------------------------------------------------------------- Ciclope (ossos do modelo do Victor)
# pisão: 27 ticks (1,35 s); o pé bate no chão no tick 14 (0,70 s)
C.append(clip('ciclope_pisao', 1.35, [
    (0.0, 0, B(rightleg=Z, rightleg2=Z, UpperBody=Z, rightarm=Z, leftarm=Z, Head=Z)),
    (0.45, 1.5, B(rightleg=[-62, 0, 4], rightleg2=[55, 0, 0], UpperBody=[-10, 0, -4], rightarm=[-20, 0, 30], leftarm=[-20, 0, -30], Head=[8, 0, 0])),
    (0.62, 0.5, B(rightleg=[-30, 0, 2], rightleg2=[20, 0, 0], UpperBody=[8, 0, 0], rightarm=[-5, 0, 22], leftarm=[-5, 0, -22], Head=[12, 0, 0])),
    (0.70, -2.5, B(rightleg=[-8, 0, 0], rightleg2=[8, 0, 0], UpperBody=[18, 0, 3], rightarm=[10, 0, 14], leftarm=[10, 0, -14], Head=[16, 0, 0])),
    (0.85, -1.5, B(rightleg=[-6, 0, 0], rightleg2=[6, 0, 0], UpperBody=[14, 0, 2], rightarm=[6, 0, 12], leftarm=[6, 0, -12], Head=[10, 0, 0])),
    (1.35, 0, B(rightleg=Z, rightleg2=Z, UpperBody=Z, rightarm=Z, leftarm=Z, Head=Z)),
]))
# chute: 20 ticks (1,0 s); acerta no tick 12 (0,60 s)
C.append(clip('ciclope_chute', 1.0, [
    (0.0, 0, B(rightleg=Z, rightleg2=Z, UpperBody=Z, rightarm=Z, leftarm=Z, leftleg=Z)),
    (0.38, 0, B(rightleg=[32, 0, 0], rightleg2=[45, 0, 0], UpperBody=[10, 0, 0], rightarm=[-30, 0, 10], leftarm=[25, 0, -10], leftleg=[-6, 0, 0])),
    (0.55, 1.0, B(rightleg=[-70, 0, 0], rightleg2=[10, 0, 0], UpperBody=[-14, 0, 0], rightarm=[25, 0, 18], leftarm=[-35, 0, -18], leftleg=[6, 0, 0])),
    (0.62, 1.0, B(rightleg=[-82, 0, 0], rightleg2=[0, 0, 0], UpperBody=[-18, 0, 0], rightarm=[30, 0, 20], leftarm=[-40, 0, -20], leftleg=[8, 0, 0])),
    (1.0, 0, B(rightleg=Z, rightleg2=Z, UpperBody=Z, rightarm=Z, leftarm=Z, leftleg=Z)),
]))
# rugido: 30 ticks (1,5 s)
C.append(clip('ciclope_rugido', 1.5, [
    (0.0, 0, B(UpperBody=Z, Head=Z, Jaw=Z, rightarm=Z, leftarm=Z, rightarm2=Z, leftarm2=Z)),
    (0.3, 0.5, B(UpperBody=[-16, 0, 0], Head=[-28, 0, 0], Jaw=[38, 0, 0], rightarm=[-15, 0, 45], leftarm=[-15, 0, -45], rightarm2=[-35, 0, 0], leftarm2=[-35, 0, 0])),
    (0.6, 0.5, B(UpperBody=[-14, 4, 0], Head=[-24, 6, 3], Jaw=[42, 0, 0], rightarm=[-18, 0, 48], leftarm=[-18, 0, -48], rightarm2=[-40, 0, 0], leftarm2=[-40, 0, 0])),
    (0.9, 0.5, B(UpperBody=[-14, -4, 0], Head=[-24, -6, -3], Jaw=[42, 0, 0], rightarm=[-18, 0, 48], leftarm=[-18, 0, -48], rightarm2=[-40, 0, 0], leftarm2=[-40, 0, 0])),
    (1.5, 0, B(UpperBody=Z, Head=Z, Jaw=Z, rightarm=Z, leftarm=Z, rightarm2=Z, leftarm2=Z)),
]))
# agarrar (próprio do IaF Vivo): 3,4 s. Estica a mão (a mão segue o alvo de 0,68 s a 1,43 s, no jogo), fecha,
# levanta até a boca, morde em 2,5 s e joga longe em ~3,0 s.
REACH = B(rightarm=[-70, 0, -6], rightarm2=[-8, 0, 0], UpperBody=[26, 0, 0], Head=[16, 0, 0], Jaw=[6, 0, 0], leftarm=[10, 0, -14], rightleg=[-10, 0, 0], leftleg=[8, 0, 0])
C.append(clip('ciclope_agarrar', 3.4, [
    (0.0, 0, B(rightarm=Z, rightarm2=Z, UpperBody=Z, Head=Z, Jaw=Z, leftarm=Z, rightleg=Z, leftleg=Z)),
    (0.68, -1.5, REACH),
    (1.43, -1.5, {**REACH, 'rightarm2': [-14, 0, 0]}),
    (1.9, 0, B(rightarm=[-125, 0, -22], rightarm2=[-80, 0, 0], UpperBody=[-4, 0, 0], Head=[-8, 0, 0], Jaw=[8, 0, 0], leftarm=[-10, 0, -20], rightleg=Z, leftleg=Z)),
    (2.3, 0, B(rightarm=[-135, 0, -25], rightarm2=[-88, 0, 0], UpperBody=[-8, 0, 0], Head=[-14, 0, 0], Jaw=[48, 0, 0], leftarm=[-10, 0, -20], rightleg=Z, leftleg=Z)),
    (2.5, -0.5, B(rightarm=[-135, 0, -25], rightarm2=[-92, 0, 0], UpperBody=[6, 0, 0], Head=[6, 0, 0], Jaw=[0, 0, 0], leftarm=[-10, 0, -20], rightleg=Z, leftleg=Z)),
    (2.8, 0, B(rightarm=[-150, 0, -10], rightarm2=[-60, 0, 0], UpperBody=[-12, -10, 0], Head=[-6, 0, 0], Jaw=[10, 0, 0], leftarm=[0, 0, -15], rightleg=Z, leftleg=Z)),
    (3.0, -1, B(rightarm=[-60, 0, 30], rightarm2=[-5, 0, 0], UpperBody=[20, 18, 0], Head=[10, 0, 0], Jaw=[0, 0, 0], leftarm=[15, 0, -15], rightleg=[-8, 0, 0], leftleg=[6, 0, 0])),
    (3.4, 0, B(rightarm=Z, rightarm2=Z, UpperBody=Z, Head=Z, Jaw=Z, leftarm=Z, rightleg=Z, leftleg=Z)),
]))
# soco (próprio do IaF Vivo): 1,6 s, lento e pesado. Puxa o braço para trás girando o tronco (dá tempo de esquivar),
# solta com o peso do corpo; acerta de 0,67 s a 0,96 s.
C.append(clip('ciclope_soco', 1.6, [
    (0.0, 0, B(rightarm=Z, rightarm2=Z, leftarm=Z, leftarm2=Z, UpperBody=Z, Head=Z, rightleg=Z, leftleg=Z, Jaw=Z)),
    (0.55, 0.5, B(rightarm=[40, 0, 28], rightarm2=[-75, 0, 0], leftarm=[-35, 0, -18], leftarm2=[-30, 0, 0], UpperBody=[-8, 28, -4], Head=[4, -22, 0],
                  rightleg=[8, 0, 0], leftleg=[-14, 0, 0], Jaw=[10, 0, 0])),
    (0.66, 0.5, B(rightarm=[44, 0, 30], rightarm2=[-80, 0, 0], leftarm=[-38, 0, -18], leftarm2=[-30, 0, 0], UpperBody=[-10, 30, -4], Head=[4, -24, 0],
                  rightleg=[8, 0, 0], leftleg=[-14, 0, 0], Jaw=[14, 0, 0])),
    (0.8, -1.5, B(rightarm=[-88, 0, -4], rightarm2=[-4, 0, 0], leftarm=[25, 0, -20], leftarm2=[-20, 0, 0], UpperBody=[18, -22, 3], Head=[8, 18, 0],
                  rightleg=[-10, 0, 0], leftleg=[12, 0, 0], Jaw=[30, 0, 0])),
    (0.96, -1.8, B(rightarm=[-84, 0, -2], rightarm2=[-8, 0, 0], leftarm=[22, 0, -20], leftarm2=[-20, 0, 0], UpperBody=[20, -24, 3], Head=[10, 20, 0],
                   rightleg=[-10, 0, 0], leftleg=[12, 0, 0], Jaw=[20, 0, 0])),
    (1.6, 0, B(rightarm=Z, rightarm2=Z, leftarm=Z, leftarm2=Z, UpperBody=Z, Head=Z, rightleg=Z, leftleg=Z, Jaw=Z)),
]))
# cambaleando com o joelho cedido (loop): mancando no lugar, o joelho direito dobrado, os braços abertos para não cair
C.append(clip('ciclope_cambaleando', 2.0, [
    (0.0, -2.5, B(rightleg=[-10, 0, 6], rightleg2=[38, 0, 0], leftleg=[6, 0, -4], leftleg2=[8, 0, 0], UpperBody=[14, 8, 10], Head=[10, -6, -6],
                  rightarm=[-20, 0, 38], leftarm=[-10, 0, -30], rightarm2=[-25, 0, 0], leftarm2=[-20, 0, 0], Jaw=[20, 0, 0])),
    (0.6, -3.5, B(rightleg=[-14, 0, 8], rightleg2=[48, 0, 0], leftleg=[10, 0, -4], leftleg2=[14, 0, 0], UpperBody=[20, -6, 16], Head=[14, 6, -10],
                  rightarm=[-30, 0, 50], leftarm=[-18, 0, -38], rightarm2=[-30, 0, 0], leftarm2=[-25, 0, 0], Jaw=[28, 0, 0])),
    (1.2, -2, B(rightleg=[-6, 0, 4], rightleg2=[32, 0, 0], leftleg=[2, 0, -2], leftleg2=[6, 0, 0], UpperBody=[10, 10, 4], Head=[6, -8, 0],
                rightarm=[-12, 0, 30], leftarm=[-6, 0, -24], rightarm2=[-20, 0, 0], leftarm2=[-15, 0, 0], Jaw=[16, 0, 0])),
    (2.0, -2.5, B(rightleg=[-10, 0, 6], rightleg2=[38, 0, 0], leftleg=[6, 0, -4], leftleg2=[8, 0, 0], UpperBody=[14, 8, 10], Head=[10, -6, -6],
                  rightarm=[-20, 0, 38], leftarm=[-10, 0, -30], rightarm2=[-25, 0, 0], leftarm2=[-20, 0, 0], Jaw=[20, 0, 0])),
], loop=True))
# cambaleia (golpe forte): 1,2 s
C.append(clip('ciclope_cambalear', 1.2, [
    (0.0, 0, B(UpperBody=Z, Head=Z, rightarm=Z, leftarm=Z, rightleg=Z, leftleg=Z)),
    (0.15, -1, B(UpperBody=[-22, 12, 8], Head=[-20, -10, 6], rightarm=[-30, 0, 40], leftarm=[20, 0, -25], rightleg=[-14, 0, 0], leftleg=[10, 0, 0])),
    (0.5, -2, B(UpperBody=[-12, -8, -6], Head=[-8, 8, -4], rightarm=[10, 0, 30], leftarm=[-25, 0, -40], rightleg=[6, 0, 0], leftleg=[-12, 0, 0])),
    (0.85, -1, B(UpperBody=[6, 3, 2], Head=[8, 0, 0], rightarm=[0, 0, 12], leftarm=[0, 0, -12], rightleg=[-4, 0, 0], leftleg=[2, 0, 0])),
    (1.2, 0, B(UpperBody=Z, Head=Z, rightarm=Z, leftarm=Z, rightleg=Z, leftleg=Z)),
]))
SEAT = B(rightleg=[-82, 14, 6], leftleg=[-82, -14, -6], rightleg2=[0, 0, 0], leftleg2=[0, 0, 0], UpperBody=[-6, 0, 0], Head=[22, 0, 0],
         rightarm=[18, 0, 26], leftarm=[18, 0, -26], rightarm2=[-15, 0, 0], leftarm2=[-15, 0, 0], Jaw=[12, 0, 0])
# cai sentado no chão (o atordoamento encheu): 1,4 s
C.append(clip('ciclope_cair', 1.4, [
    (0.0, 0, B(rightleg=Z, leftleg=Z, rightleg2=Z, leftleg2=Z, UpperBody=Z, Head=Z, rightarm=Z, leftarm=Z, rightarm2=Z, leftarm2=Z, Jaw=Z)),
    (0.35, -2, B(rightleg=[-10, 0, 0], leftleg=[-20, 0, 0], rightleg2=[50, 0, 0], leftleg2=[55, 0, 0], UpperBody=[-25, 0, 6], Head=[-25, 0, 0],
                 rightarm=[-40, 0, 50], leftarm=[-40, 0, -50], rightarm2=[-20, 0, 0], leftarm2=[-20, 0, 0], Jaw=[30, 0, 0])),
    (0.75, -19, B(rightleg=[-88, 14, 6], leftleg=[-88, -14, -6], rightleg2=[6, 0, 0], leftleg2=[6, 0, 0], UpperBody=[-22, 0, 0], Head=[-10, 0, 0],
                  rightarm=[-10, 0, 40], leftarm=[-10, 0, -40], rightarm2=[-10, 0, 0], leftarm2=[-10, 0, 0], Jaw=[25, 0, 0])),
    (0.9, -17.5, B(rightleg=[-84, 14, 6], leftleg=[-84, -14, -6], rightleg2=[0, 0, 0], leftleg2=[0, 0, 0], UpperBody=[4, 0, 0], Head=[30, 0, 0],
                   rightarm=[20, 0, 28], leftarm=[20, 0, -28], rightarm2=[-15, 0, 0], leftarm2=[-15, 0, 0], Jaw=[8, 0, 0])),
    (1.4, -18.5, SEAT),
]))
C.append(clip('ciclope_caido', 2.4, [
    (0.0, -18.5, SEAT),
    (1.2, -18.0, {**SEAT, 'UpperBody': [-2, 0, 0], 'Head': [16, 6, 0], 'Jaw': [18, 0, 0]}),
    (2.4, -18.5, SEAT),
], loop=True))
# levanta: 1,6 s (apoia as mãos, empurra, fica de pé)
C.append(clip('ciclope_levantar', 1.6, [
    (0.0, -18.5, SEAT),
    (0.5, -16, B(rightleg=[-95, 10, 4], leftleg=[-60, -10, -4], rightleg2=[60, 0, 0], leftleg2=[90, 0, 0], UpperBody=[30, 0, 0], Head=[0, 0, 0],
                 rightarm=[30, 0, 15], leftarm=[30, 0, -15], rightarm2=[0, 0, 0], leftarm2=[0, 0, 0], Jaw=[5, 0, 0])),
    (1.0, -7, B(rightleg=[-50, 0, 0], leftleg=[-30, 0, 0], rightleg2=[70, 0, 0], leftleg2=[60, 0, 0], UpperBody=[28, 0, 0], Head=[-5, 0, 0],
                rightarm=[10, 0, 12], leftarm=[10, 0, -12], rightarm2=[-10, 0, 0], leftarm2=[-10, 0, 0], Jaw=[0, 0, 0])),
    (1.6, 0, B(rightleg=Z, leftleg=Z, rightleg2=Z, leftleg2=Z, UpperBody=Z, Head=Z, rightarm=Z, leftarm=Z, rightarm2=Z, leftarm2=Z, Jaw=Z)),
]))
# se sacode para derrubar quem escala: em loop enquanto dura
C.append(clip('ciclope_sacudir', 0.6, [
    (0.0, 0, B(UpperBody=[4, -16, -14], Head=[0, 14, 8], rightarm=[-30, 0, 55], leftarm=[20, 0, -30], rightleg=[-4, 0, 0], leftleg=[4, 0, 0])),
    (0.3, 0.8, B(UpperBody=[4, 16, 14], Head=[0, -14, -8], rightarm=[20, 0, 30], leftarm=[-30, 0, -55], rightleg=[4, 0, 0], leftleg=[-4, 0, 0])),
    (0.6, 0, B(UpperBody=[4, -16, -14], Head=[0, 14, 8], rightarm=[-30, 0, 55], leftarm=[20, 0, -30], rightleg=[-4, 0, 0], leftleg=[4, 0, 0])),
], loop=True))

P = []   # ---------------------------------------------------------------- jogador (ossos: head, body, right_arm, left_arm, right_leg, left_leg, root)
HANG = B(right_arm=[-165, 0, 12], left_arm=[-165, 0, -12], right_leg=[-22, 0, 4], left_leg=[8, 0, -4])
P.append(clip('jogador_escalar', 1.6, [
    (0.0, 0, HANG),
    (0.8, 0, B(right_arm=[-160, 0, 14], left_arm=[-168, 0, -10], right_leg=[-18, 0, 4], left_leg=[4, 0, -4])),
    (1.6, 0, HANG),
], loop=True))
P.append(clip('jogador_escalar_mover', 0.7, [
    (0.0, 0, B(right_arm=[-175, 0, 10], left_arm=[-125, 0, -16], right_leg=[-6, 0, 4], left_leg=[-40, 0, -4])),
    (0.35, 0, B(right_arm=[-125, 0, 16], left_arm=[-175, 0, -10], right_leg=[-40, 0, 4], left_leg=[-6, 0, -4])),
    (0.7, 0, B(right_arm=[-175, 0, 10], left_arm=[-125, 0, -16], right_leg=[-6, 0, 4], left_leg=[-40, 0, -4])),
], loop=True))
HUG = B(right_arm=[-105, -25, 0], left_arm=[-105, 25, 0], right_leg=[-55, 0, 10], left_leg=[-50, 0, -10], root=[14, 0, 0])
P.append(clip('jogador_segurar', 0.3, [
    (0.0, 0, HUG),
    (0.15, 0, {**HUG, 'right_arm': [-108, -27, 2], 'left_arm': [-102, 23, -2], 'root': [15, 0, 1]}),
    (0.3, 0, HUG),
], loop=True))
# o golpe escalando: arma lá atrás e desce com tudo (rápido, com impacto), a outra mão segue agarrada
P.append(clip('jogador_golpe', 0.42, [
    (0.0, 0, B(right_arm=[-165, 0, 12], left_arm=[-165, 0, -12], root=[0, 0, 0])),
    (0.1, 0, B(right_arm=[-205, -10, 30], left_arm=[-168, 0, -12], root=[-10, 8, 0])),
    (0.16, 0, B(right_arm=[-40, 20, -10], left_arm=[-160, 0, -12], root=[16, -8, 0])),
    (0.24, 0, B(right_arm=[-50, 18, -8], left_arm=[-160, 0, -12], root=[12, -6, 0])),
    (0.42, 0, B(right_arm=[-165, 0, 12], left_arm=[-165, 0, -12], root=[0, 0, 0])),
], smooth=False))
P.append(clip('jogador_cair', 0.5, [
    (0.0, 0, B(right_arm=[-150, 0, 40], left_arm=[-120, 0, -50], right_leg=[-30, 0, 10], left_leg=[15, 0, -10])),
    (0.25, 0, B(right_arm=[-120, 0, 50], left_arm=[-150, 0, -40], right_leg=[15, 0, 10], left_leg=[-30, 0, -10])),
    (0.5, 0, B(right_arm=[-150, 0, 40], left_arm=[-120, 0, -50], right_leg=[-30, 0, 10], left_leg=[15, 0, -10])),
], loop=True))
TUCK = B(right_arm=[-70, 0, 10], left_arm=[-70, 0, -10], right_leg=[-100, 0, 0], left_leg=[-100, 0, 0], head=[30, 0, 0])
P.append(clip('jogador_rolar', 0.7, [
    (0.0, 0, {**TUCK, 'root': [0, 0, 0], 'head': [0, 0, 0]}),
    (0.12, -4, {**TUCK, 'root': [70, 0, 0]}),
    (0.3, 2, {**TUCK, 'root': [180, 0, 0]}),
    (0.48, -4, {**TUCK, 'root': [290, 0, 0]}),
    (0.7, 0, B(right_arm=Z, left_arm=Z, right_leg=Z, left_leg=Z, head=Z, root=[360, 0, 0])),
], smooth=False))
P.append(clip('jogador_pular', 0.45, [
    (0.0, 0, B(right_arm=[-165, 0, 12], left_arm=[-165, 0, -12], right_leg=Z, left_leg=Z, root=Z)),
    (0.15, 0, B(right_arm=[-150, 0, 40], left_arm=[-150, 0, -40], right_leg=[-60, 0, 0], left_leg=[-60, 0, 0], root=[-25, 0, 0])),
    (0.45, 0, B(right_arm=[-130, 0, 50], left_arm=[-130, 0, -50], right_leg=[-20, 0, 0], left_leg=[-10, 0, 0], root=Z)),
]))

if __name__ == '__main__':
    d = sys.argv[1]
    for name, data in C + P:
        json.dump(data, open(os.path.join(d, name + '.json'), 'w', encoding='utf-8'), indent=1, ensure_ascii=False)
    print(len(C), 'do ciclope,', len(P), 'do jogador')
