# Animações esperando aprovação

Ainda não estão no jogo. Abra no editor (`editor/Animador de Dragao.html`, botão "Abrir arquivo…") para ver.
Depois de aprovada, a animação vai para `mod/src/main/resources/assets/iafvivo/anims/` e é ligada ao comportamento.

Dança aérea do par (os dois em modo vagar): subida em espiral lado a lado, mergulho juntos, voo espelhado e
passagens rentes. A espiral e o mergulho usam o voo que já existe (a inclinação nas curvas e `mergulho`). A única
animação nova é a da passagem rente:
- `danca_virada.json`: como as águias. O de baixo gira de barriga para cima, estica as pernas com os dedos abertos
  para o outro, fecha as garras no toque e gira de volta. No jogo ela é somada à pose de voo; no editor aparece
  sobre a pose parada, então as asas ficam como no chão.

Já aprovadas e no jogo: `cabecada`, `cabecada_esfregar`, `dormir_em_cima` e `dormir_ao_lado` (com as versões
espelhadas `_dir`).
