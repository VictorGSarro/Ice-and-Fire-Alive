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
| `mod/` | Código-fonte do IaF Vivo (projeto Gradle). **Está na 0.60.4**, atrás do jar (ver abaixo). |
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

O código em `mod/` é a **0.60.4**. O jar em `releases/` é a **0.60.14**. As mudanças de 0.60.5 a 0.60.14
existem só no jar, porque algumas foram feitas direto no jar compilado. Pendente: trazer para o código.

O que o jar tem a mais (conferido pela lista de classes e pelo histórico da conversa anterior):

- Classes que não existem no código: `dev/iafvivo/FluteDown`, `dev/iafvivo/Landed`,
  `dev/iafvivo/client/LandFix`, `dev/iafvivo/client/MembraneLayer`.
- 0.60.5 a 0.60.12: asas dobradas só quando o dragão não está com as asas abertas de propósito
  (`Alive.wingsOut`, ajustes em `Folded`), camada de membranas (`MembraneLayer`).
- 0.60.13: pouso montado (o servidor sabe quando o dragão pousou; o jogador mexendo encerra a pose de pouso):
  `Landed`, `LandFix`, mudanças em `Flight`, `Moves` e `Ride` (tecla `K_LANDED`).
- 0.60.14: flauta com o dragão a mais de 3 blocos de altura: ele paira e desce suave em vez de cair
  (`FluteDown` e um gancho em `DragonFlightMixin` no `onHearFlute`).

Recursos (animações, sons, receitas, idiomas) e `iafvivo.mixins.json` são iguais no código e no jar.

Numa conversa anterior essas mudanças foram portadas para o código e um arquivo de números de jogo
(`Num`, `config/iafvivo-numeros.toml`) foi começado, mas esse código novo **não está neste repositório**.
Se existir um pacote mais novo que o `Pacote_Proximo_Chat`, ele deve substituir a pasta `mod/`.

## Observações para quem for mexer

- Muitos scripts de `tools/` e `anim/` usam caminhos fixos como `/home/claude/priv/...`; ajuste antes de rodar.
- Ordem do build do jar principal GoT (de `patcher/README.txt`): `build4` → `Patcher` → `alphafix` → `wings`.
- Não altere a lógica do mod sem testar no jogo: comportamento de dragão é fácil de quebrar.
