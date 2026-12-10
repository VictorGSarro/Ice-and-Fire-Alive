Depois de cada build4: (cd /home/claude/priv/patcher && . ./env.sh && java -cp $CP:. Patcher IN.jar OUT.jar extra)
extra/ = classes Alive compiladas em /home/claude/priv/mod/iafvivo (gradle build)
v32 = v28 + armour/banner + armadura pintada na pele (GotArmorSkin, mod/gotfix)
v33 = v32 + tools/alphafix.py (garras curvas e membranas do original). Rodar alphafix depois de build4 + Patcher.
v35 = v34 + tools/wings.py (asas novas). Ordem: build4 -> Patcher -> alphafix -> wings
v36 = v34 + wings.py (abertura 30 graus, membranas 20% mais largas abertas). Requer IaF Vivo >= 0.11.1
v37 = v34 + wings.py (membrana 4 invisivel, membrana 5 do dedo 4 ate o braco). IaF Vivo 0.11.1
v35 = v34 + tools/wingfrom.py out/v23.jar (asas pintadas como na v23, aprovada pelo usuário)
v36 = v35 com TODAS as texturas de dragão da v28 (correções do usuário) + alphafix --claws-only (só garras curvas)
