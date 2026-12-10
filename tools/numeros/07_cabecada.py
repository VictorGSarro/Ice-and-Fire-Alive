SECTION=("par_carinho","Carinho entre o par: a cabeçada de gato e, com tamanhos parecidos, esfregar o pescoço andando.")
FIELDS=[
("int","cabecada_primeira",1200,"Ticks até a primeira cabeçada depois que o dragão carrega: mínimo.",0,1000000),
("int","cabecada_intervalo_min",3600,"Ticks entre cabeçadas do par: mínimo.",0,1000000),
("int","cabecada_intervalo_variacao",6000,"Ticks entre cabeçadas: variação aleatória a mais.",0,1000000),
("double","cabecada_distancia",20,"Só vai até o parceiro se ele estiver a menos disto (mais a largura do dragão).",0,1000),
("float","cabecada_esfregar_razao",1.25,"Esfregam o pescoço andando quando o maior tem no máximo este tanto do tamanho do menor; senão é só a cabeçada.",1,10),
("double","cabecada_esfregar_velocidade",0.45,"Velocidade andando enquanto esfregam o pescoço.",0,3),
]
REPL={}
