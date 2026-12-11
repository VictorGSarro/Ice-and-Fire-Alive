# Animações esperando aprovação

Ainda não estão no jogo. Abra no editor (`editor/Animador de Dragao.html`, botão "Abrir arquivo…") para ver.
Depois de aprovada, a animação vai para `mod/src/main/resources/assets/iafvivo/anims/` e é ligada ao comportamento.

- `dormir_abraco.json`: par dormindo lado a lado. O outro dorme na pose normal do Ice and Fire; este deita colado do
  lado para onde o outro curva o pescoço, com a pose de dormir espelhada, o rosto encostado no rosto do outro e o braço
  da asa do lado dele (o esquerdo) aberto por cima das costas do outro, como um abraço. Substitui `dormir_em_cima` e
  `dormir_ao_lado`. No editor aparece sozinho, então o braço fica aberto no vazio.

- `rugido_distante.json` (versão 2 do "broadcast"): sem a dobra no meio da cauda e sem a mandíbula tremendo. Ele
  se prepara (abaixa a cabeça), ergue o peito, abre a boca uma vez e segura o rugido com a boca crescendo devagar,
  o pescoço varrendo de um lado ao outro com calma e a cauda erguida reta; as asas abrem menos. No jogo o corpo não
  empina (só pescoço, boca, cauda e asas mexem), então no editor ele empina pouco.
- `dormir_asa_recolhida.json`: quem já está dormindo quando o parceiro deita do lado. Pose de dormir do Ice and Fire
  com a asa da direita (o lado para onde ele curva o pescoço, onde o parceiro deita) dobrada e colada ao corpo, como
  as aves dormem.
- `dormir_por_baixo.json`: quem já está dormindo quando o parceiro deita nas costas dele. Mais achatado, as duas asas
  dobradas e coladas ao corpo, pernas um pouco abertas. Versão 2: mais baixa, sem ficar empinado.

No jogo a cauda de todas as poses de sono do par fica de fora da animação: ela cai sozinha no chão ou por cima do
outro e às vezes muda de lugar ou bate de leve. O que a cauda faz nestes arquivos só aparece no editor.

Já aprovadas e no jogo: `cabecada`, `dormir_em_cima`, `dormir_ao_lado` (com as versões espelhadas `_dir`),
`danca_virada` e `danca_garras_cima` (divididas em `_entrar`, `_agarrado` e `_soltar`).
