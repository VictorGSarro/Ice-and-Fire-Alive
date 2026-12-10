# Animações esperando aprovação

Ainda não estão no jogo. Abra no editor (`editor/Animador de Dragao.html`, botão "Abrir arquivo…") para ver.
Depois de aprovada, a animação vai para `mod/src/main/resources/assets/iafvivo/anims/` e é ligada ao comportamento.

Ninho e sono do par (o primeiro a dormir fica com a pose normal do Ice and Fire; quem dorme depois usa uma destas):
- `dormir_em_cima.json`: o outro é maior ou do mesmo tamanho. Deitado nas costas dele, pernas caídas dos lados,
  pescoço ao longo do pescoço do outro. No editor aparece sozinho, no ar; no jogo fica posto nas costas do outro.
- `dormir_ao_lado.json`: o outro é muito maior. Deitado ao lado, pescoço curvado para a esquerda com o queixo no
  flanco do outro, cauda enrolada para o mesmo lado. No jogo espelha quando o outro está à direita.

Já aprovadas e no jogo: `cabecada` e `cabecada_esfregar` (com as versões espelhadas `_dir`).
