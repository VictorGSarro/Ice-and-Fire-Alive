# Animações esperando aprovação

Ainda não estão no jogo. Abra no editor (`editor/Animador de Dragao.html`, botão "Abrir arquivo…") para ver.
Depois de aprovada, a animação vai para `mod/src/main/resources/assets/iafvivo/anims/` e é ligada ao comportamento.

Ninho e sono do par (o primeiro a dormir fica com a pose normal do Ice and Fire; quem dorme depois usa uma destas):
- `dormir_em_cima.json`: o outro é maior ou do mesmo tamanho. Pose de dormir do Ice and Fire, largado de barriga nas
  costas do outro, pernas e braços soltos para os lados, pescoço caído para o lado e a cabeça deitada perto da cabeça
  do outro, asas fechadas. No editor aparece sozinho; no jogo fica nas costas do outro.
- `dormir_ao_lado.json`: o outro é muito maior. A pose de dormir do Ice and Fire, encostado nele pondo o peso,
  pescoço curvado um pouco mais para o lado do outro. No jogo espelha conforme o lado.

Já aprovadas e no jogo: `cabecada` e `cabecada_esfregar` (com as versões espelhadas `_dir`).
