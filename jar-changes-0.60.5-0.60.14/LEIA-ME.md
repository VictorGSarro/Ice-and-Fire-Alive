# Mudanças 0.60.5 a 0.60.14 (só existem no jar)

Estas versões foram feitas editando o jar já compilado, o código em `mod/src` já recebeu todas, menos a `MembraneLayer` (ver o README da raiz).
Aqui estão guardados os arquivos `.class` do jar 0.60.14 que essas versões criaram ou mudaram,
copiados sem alteração, na mesma estrutura de pastas do jar (`classes/dev/iafvivo/...`).
Com eles dá para recuperar as mudanças mesmo que o jar se perca.

Ainda não estão em Java legível: a conversão (decompilar) não pôde ser feita nesta sessão.

## Classes novas (não existem no código 0.60.4)

| Arquivo | Versão | O que faz |
|---|---|---|
| `client/MembraneLayer` | 0.60.5–0.60.12 | Camada que desenha as membranas das asas. |
| `Landed` | 0.60.13 | Avisa o servidor quando o dragão montado pousou (tecla `K_LANDED` no `Ride`). |
| `client/LandFix` | 0.60.13 | O jogador mexendo encerra a pose de pouso, com transição suave. |
| `FluteDown` | 0.60.14 | Flauta com o dragão a mais de 3 blocos de altura: ele paira e desce suave em vez de cair. |

## Classes que existem no código mas mudaram no jar

| Arquivo | Versão | O que mudou |
|---|---|---|
| `client/Alive` | 0.60.5–0.60.12 | Novo `wingsOut`: asas abertas de propósito (voando, decolando, pousando, rugido no ar). |
| `client/Folded` | 0.60.5–0.60.12 | Asas só dobram quando `wingsOut` é falso; limites de abertura ajustados; avisos no log sobre texturas de asa dobrada. |
| `Orders` | 0.60.5–0.60.12 | Apareceu diferente na comparação da conversa anterior; o detalhe não ficou registrado. |
| `Flight` | 0.60.13 | `travel` passa por `Landed` antes e depois; `settling` passa a usar `Landed.settling`. |
| `client/Moves` | 0.60.13 | Pose de pouso passa por `LandFix.hold` e `LandFix.fade`. |
| `Ride` | 0.60.13 | Constante `K_LANDED = 2` e tratamento dessa tecla no servidor. |
| `mixin/DragonFlightMixin` | 0.60.14 | Gancho em `onHearFlute` e no voo chamando `FluteDown`. |

A descrição de cada mudança vem da comparação feita na conversa anterior ("Mod de dragões: comportamento e config").
Arquivos `Nome$Algo.class` são classes internas da mesma classe e vão junto com ela.
Todo o resto do jar (outras classes, animações, sons, receitas, idiomas, mixins.json) é igual à 0.60.4.
