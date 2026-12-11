# Animações para aprovar (0.70.0)

Nada daqui está no jogo ainda. Aprovadas, vão para `mod/src/main/resources/assets/iafvivo/anims/`.
Abra os .json no `editor/Animador de Dragao.html` (Carregar). A pasta `previas/` tem um GIF de cada transição.

## 1. Transições refeitas (8)
O dragão se posiciona como um animal: pisa, apoia o peso nas asas, faz força, solta o peso. As patas e as mãos das asas
ficam plantadas no chão enquanto o corpo se move (não escorregam), e só saem do chão quando dão um passo. A cauda e o
pescoço fazem contrapeso e acompanham com atraso e balanço. Quadros a cada 0,05 s.

- `sentar_entrar`: peso para frente nas asas (cabeça desce, cauda sobe), pisa com a pata direita e depois a esquerda para frente, solta o peso, a cauda assenta, ajeita as asas e ergue o pescoço.
- `sentar_sair`: apoia as asas, joga peito e cabeça para frente, segura fazendo força e empurra; as patas de trás dão um passo para trás uma de cada vez; a cauda sai do chão por último.
- `dormir_deitar`: cheira o lugar, pisa para frente, avança as asas, deita a barriga com um baque leve, dobra as asas, enrola o pescoço até o queixo encostar no chão, a cauda assenta por último e ele suspira.
- `dormir_levantar`: a cabeça sobe e olha em volta, as asas desdobram e se apoiam, o peito empurra, as patas de trás pisam para trás, a cauda levanta por último e ele sacode a cabeça.
- `asas_planar_para_bater`, `asas_bater_para_planar`, `asas_abrir_do_mergulho`, `asas_fechar_para_mergulho`: o corpo responde a cada batida (sobe na batida, assenta na subida), os dedos arqueiam com o ar e ficam firmes, pescoço e cauda acompanham.

## 2. Poses deitadas corrigidas (7)
`dormir_ao_lado`, `dormir_ao_lado_dir`, `dormir_abraco`, `dormir_asa_recolhida`, `dormir_por_baixo`, `dormir_em_cima`, `caido`:
a cabeça não olha mais para cima (queixo apoiado no chão; em cima, apoiado no parceiro), nada atravessa o chão
(a asa em pé do abraço deitou), pescoço e cauda pousados.

## 3. Revisão de vida em todas as outras (44)
Mesma pose e mesmo tempo de antes, com: quadros a cada 0,05 s; a cauda e o quadril fazem contrapeso quando o pescoço
desce ou vira; cauda, pescoço e dedos das asas acompanham com atraso e balanço; nada entra no chão mais do que antes.
Mordidas, cabeçadas e rabada mantêm o golpe no tempo certo (sem atraso no pescoço ou na cauda).
`levantar` agora começa da pose `caido` corrigida.

## Já no jogo (0.70.0, procedural, sem arquivo)
- Dormindo sozinho: o queixo desce até o chão (a pose de sono do Ice and Fire olhava para cima).
- Dedos das asas: recolhidas, as pontas balançam de leve, mais ao andar; abertas no voo ficam firmes e só arqueiam um pouco contra o ar numa batida forte.
