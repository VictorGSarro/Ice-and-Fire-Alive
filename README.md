# IaF Vivo (Ice and Fire Alive)

Addon para o mod **Ice and Fire** (Minecraft 1.21.1, NeoForge) que deixa os dragões mais vivos:
animações procedurais, rugidos, voo e pouso, montaria, flauta, combate, refeições etc.

- modId: `iafvivo`
- Minecraft 1.21.1, NeoForge 21.1.268, Java 21
- Depende de Ice and Fire 2.1.13-beta.17 e Rampart 1.1.0

## Onde está cada coisa

| Pasta | O que é |
|---|---|
| `releases/` | O jar 0.60.14 antigo, feito à mão. As versões novas saem na página **Releases** do GitHub (ver abaixo). |
| `mod/` | Código-fonte do IaF Vivo (projeto Gradle), na **0.79.1**. |
| `mod/src/main/java/dev/iafvivo/` | Lógica do lado do servidor (voo, montaria, combate, rugidos, objetivos). |
| `mod/src/main/java/dev/iafvivo/client/` | Animação procedural no cliente (`Alive`, `Gait`, `Moves`, `Folded`...). |
| `mod/src/main/java/dev/iafvivo/mixin/` | Mixins nas classes do Ice and Fire (lista em `iafvivo.mixins.json`). |
| `mod/src/main/resources/assets/iafvivo/anims/` | Animações em JSON (nomes em português: `pousar`, `rugido`, `planar`...). |
| `mod/src/main/resources/assets/iafvivo/sounds/` | Sons de rugido por idade (`_child`, `_teen`, adulto). |
| `jar-changes-0.60.5-0.60.14/` | As classes do jar 0.60.14 que as versões 0.60.5 a 0.60.14 criaram ou mudaram, guardadas à parte (ver o LEIA-ME de lá). |
| `mod/prebuilt/` | A `MembraneLayer` compilada, tirada do jar 0.60.14 (o código dela se perdeu); entra no jar como está. |
| `tools/numeros/` | Script que passa números fixos do código para o arquivo de números (`apply.py`) e uma lista por sistema. |
| `mod/libs/` | Jars do Ice and Fire e Rampart para compilar (não vão para o Git, ver `mod/libs/LEIA-ME.md`). |
| `ice-and-fire-fix/` | Código que vai **dentro do jar principal do Ice and Fire** na versão "GoT" (ex.: `GotArmorSkin`, armadura pintada na pele do dragão). Não faz parte do IaF Vivo. |
| `tools/` | Scripts Python que geram o jar principal "GoT" do Ice and Fire: modelo, pele, asas, espinhos, armaduras e prévias em imagem. |
| `patcher/` | Patcher Java já compilado (sem código-fonte) que injeta classes no jar principal. Ordem e histórico das versões em `patcher/README.txt`. |
| `anim/` | Scripts Python que geram animações (ex.: `hop180.py`, giro de 180 graus com pulo). Em `anim/para-aprovar/`, animações novas esperando aprovação antes de entrar no jogo. |
| `editor/` | O animador em HTML, um arquivo só (`Animador.html`, feito do `template.html`): escolhe-se o modelo (Dragão, Ciclope, Jogador) ou abre-se um `.bbmodel` do Blockbench. Para remontar ou pôr um monstro novo: `python3 tools/editor/montar_animadores.py`. |
| `modelos/ciclope/` | O Ciclope para o Blockbench (`ciclope.bbmodel`, igual ao `rigs/ciclope.json` do jogo) e as juntas dele (`juntas.json`, usado por `tools/rig/ajustar_juntas.py`). |

## Onde baixar o mod

Cada push na `main` compila o mod no GitHub e publica o jar em **Releases** (lado direito da página do repositório,
ou `/releases/latest`). Vai na pasta `mods` junto com o Ice and Fire e o Rampart.

## Como compilar o mod

O GitHub compila sozinho (`.github/workflows/build.yml`): pega `iceandfire.jar` e `rampart.jar` do pacote enviado
no commit `0b8687e`, roda `gradle build` e compara o jar com o de `releases/`.

Para compilar no seu computador:
1. Coloque `iceandfire.jar` e `rampart.jar` em `mod/libs/` (ver `mod/libs/LEIA-ME.md`).
2. Na pasta `mod/`, rode `gradle build` (Gradle 8.x e Java 21). Precisa de internet para baixar o NeoForge.
3. O jar sai em `mod/build/libs/iafvivo-<versão>.jar`.

A versão fica em dois lugares: `mod/build.gradle` (`version = ...`) e `mod/src/main/resources/META-INF/neoforge.mods.toml`.

## Arquivo de números

`config/iafvivo-numeros.toml` aparece na primeira vez que o jogo abre. Tem os números de jogo por sistema
(combate montado, agarrão no ar, par, carinho do par, voo montado, vínculo, território e comida), cada um com explicação e limites.
Salvar com o jogo aberto relê o arquivo. No código os valores ficam em `Num.java`.

## Situação das versões (10/dez/2026)

- 0.60.5 a 0.60.14: feitas direto no jar e depois trazidas para o código (asas abertas de propósito, pouso
  montado, flauta no ar). A `MembraneLayer` entra compilada, de `mod/prebuilt/`.
- 0.61.0: par de dragões. Um par só cruza entre si (mesmo com flores); separados, de tempos em tempos um chama com o
  rugido 2 e o outro responde de onde estiver; quando um pede carinho ao dono, o outro pede ao seu; os dois soltos,
  o mais novo segue o mais velho, no chão e no ar; se um briga com outro dragão, o par vem ajudar, voando se
  precisar (desde que esteja carregado, sem montador e não mandado sentar). Arquivo de números (acima).
- 0.62.0: carinho entre o par. De tempos em tempos um vai até o outro e dá uma cabeçada de gato (o "tuc"); com
  tamanhos parecidos os dois seguem andando e esfregando o pescoço um no outro. Animações `cabecada` e
  `cabecada_esfregar` (e as espelhadas `_dir`).
- 0.63.0: o par dorme junto. Os dois dormindo perto um do outro, o menor levanta, vai até o outro e dorme nas
  costas dele (`dormir_em_cima`) ou, se o outro for muito maior, encostado do lado (`dormir_ao_lado` e
  `dormir_ao_lado_dir`). Quando o de baixo acorda, os dois levantam. Números na seção `par_sono`.
- 0.64.0: dança aérea do par. De tempos em tempos, os dois em modo vagar e um deles voando: sobem em espiral, voam
  espelhados, mergulham juntos e fazem a passagem rente como as águias (o de baixo vira de barriga para cima,
  `danca_virada`; o de cima estica as garras, `danca_garras_cima`). Presos pelas garras giram devagar no ar, um batendo
  as asas enquanto o outro plana, revezando; depois soltam e voam espelhados mais um pouco. Números na seção
  `danca_aerea`. As partes `_entrar`, `_agarrado` e `_soltar` são geradas das duas animações aprovadas.
- 0.65.0: ajustes depois do teste do Victor. Carinho só cabeça com cabeça (os dois se viram e batem as cabeças). O par
  entra no agarrão do parceiro contra outro dragão de mais longe e mais rápido. Dança aérea mais rápida, a uns 50 blocos
  do chão, começa mais cedo e mais vezes, às vezes planam com as pontas das asas encostadas antes da passagem, e
  presos pelas garras seguem andando enquanto giram. Seguindo no ar, o mais novo ganha impulso para acompanhar o mais
  velho e, se o mais velho para no ar, para do lado em vez de rodear. Os dois não se atravessam mais (se afastam
  quando ficam colados). Comida assada também na aba de itens do Ice and Fire no criativo.
- 0.66.0: segundo teste do Victor. Dragões nunca ficam parados no ar sozinhos (só montados ou com a flauta): parado
  no alto, volta a voar (seção `pairar` do config). O espaço entre o par só vale com os dois acordados; quem vai
  dormir junto anda direto até o lado direito do parceiro (onde ele curva o pescoço) e deita, também se estiver
  domado e sentado. Dança mais alta (80 blocos), mais longa e um pouco mais rápida; trocas entre bater asas, planar
  e mergulhar mais suaves; sem tremer (o rumo da dança não briga mais com o do Ice and Fire), pescoço quase reto e
  mais folga entre os dois presos pelas garras. A seção do config da dança virou `danca_aerea_2` (volta aos novos
  padrões). Para aprovar: rugido distante v2, `dormir_asa_recolhida`, `dormir_por_baixo` e `dormir_abraco`.
- 0.67.0: transições. Ficar de pé, sentar, deitar para dormir, acordar e levantar voo passam de uma pose para a outra
  devagar, osso por osso (nunca de um salto). Sono do par entra e sai devagar, com a cauda fora da animação: cai
  onde cai, no chão ou por cima do outro, e às vezes muda de lugar ou bate de leve; deitados de lado, o corpo fica
  rente ao chão e as pernas, pescoço e asas se moldam ao terreno. A cauda acordada nunca pula de uma pose para outra
  e tem sempre uma onda lenta. No voo, a inclinação nas curvas e ao subir ou descer muda mais devagar; os golpes no
  ar entram e saem mais suaves. Mordida: pega qualquer bicho ao alcance do pescoço, mais alto ou mais baixo (a
  cabeça vai até ele).
- 0.68.0: entram as animações aprovadas. Rugido distante novo (sem a dobra na cauda e sem a boca tremendo). Sono do
  par: quem deita do lado (sempre o lado direito do outro, para onde ele curva o pescoço) dorme abraçado
  (`dormir_abraco`); quem já dormia recolhe a asa daquele lado (`dormir_asa_recolhida`), ou fica mais achatado com
  as asas guardadas quando o outro deita nas costas dele (`dormir_por_baixo`). Asas, pescoço e cauda deitados nunca
  afundam no chão.
- 0.71.0: as animações da 0.70.0 aprovadas entram no jogo. Sentar, levantar, deitar para dormir e acordar tocam as
  transições novas (pisando, apoiando nas asas, fazendo força); se ele começar a andar ou decolar no meio, a transição
  termina suave. No voo, planar ↔ bater e entrar/sair do mergulho tocam as transições das asas. Poses deitadas
  corrigidas e a revisão de vida das outras 44 animações também estão no jogo.
- 0.72.3: sentar, deitar, levantar e acordar tocam inteiros: o dragão fica parado e virado para o mesmo lado até
  terminar, e só então vira e anda (ou decola); um golpe, um alvo ou o jogador montando cortam a espera. Voo sozinho
  com velocidade mínima de cruzeiro (maior nos grandes), medida pelo quanto ele andou de fato: devagar demais, ele
  ganha um destino longe à frente (em combate, rodeando o alvo) e acelera aos poucos; pairar só com o jogador. No
  passeio voando ele sobe e desce em ondas longas. Dança: a espiral é lado a lado e os dois no mesmo sentido (ninguém
  voa de costas nem dá meia-volta no começo do voo espelhado); velocidade, curva e subida mudam aos poucos entre as
  partes; ondas do voo espelhado maiores (12 blocos); presos pelas garras giram mais devagar e sem inclinar; rugidos e
  outros gestos não cortam mais a dança nem o sono em par. Seções `pairar_2` e `danca_aerea_4` no arquivo de números
  (valores novos).
- 0.73.0: chefes no estilo Dragon's Dogma. O Ciclope usa o modelo e a textura do Victor (rig `ciclope`, pés no chão)
  e ganha estados de chefe: barra de vida e barra de atordoamento, cambalear com golpe forte, cair quando a barra
  enche (fica caído uns segundos levando mais dano), sacudir quem está pendurado e fúria abaixo de 40% de vida (mais
  rápido e mais forte). Pontos fracos: olho do ciclope; cabeça e coração dos dragões. Dragões a partir do estágio 3
  também são chefes. Escalada em todo chefe: G agarra, WASD sobe e contorna, ataque golpeia, Shift segura firme
  nos balanços, Espaço pula fora; fôlego na mira; quem cai rola no chão e leva menos dano. O jogador tem animações
  próprias (sistema do mod, sem Player Animator): escalar, segurar, golpear, pular, cair e rolar. Animações do
  ciclope e do jogador são provisórias. Seções `chefes` e `escalada` no arquivo de números. Animadores novos de
  Jogador e Ciclope. Corrigido: o par de dragões voltou a dormir junto (parou na 0.72.3).
- 0.74.0: Ciclope lento, forte e perigoso. 10 blocos de altura (a caixa de colisão cresce junto). Golpes próprios e
  lentos (soco, pisão com onda no chão, chute, agarrão) que só acertam onde a mão ou o pé encostam no jogador, gastam
  mais a armadura e derrubam o escudo; no agarrão a mão segue o alvo até fechar, levanta, morde e joga. Couro duro:
  abaixo de ferro quase nada passa, menos no olho; dano fora dos pontos fracos vai mais para o atordoamento. O joelho
  sangra até ceder (dano só ali), ele manca cambaleando e um golpe forte o derruba; se não, volta a lutar. Atordoado,
  não se move. Só ciclopes, chefes e dragões o empurram. Andar de homem muito pesado (peso de um pé para o outro,
  quadril, tronco, braços atrasados), tremor e poeira a cada passo, pisca, pupila e peito seguem o alvo. O modelo do
  Victor substitui o do Ice and Fire dentro do renderizador dele (vivo e morto). Escalada parte por parte sobre o
  corpo de verdade: só agarra o que alcança (até 3 blocos acima dos pés; dragão pelas asas, pés e cauda), anda para
  onde olha e passa de uma parte para outra. Sacudida: clique rápido até vencer; até lá a barra larga de fôlego acima
  da HUD se gasta e no fim ele te joga; o fôlego volta devagar no chão. Corrigido: braços para cima ao pular fora.
  Barras só com nome e nível. Seções `ciclope` e `escalada_2` no arquivo de números (valores novos).
- 0.75.0: as partes do corpo dos chefes seguem o modelo de verdade, como ele aparece na tela. Cada cubo do modelo é
  uma parte (o dragão tem 419, o Ciclope 31), posicionada e girada pela animação do Ice and Fire e pelas nossas no
  momento em que é desenhada. Escalada, golpes que ele leva e dá e pontos fracos usam essas partes. O modelo do dragão
  no mod (`rigs/dragao.json`) é o mesmo arquivo do Animador de Dragão (o `montar_animadores.py` grava os dois); o do
  Ciclope é o `rigs/ciclope.json` do Animador de Ciclope. Num mundo jogado no próprio PC o servidor usa o que foi
  desenhado; num servidor dedicado ele usa os mesmos modelos com a pose que ele conhece.
- 0.79.1: a fúria do Ciclope dispara toda vez que o olho é ferido (dura ciclope_olho_furia segundos; a fúria por pouca vida segue igual), e a mira no olho vale igual para golpe e flecha (o olho conta um pouco maior e ganha da sobrancelha em volta).
- 0.79.0: sola dos pés do Ciclope assentada no chão pelo cálculo procedural (a perna gira até a sola seguir a inclinação do chão, a coxa compensa para o pé não sair do lugar; ciclope_pe_inclinar_max), aviso antes da primeira corrida furiosa (abaixa a cabeça, abre os braços, ruge e arranca: ciclope_furia_inicio), dragões usam sozinhos rabada, asas e sacudir além da mordida e do fogo do Ice and Fire, e config por espécie e idade em config/iafvivo-dragoes.json (blocos herdáveis: todos, estagio_N, fogo/gelo/raio, fogo.estagio_N). Ciclope mais monstro: caído de bruços fica deitado de verdade (não flutua), dano no olho menor (ciclope_olho_mult) e flechas acertam o olho, joelho bem mais resistente e que sara (ciclope_joelho_resistencia, ciclope_joelho_cura), quem fica colado leva pisão, arrastão e chute e o alcance dos golpes cresce com o tempo colado (ciclope_pressao_*), o arrastão pega tudo no alcance do braço, os giros de 90/180 acertam com braços e pés, vai atrás de quem o fere de longe (ciclope_trocar_alvo), e na fúria ruge, corre atrás do alvo, alcança mais e quase não para entre golpes (ciclope_furia_alcance, ciclope_furia_espera).
- 0.78.0: dano só por impacto (caixas do corpo por região, com velocidade mínima e um golpe por contato, tamanho de cada região na config; o Ciclope fere ao cair e ao se sacudir), escalada por qualquer superfície alcançável do dragão a partir do estágio 2, dragões toleram quem está em cima e só se irritam quando feridos (olham e rosnam, se mexem, depois sacodem; o jovem se irrita antes), fôlego gasta mais com o monstro correndo, indicador de direção na escalada e modo de depuração das caixas.
- 0.77.0: rework do Ciclope. Corpo pesado procedural como o dos dragões: o ciclo de andar/correr segue o chão
  percorrido (pé não desliza), inclina nas curvas, freada joga o corpo à frente, barriga, peito e braços em molas lentas
  (atrasam, passam do ponto e assentam), cada pé no chão de verdade (degraus e rampas, quadril desce até o pé mais
  baixo). Velocidade sobe e desce aos poucos, vira devagar e, parado, gira com passos (90° e 180°). Corre quando o alvo
  está longe (bate em quem estiver no caminho) e, com pouca vida, corre em fúria. Golpes novos: varrida, rosnar,
  sentada (derruba quem escala costas/pernas), pegar da cabeça, esfregar o olho; agarrar só morde com o alvo na boca,
  mastiga e joga. Três quedas (costas, sentado, de bruços) com levantar próprio. Config: seção ciclope_corpo.
- 0.76.0: juntas do Ciclope refeitas sem mudar o desenho: joelho no joelho (antes no meio da coxa), cotovelo no
  cotovelo, ombro e quadril na ponta do braço e da coxa, pescoço na base da cabeça, mandíbula na dobradiça. A coluna
  tem duas juntas (lombar `UpperBody` e costas `Costas`, nova, que leva ombros, peito, braços e cabeça). Barriga, peito,
  olho, chifre e orelhas giram no próprio centro. As pontas das presas (`bottomTeeth*`) estão presas nas presas de cima,
  não na mandíbula. `tools/rig/ajustar_juntas.py` refaz as juntas e `tools/rig/rig_para_bbmodel.py` devolve o rig ao
  Blockbench. Um animador só (`editor/Animador.html`) para todos os modelos, que também abre um `.bbmodel`: clique num
  bloco e aparecem a bolinha e os anéis dele (na junta, ou no centro de um bloco solto); as bolinhas só aparecem do
  bloco clicado e das partes travadas.
- Animadores (12/dez/2026, sem mudar o mod): **Juntas** mostra uma bolinha verde em cada outra junta do modelo (olho,
  pupila, dentes, chifres, garras, membranas, espinhos); os nomes dizem onde fica cada ponto (cotovelo, joelho, pé, mão).
  **Travar** agora prende a parte no lugar: ela não gira nem sai de onde está, e o resto só se mexe até onde as juntas
  soltas entre ela e o que foi puxado alcançam (até três, nunca o corpo). Pescoço travado: puxar a cabeça gira só a
  cabeça. Dedo do pé travado: inclinar ou subir o corpo dobra a perna e para quando ela não estica mais.
- 0.72.2: revisão de conflitos. Dragão mandado ficar (sentado, seguindo) não fica mais levantando e deitando sem parar
  junto do parceiro dormindo; seguindo o parceiro no ar não é empurrado para longe quando o líder desacelera; em combate
  e indo para o ninho não é empurrado no ar; seguindo o parceiro não troca o caminho por voo; não para para farejar no
  meio de uma cabeçada ou seguindo o parceiro. O parceiro entra no agarrão em combate: voa direto para o outro lado do
  inimigo preso (ponto fixo pelo tamanho) em vez de rodear e parar longe, e o pairar não o empurra mais para fora dali.
  Sono abraçado: o dragão que chega depois não treme mais (ele ficava trocando entre dormindo e acordado a cada tick).
- 0.72.1: aprovada e no jogo a pose `dormir_por_baixo` com as asas dobradas deitadas no chão.
- 0.72.0: dedos das asas sem balanço (como antes). Cabeçada de carinho: os dois param e ficam rosto com rosto num ponto
  de encontro pelo tamanho. Sono em par: só o menor dorme em cima; do mesmo tamanho dormem de lado (abraço); deitados
  juntos ficam parados até acordar, só a cauda e a cabeça mudam de lado; as caudas caem para lados opostos sem uma
  atravessar a outra; nunca dormem lado a lado sem contato. Voando sozinhos nunca desaceleram até parar. Vagar próprio
  (no lugar do Ice and Fire): lugar aberto e plano, tão longe quanto o tamanho leva (filhote perto, enorme bem longe e
  volta para casa); longe ou com mato fechado no caminho, vai voando por cima. Em qualquer animação, pés, asas e parte
  da cauda continuam procedurais. Para aprovar: `dormir_por_baixo` com as asas deitadas no chão.
- 0.70.0: dormindo sozinho, o queixo desce até o chão; dedos das asas com vida (recolhidas balançam de leve nas pontas,
  mais ao andar; abertas no voo ficam firmes e só arqueiam um pouco contra o ar). Para aprovar em `anim/para-aprovar/`:
  as 8 transições refeitas (pisando, apoiando, fazendo força, soltando o peso; com GIFs em `previas/`), as 7 poses
  deitadas corrigidas (cabeça apoiada, nada atravessa o chão) e a revisão de vida de todas as outras 44 animações.
- 0.69.0: segundo teste do sono e do par. Cada um do par anda pelo seu caminho; só de vez em quando o mais novo
  acompanha o mais velho (ou quando ficam longe), sempre com mais espaço entre os dois (seção `par_caminhos`).
  Sozinhos, preferem chão plano e aberto e desistem de caminhos por onde não cabem; caindo de uma beira ou presos,
  abrem as asas e descem voando (seção `caminho`). Pedem carinho bem menos (seção `carinho_pedir`). Cabeçadas
  voltam: mais frequentes, e param de frente na distância em que só as testas se encostam (seção `par_carinho_2`).
  Dormir junto: lado a lado ou em cima é sorteado quando os dois jeitos cabem; depois de um tempo mudam de posição
  (viram, ou o outro levanta e vai até este); com tamanhos parecidos, uma noite vai um, na outra vai o outro. Cauda
  de quem dorme em cima desce só até a do outro; cabeça de quem dorme por baixo não vira mais para cima. Para
  aprovar: 8 animações de transição (sentar, deitar, levantar do sono, trocas de asa).
  Dança: só começa com os dois já voando (no chão dão cabeçada); sobem batendo as asas e descem planando em ondas;
  mais lenta; inclinação suave, sem virar de costas nem entortar; ao soltar as garras, os dois saem do giro na hora
  (seção `danca_aerea_3`). Dragões de fogo e de raio nunca pousam nem andam na água e decolam se caírem nela.
  Montado, passar pelo parceiro e dar o rugido 2 faz ele vir junto por um tempo (seção `par_chamado`).

O build do GitHub confere o jar compilado contra o 0.60.14 de `releases/`: mesmas classes e mesmas assinaturas,
fora `Ride.K_LANDED` e `Flight.travel0`, que só mudam a forma do código.

## Observações para quem for mexer

- Muitos scripts de `tools/` e `anim/` usam caminhos fixos como `/home/claude/priv/...`; ajuste antes de rodar.
- Ordem do build do jar principal GoT (de `patcher/README.txt`): `build4` → `Patcher` → `alphafix` → `wings`.
- Não altere a lógica do mod sem testar no jogo: comportamento de dragão é fácil de quebrar.
