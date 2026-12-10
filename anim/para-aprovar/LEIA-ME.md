# Animações esperando aprovação

Ainda não estão no jogo. Abra no editor (`editor/Animador de Dragao.html`, botão "Abrir arquivo…") para ver.
Depois de aprovada, a animação vai para `mod/src/main/resources/assets/iafvivo/anims/` e é ligada ao comportamento.

Dança aérea do par (os dois em modo vagar): subida em espiral lado a lado, mergulho juntos, voo espelhado e
passagens rentes. A espiral e o mergulho usam o voo que já existe (a inclinação nas curvas e `mergulho`). A única
animação nova é a da passagem rente:
- `danca_virada.json` (v2): como as águias. O de baixo gira de barriga para cima, estica as pernas para fora da
  barriga com os dedos abertos para o outro, fecha as garras no toque e gira de volta.
- `danca_garras_cima.json`: o de cima na mesma passagem, sem girar: estica as pernas para baixo, fecha as garras no
  toque e recolhe.
No jogo as pernas e os dedos ficam como no editor; o resto é somado à pose de voo, então as asas continuam batendo.
No editor aparecem sobre a pose parada.

Já aprovadas e no jogo: `cabecada`, `cabecada_esfregar`, `dormir_em_cima` e `dormir_ao_lado` (com as versões
espelhadas `_dir`).
