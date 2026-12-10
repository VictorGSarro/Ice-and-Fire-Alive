SECTION=("par","Par de dragões (formado pelo rugido 2): chamado à distância, ajuda na briga e o mais novo seguindo o mais velho.")
FIELDS=[
("int","par_chamado_primeiro_min",2400,"Ticks até o primeiro chamado depois que o dragão carrega: mínimo.",0,1000000),
("int","par_chamado_primeiro_variacao",4800,"Ticks até o primeiro chamado: variação aleatória a mais.",0,1000000),
("int","par_chamado_intervalo_min",3600,"Ticks entre chamados: mínimo.",0,1000000),
("int","par_chamado_intervalo_variacao",6000,"Ticks entre chamados: variação aleatória a mais.",0,1000000),
("double","par_chamado_distancia_min",24,"Só se chamam quando estão mais longe que isto.",0,1000),
("float","par_resposta_atraso",1.2,"Segundos até o outro responder ao chamado.",0,20),
("int","par_briga_lembra",200,"Ticks em que um golpe recebido de outro dragão ainda conta como briga.",0,10000),
("double","par_briga_voar_distancia",32,"Ajuda na briga: voa até o inimigo quando está mais longe que isto (mais a largura do dragão).",0,1000),
("double","par_briga_voar_altura",6,"Ajuda na briga: chega voando a esta altura acima do inimigo.",0,100),
("double","segue_folga",4,"Mais novo seguindo o mais velho: blocos de folga somados às larguras dos dois.",0,100),
("double","segue_voar_distancia",40,"Mais novo seguindo: levanta voo para alcançar quando o mais velho está mais longe que isto.",0,1000),
("double","segue_correr_distancia",12,"Mais novo seguindo: corre quando está mais longe que a folga mais isto.",0,1000),
("int","carinho_par_janela",200,"Ticks em que o par ainda pede carinho junto depois que o primeiro pediu.",0,10000),
]
P='Pair.java'
REPL={P:[
("if (next == null) { NEXT_CALL.put(d, now + 2400 + d.getRandom().nextInt(4800)); return; }","if (next == null) { NEXT_CALL.put(d, now + Num.par_chamado_primeiro_min + d.getRandom().nextInt(Math.max(1, Num.par_chamado_primeiro_variacao))); return; }"),
("NEXT_CALL.put(d, now + 3600 + d.getRandom().nextInt(6000));\n        NEXT_CALL.put(m, now + 3600 + m.getRandom().nextInt(6000));",
 "NEXT_CALL.put(d, now + Num.par_chamado_intervalo_min + d.getRandom().nextInt(Math.max(1, Num.par_chamado_intervalo_variacao)));\n        NEXT_CALL.put(m, now + Num.par_chamado_intervalo_min + m.getRandom().nextInt(Math.max(1, Num.par_chamado_intervalo_variacao)));"),
("if (m.distanceToSqr(d) < 24 * 24 ||","if (m.distanceToSqr(d) < Num.par_chamado_distancia_min * Num.par_chamado_distancia_min ||"),
("Combat.later(m, 1.2f, x -> {","Combat.later(m, Num.par_resposta_atraso, x -> {"),
("m.tickCount - m.getLastHurtByMobTimestamp() < 200)","m.tickCount - m.getLastHurtByMobTimestamp() < Num.par_briga_lembra)"),
("if (d.distanceTo(f) > 32 + d.getBbWidth()) Goals.flyTo(d, f.position().add(0, f.getBbHeight() + 6, 0));","if (d.distanceTo(f) > Num.par_briga_voar_distancia + d.getBbWidth()) Goals.flyTo(d, f.position().add(0, f.getBbHeight() + Num.par_briga_voar_altura, 0));"),
("return (d.getBbWidth() + m.getBbWidth()) * 0.6 + 4; }","return (d.getBbWidth() + m.getBbWidth()) * 0.6 + Num.segue_folga; }"),
("if (leaderAir || flat > 40 && d.isAllowedToTriggerFlight()) {","if (leaderAir || flat > Num.segue_voar_distancia && d.isAllowedToTriggerFlight()) {"),
("flat > keep + 12 ? 1.3 : 1.0","flat > keep + Num.segue_correr_distancia ? 1.3 : 1.0"),
],
'Goals.java':[("NUDGE.put(d, d.level().getGameTime() + 200); }","NUDGE.put(d, d.level().getGameTime() + Num.carinho_par_janela); }")],
}
