# IaF Vivo (Ice and Fire Alive)

Addon para o mod **Ice and Fire** (Minecraft 1.21.1, NeoForge) que deixa os dragões mais vivos:
animações procedurais, rugidos, voo e pouso, montaria, flauta, combate, refeições etc.

- modId: `iafvivo`
- Minecraft 1.21.1, NeoForge 21.1.268, Java 21
- Depende de Ice and Fire 2.1.13-beta.17 e Rampart 1.1.0

## Onde está cada coisa

| Pasta | O que é |
|---|---|
| `releases/` | O jar pronto para jogar. `iafvivo-0.60.14.jar` é a versão mais nova e a que vale. |
| `mod/` | Código-fonte do IaF Vivo (projeto Gradle), na **0.60.14** (falta só a `MembraneLayer`, ver abaixo). |
| `mod/src/main/java/dev/iafvivo/` | Lógica do lado do servidor (voo, montaria, combate, rugidos, objetivos). |
| `mod/src/main/java/dev/iafvivo/client/` | Animação procedural no cliente (`Alive`, `Gait`, `Moves`, `Folded`...). |
| `mod/src/main/java/dev/iafvivo/mixin/` | Mixins nas classes do Ice and Fire (lista em `iafvivo.mixins.json`). |
| `mod/src/main/resources/assets/iafvivo/anims/` | Animações em JSON (nomes em português: `pousar`, `rugido`, `planar`...). |
| `mod/src/main/resources/assets/iafvivo/sounds/` | Sons de rugido por idade (`_child`, `_teen`, adulto). |
| `jar-changes-0.60.5-0.60.14/` | As classes do jar 0.60.14 que as versões 0.60.5 a 0.60.14 criaram ou mudaram, guardadas à parte (ver o LEIA-ME de lá). |
| `mod/libs/` | Jars do Ice and Fire e Rampart para compilar (não vão para o Git, ver `mod/libs/LEIA-ME.md`). |
| `ice-and-fire-fix/` | Código que vai **dentro do jar principal do Ice and Fire** na versão "GoT" (ex.: `GotArmorSkin`, armadura pintada na pele do dragão). Não faz parte do IaF Vivo. |
| `tools/` | Scripts Python que geram o jar principal "GoT" do Ice and Fire: modelo, pele, asas, espinhos, armaduras e prévias em imagem. |
| `patcher/` | Patcher Java já compilado (sem código-fonte) que injeta classes no jar principal. Ordem e histórico das versões em `patcher/README.txt`. |
| `anim/` | Scripts Python que geram animações (ex.: `hop180.py`, giro de 180 graus com pulo). |
| `editor/` | Animador de Dragão: editor de animações em HTML. Abra `Animador de Dragao.html` no navegador. |

## Como compilar o mod

1. Coloque `iceandfire.jar` e `rampart.jar` em `mod/libs/` (ver `mod/libs/LEIA-ME.md`).
2. Na pasta `mod/`, rode `gradle build` (Gradle 8.x e Java 21). Precisa de internet para baixar o NeoForge.
3. O jar sai em `mod/build/libs/iafvivo-<versão>.jar`.

A versão fica em dois lugares: `mod/build.gradle` (`version = ...`) e `mod/src/main/resources/META-INF/neoforge.mods.toml`.

## Situação das versões (10/dez/2026)

O código em `mod/` está na **0.60.14**, a mesma versão do jar em `releases/`. As mudanças de 0.60.5 a 0.60.14
foram feitas direto no jar compilado e depois trazidas para o código, com as mesmas edições que a conversa
"Mod de dragões: comportamento e config" aplicou e compilou com Gradle:

- 0.60.5 a 0.60.12: `Alive.wingsOut` (asas abertas de propósito: voando, decolando, pousando, rugido no ar) e
  ajustes em `Folded` (só dobra com as asas recolhidas, limites 75/68, avisos no log sobre a textura de asa dobrada).
- 0.60.13: pouso montado. Classes novas `Landed` e `client/LandFix`; `Flight.travel` passa por `Landed`
  antes e depois, `Flight.settling` usa `Landed.settling`; `Moves` passa a pose de pouso por `LandFix`;
  `Ride` ganhou `K_LANDED = 2` e trata essa tecla no servidor.
- 0.60.14: flauta no ar. Classe nova `FluteDown` e o gancho `iafvivo$fluteDown` em `DragonFlightMixin`.

**Falta:** `client/MembraneLayer` (camada que desenha as membranas das asas, 0.60.5 a 0.60.12). O código dela não
foi encontrado em nenhuma conversa; só existe compilada no jar e em `jar-changes-0.60.5-0.60.14/`. Ela se
registra sozinha, então o resto compila sem ela, mas um jar feito a partir de `mod/` sai sem essa camada.

Não compilado aqui: o ambiente não baixa o NeoForge/Minecraft. A sintaxe foi conferida com `javac` e as
assinaturas das classes novas batem com as do jar.

## Observações para quem for mexer

- Muitos scripts de `tools/` e `anim/` usam caminhos fixos como `/home/claude/priv/...`; ajuste antes de rodar.
- Ordem do build do jar principal GoT (de `patcher/README.txt`): `build4` → `Patcher` → `alphafix` → `wings`.
- Não altere a lógica do mod sem testar no jogo: comportamento de dragão é fácil de quebrar.
