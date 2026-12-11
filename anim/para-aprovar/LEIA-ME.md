# Animações esperando aprovação

Transições (para entrar no jogo entre uma pose e outra, no lugar da mistura feita no código):

- `sentar_entrar.json` e `sentar_sair.json`: de pé para sentado e de volta. Cada parte do corpo vai no seu tempo:
  quadril, peito, pescoço e por último a cauda, com um leve balanço no fim.
- `dormir_deitar.json`: de pé até a pose de dormir do Ice and Fire. Dobra as patas, baixa o corpo, recolhe as asas,
  enrola o pescoço de lado e a cauda varre em volta por último; um suspiro no fim.
- `dormir_levantar.json`: da pose de dormir até de pé. A cabeça levanta primeiro, depois as asas, as patas empurram
  e a cauda vem por último.
- `asas_planar_para_bater.json`, `asas_bater_para_planar.json`: trocas entre planar e bater asas (voo e dança).
- `asas_abrir_do_mergulho.json`, `asas_fechar_para_mergulho.json`: saindo e entrando no mergulho (voo e dança).

Decolar e pousar já têm animação própria (`decolar`, `pousar`).

Quando houver animações esperando, elas ficam aqui até serem aprovadas; abra no editor (`editor/Animador de Dragao.html`,
botão "Abrir arquivo…") para ver. Depois de aprovada, a animação vai para `mod/src/main/resources/assets/iafvivo/anims/`
e é ligada ao comportamento.

Aprovadas e no jogo: `cabecada`, `dormir_em_cima`, `dormir_ao_lado`, `dormir_abraco`, `dormir_asa_recolhida`,
`dormir_por_baixo`, `rugido_distante` (versão 2), `danca_virada` e `danca_garras_cima` (divididas em `_entrar`,
`_agarrado` e `_soltar`).

Nas poses de sono do par a cauda fica de fora da animação no jogo (cai sozinha no chão ou por cima do outro), e asas,
pescoço e cauda nunca afundam no chão: o que estes arquivos mostram abaixo do chão no editor é corrigido no jogo.
