package dev.iafvivo;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Os números de jogo do IaF Vivo, lidos de config/iafvivo-numeros.toml.
 * Cada campo abaixo vira uma linha do arquivo, com o comentário da anotação; o valor escrito aqui é o padrão.
 * O arquivo é relido quando salvo com o jogo aberto (o NeoForge observa a pasta config).
 * Para acrescentar um número: declare o campo (public static, não final) com @V, e @S no primeiro de cada seção
 * (ou use tools/numeros/apply.py).
 */
public final class Num {
    private Num() {}

    /** um número do arquivo: descrição (português) e limites */
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD)
    @interface V { String value(); double min() default -1e9; double max() default 1e9; }

    /** começa uma seção no arquivo (no primeiro campo dela) */
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD)
    @interface S { String value(); String desc(); }

    // =====================================================================================================
    // os valores (cada bloco @S é uma seção do arquivo)
    // =====================================================================================================
    // NUMBERS-BEGIN
    @S(value = "combate_montado", desc = "Golpes do dragão montado (cliques do montador). Os multiplicadores de dano multiplicam o dano de ataque do dragão.")
    @V(value = "Estamina gasta por mordida (clique no chão).", min = 0, max = 100) public static float estamina_mordida = 6.0f;
    @V(value = "Estamina gasta por agarrar e sacudir (duplo clique no chão).", min = 0, max = 100) public static float estamina_sacudir = 14.0f;
    @V(value = "Estamina gasta pelo empurrão de asa (segurar no chão).", min = 0, max = 100) public static float estamina_asa = 12.0f;
    @V(value = "Estamina gasta pela rabada (segurar olhando para trás).", min = 0, max = 100) public static float estamina_rabada = 10.0f;
    @V(value = "Estamina gasta pelas garras no ar (clique voando).", min = 0, max = 100) public static float estamina_garras_ar = 8.0f;
    @V(value = "Estamina gasta ao segurar o clique voando.", min = 0, max = 100) public static float estamina_segurar_ar = 10.0f;
    @V(value = "Ticks entre golpes: base.", min = 0, max = 200) public static int recarga_base = 8;
    @V(value = "Ticks entre golpes: a mais por ponto de tamanho (dragão grande golpeia menos vezes).", min = 0, max = 50) public static float recarga_por_tamanho = 3.0f;
    @V(value = "Ticks entre golpes: mínimo.", min = 0, max = 200) public static int recarga_min = 8;
    @V(value = "Ticks entre golpes: máximo.", min = 0, max = 400) public static int recarga_max = 32;
    @V(value = "Ticks a mais de recarga depois de agarrar e sacudir.", min = 0, max = 400) public static int recarga_extra_sacudir = 30;
    @V(value = "Multiplicador do dano de ataque do dragão em todos os golpes montados.", min = 0, max = 20) public static float dano_mult_geral = 1.6f;
    @V(value = "Dano quando o dragão não tem atributo de ataque: base.", min = 0, max = 100) public static float dano_sem_atributo_base = 4.0f;
    @V(value = "Dano quando o dragão não tem atributo de ataque: a mais por estágio.", min = 0, max = 100) public static float dano_sem_atributo_por_estagio = 2.0f;
    @V(value = "Mordida: alcance (multiplica o comprimento do pescoço).", min = 0, max = 5) public static float mordida_alcance = 1.35f;
    @V(value = "Mordida: multiplicador de dano.", min = 0, max = 20) public static float mordida_dano = 1.0f;
    @V(value = "Mordida: força do empurrão.", min = 0, max = 10) public static double mordida_empurrao = 0.4;
    @V(value = "Mordida: quanto joga para cima.", min = 0, max = 5) public static double mordida_ergue = 0.1;
    @V(value = "Empurrão de asa: alcance à frente (em comprimentos de corpo).", min = 0, max = 5) public static float asa_alcance = 1.25f;
    @V(value = "Empurrão de asa: largura da área.", min = 0, max = 5) public static float asa_largura = 1.6f;
    @V(value = "Empurrão de asa: multiplicador de dano.", min = 0, max = 20) public static float asa_dano = 1.0f;
    @V(value = "Empurrão de asa: força do empurrão.", min = 0, max = 10) public static double asa_empurrao = 2.2;
    @V(value = "Empurrão de asa: quanto joga para cima.", min = 0, max = 5) public static double asa_ergue = 0.5;
    @V(value = "Garras no ar: alcance à frente (em comprimentos de corpo).", min = 0, max = 5) public static float garras_ar_alcance = 0.9f;
    @V(value = "Garras no ar: largura da área.", min = 0, max = 5) public static float garras_ar_largura = 1.4f;
    @V(value = "Garras no ar: multiplicador de dano.", min = 0, max = 20) public static float garras_ar_dano = 1.3f;
    @V(value = "Garras no ar: força do empurrão.", min = 0, max = 10) public static double garras_ar_empurrao = 0.6;
    @V(value = "Garras no ar: quanto joga para cima.", min = 0, max = 5) public static double garras_ar_ergue = 0.3;
    @V(value = "Rabada: alcance da cauda, em unidades do modelo (multiplica a escala do dragão).", min = 0, max = 200) public static double rabada_comprimento = 46.0;
    @V(value = "Rabada: multiplicador de dano.", min = 0, max = 20) public static float rabada_dano = 1.2f;
    @V(value = "Rabada: força do empurrão para o lado.", min = 0, max = 10) public static double rabada_empurrao = 1.6;
    @V(value = "Rabada: quanto joga para cima.", min = 0, max = 5) public static double rabada_ergue = 0.35;
    @V(value = "Agarrar e sacudir: alcance da boca.", min = 0, max = 5) public static float sacudir_alcance = 1.4f;
    @V(value = "Agarrar e sacudir: maior presa (fração da área de frente do dragão).", min = 0, max = 5) public static double sacudir_tamanho_max = 0.5;
    @V(value = "Agarrar e sacudir: ticks com a presa na boca antes de arremessar.", min = 1, max = 400) public static int sacudir_duracao = 42;
    @V(value = "Agarrar e sacudir: ticks entre as mordidas enquanto sacode.", min = 1, max = 100) public static int sacudir_intervalo = 7;
    @V(value = "Agarrar e sacudir: multiplicador de dano de cada mordida sacudindo.", min = 0, max = 20) public static float sacudir_dano = 0.6f;
    @V(value = "Agarrar e sacudir: força do arremesso para o lado.", min = 0, max = 10) public static double sacudir_arremesso = 1.6;
    @V(value = "Agarrar e sacudir: altura do arremesso.", min = 0, max = 5) public static double sacudir_arremesso_ergue = 0.7;
    @V(value = "Criaturas muito menores morrem num golpe só a partir deste estágio do dragão (jogadores nunca).", min = 1, max = 6) public static int mata_num_golpe_estagio_min = 2;
    @V(value = "Criaturas morrem num golpe se o volume delas vezes este número for menor que o do dragão.", min = 0, max = 1000) public static double mata_num_golpe_volume = 12.0;
    @V(value = "Entre dragões, a razão de tamanho atacante/alvo fica entre este mínimo...", min = 0, max = 10) public static float dragao_dano_razao_min = 0.5f;
    @V(value = "...e este máximo.", min = 0, max = 10) public static float dragao_dano_razao_max = 2.5f;
    @V(value = "Entre dragões: multiplicador de dano (dois do mesmo tamanho se ferem devagar).", min = 0, max = 10) public static float dragao_dano_mult = 0.55f;
    @V(value = "Entre dragões: expoente da razão de tamanho (maior = o grande bate muito mais forte).", min = 0, max = 5) public static double dragao_dano_expoente = 1.5;
    @V(value = "Entre dragões: corte de dano por ponto de armadura vestida.", min = 0, max = 1) public static double armadura_corte_por_ponto = 0.012;
    @V(value = "Entre dragões: corte de dano máximo pela armadura.", min = 0, max = 1) public static double armadura_corte_max = 0.33;
    @S(value = "agarrao_aereo", desc = "Duelo e agarrão no ar (garras travadas, giro caindo). 'Firmeza' vai de 0 a 100; quem chega a 0 solta e cai.")
    @V(value = "Firmeza inicial: base.", min = 0, max = 100) public static float firmeza_base = 55.0f;
    @V(value = "Firmeza inicial: a mais pela armadura vestida (multiplica o corte de dano da armadura, 0 a 0,33).", min = 0, max = 300) public static float firmeza_por_armadura = 40.0f;
    @V(value = "Firmeza inicial: a mais por ponto de tamanho.", min = 0, max = 50) public static float firmeza_por_tamanho = 3.0f;
    @V(value = "Firmeza inicial: mínimo.", min = 0, max = 100) public static float firmeza_min = 20.0f;
    @V(value = "Firmeza inicial: máximo.", min = 0, max = 100) public static float firmeza_max = 100.0f;
    @V(value = "Firmeza a mais para quem começou o agarrão.", min = 0, max = 100) public static float firmeza_bonus_quem_agarra = 10.0f;
    @V(value = "Chance de um dragão sem montador ser teimoso (não tenta soltar mesmo ferido).", min = 0, max = 1) public static float teimoso_chance = 0.35f;
    @V(value = "Blocos somados ao comprimento dos dois dragões para poder agarrar.", min = 0, max = 50) public static double alcance_extra = 3.0;
    @V(value = "Só se agarram dragões de tamanho parecido: o menor precisa ter pelo menos esta fração do maior (menores vão nas garras).", min = 0, max = 1) public static float tamanho_razao_min = 0.6f;
    @V(value = "Montado, segurar o clique procura dragões neste raio (mais 2 larguras do seu dragão).", min = 0, max = 100) public static double busca_raio_extra = 8.0;
    @V(value = "Ticks depois de se soltarem até poderem se agarrar de novo.", min = 0, max = 10000) public static int recarga_novo_agarrao = 100;
    @V(value = "Velocidade com que se afastam ao soltar.", min = 0, max = 5) public static double empurrao_ao_soltar = 0.8;
    @V(value = "Fração da vida abaixo da qual quem tenta soltar é tido como derrotado e foge.", min = 0, max = 1) public static float derrotado_vida = 0.35f;
    @V(value = "Ao se separarem e voltarem a circular, a firmeza volta a pelo menos esta fração da inicial.", min = 0, max = 1) public static float firmeza_volta_reagrupar = 0.6f;
    @V(value = "Ticks em que uma revanche ainda acontece depois de uma queda.", min = 0, max = 100000) public static int revanche_janela = 1600;
    @V(value = "Distância máxima para a revanche.", min = 0, max = 1000) public static double revanche_distancia = 96.0;
    @V(value = "Altura do voo que o dragão sem montador faz para voltar à revanche.", min = 0, max = 200) public static double revanche_decolar_altura = 24.0;
    @V(value = "Revanche começa quando estão a até este múltiplo do alcance de agarrar.", min = 0, max = 20) public static double revanche_alcance_mult = 3.0;
    @V(value = "Altura das nuvens (Overworld) para onde sobem para o duelo.", min = 0, max = 400) public static double subida_nuvens = 192.0;
    @V(value = "Fora do Overworld: blocos acima do chão para onde sobem.", min = 0, max = 400) public static double subida_outros_mundos = 90.0;
    @V(value = "Variação aleatória da altura do duelo (de -25 até este número -25).", min = 0, max = 400) public static int subida_variacao = 60;
    @V(value = "Altura mínima do duelo acima do chão.", min = 0, max = 400) public static double subida_min_sobre_chao = 40.0;
    @V(value = "Durante a subida, nunca abaixo desta altura acima do chão.", min = 0, max = 400) public static double subida_min_durante = 30.0;
    @V(value = "Velocidade do giro circulando (radianos por tick).", min = 0, max = 1) public static float circular_velocidade = 0.028f;
    @V(value = "Subida circulando: velocidade máxima (blocos por tick).", min = 0, max = 5) public static double subida_velocidade_max = 0.45;
    @V(value = "Subida circulando: impulso a mais enquanto falta subir.", min = 0, max = 5) public static double subida_impulso = 0.08;
    @V(value = "Ticks mínimos circulando antes da investida.", min = 0, max = 10000) public static int circular_min = 100;
    @V(value = "Ticks máximos circulando (investem mesmo sem chegar ao topo).", min = 0, max = 100000) public static int circular_max = 1400;
    @V(value = "Ticks da investida depois de circular.", min = 1, max = 400) public static int investida_duracao = 26;
    @V(value = "Ticks da investida quando um ataca o outro direto no ar.", min = 1, max = 400) public static int investida_direta_duracao = 14;
    @V(value = "Ticks máximos travados antes de se soltarem sozinhos.", min = 1, max = 100000) public static int agarrao_duracao_max = 600;
    @V(value = "Velocidade do giro travados (radianos por tick).", min = 0, max = 2) public static float giro_velocidade = 0.1f;
    @V(value = "Travados: velocidade de queda inicial (blocos por tick).", min = 0, max = 5) public static double queda_inicial = 0.12;
    @V(value = "Travados: aceleração da queda por tick.", min = 0, max = 1) public static double queda_aceleracao = 0.012;
    @V(value = "Travados: velocidade máxima de queda.", min = 0, max = 5) public static double queda_max = 0.55;
    @V(value = "Blocos acima do chão (mais a altura do dragão) em que tentam se soltar antes da queda.", min = 0, max = 200) public static double chao_margem_soltar = 14.0;
    @V(value = "Chance de se soltarem quando o chão se aproxima (senão os dois caem).", min = 0, max = 1) public static float chao_soltar_chance = 0.85f;
    @V(value = "Blocos acima do chão em que os dois batem juntos.", min = 0, max = 50) public static double chao_margem_bater = 2.0;
    @V(value = "Firmeza perdida por segundo travados.", min = 0, max = 100) public static float cansaco_por_segundo = 1.0f;
    @V(value = "Firmeza perdida a mais por segundo com estamina abaixo de 10.", min = 0, max = 100) public static float cansaco_sem_folego = 5.0f;
    @V(value = "Sem montador: chance por segundo de morder no agarrão.", min = 0, max = 1) public static float ia_morder_chance = 0.55f;
    @V(value = "Sem montador: tenta soltar abaixo desta fração da vida.", min = 0, max = 1) public static float ia_soltar_vida = 0.35f;
    @V(value = "Chance por segundo de jogar fora um montador sem sela.", min = 0, max = 1) public static float derrubar_montador_chance = 0.08f;
    @V(value = "Chance a mais quando o dragão foi mordido naquele segundo.", min = 0, max = 1) public static float derrubar_montador_mordido = 0.07f;
    @V(value = "Abaixo desta fração da vida o dragão perde o agarrão e cai.", min = 0, max = 1) public static float desiste_vida = 0.15f;
    @V(value = "Chance por segundo de se separarem quando alguém tenta soltar: base.", min = 0, max = 1) public static float separar_chance_base = 0.1f;
    @V(value = "Chance a mais por dragão tentando soltar.", min = 0, max = 1) public static float separar_chance_por_quem_solta = 0.15f;
    @V(value = "Chance a mais: diferença de firmeza dividida por este número.", min = 1, max = 100000) public static float separar_chance_firmeza_div = 300.0f;
    @V(value = "Estamina gasta por mordida no agarrão.", min = 0, max = 100) public static float mordida_estamina = 3.0f;
    @V(value = "Ticks entre mordidas no agarrão.", min = 0, max = 400) public static int mordida_recarga = 16;
    @V(value = "Firmeza que uma mordida tira do outro: mínimo.", min = 0, max = 100) public static float mordida_afrouxa_min = 2.0f;
    @V(value = "Firmeza que uma mordida tira do outro: base.", min = 0, max = 100) public static float mordida_afrouxa_base = 5.0f;
    @V(value = "Firmeza que uma mordida tira: a mais pela razão de tamanho mordedor/mordido.", min = 0, max = 100) public static float mordida_afrouxa_tamanho = 2.5f;
    @V(value = "Terceiro dragão agarrado: firmeza que cada mordida tira, base.", min = 0, max = 100) public static float terceiro_afrouxa_base = 4.0f;
    @V(value = "Terceiro dragão: a mais pela razão de tamanho.", min = 0, max = 100) public static float terceiro_afrouxa_tamanho = 2.0f;
    @V(value = "Terceiro dragão: ticks entre mordidas.", min = 0, max = 400) public static int terceiro_recarga = 20;
    @V(value = "Terceiro dragão sem montador: chance de morder quando pode.", min = 0, max = 1) public static float terceiro_ia_morder_chance = 0.6f;
    @V(value = "Um dragão se agarra como terceiro a até este múltiplo do alcance.", min = 0, max = 20) public static double terceiro_alcance_mult = 1.5;
    @V(value = "Sem montador, brigando no ar: a cada meio segundo, 1 chance em N de agarrar.", min = 1, max = 1000) public static int ia_agarrar_chance = 3;
    @V(value = "Experiência de um dragão de estágio 5 morto (os mais novos dão bem menos: cresce ao cubo do estágio).", min = 0, max = 1000000) public static double xp_morte_adulto = 12000.0;
    @V(value = "Ticks máximos caindo derrubado do céu.", min = 0, max = 100000) public static int queda_derrubado_max = 600;
    @S(value = "par", desc = "Par de dragões (formado pelo rugido 2): chamado à distância, ajuda na briga e o mais novo seguindo o mais velho.")
    @V(value = "Ticks até o primeiro chamado depois que o dragão carrega: mínimo.", min = 0, max = 1000000) public static int par_chamado_primeiro_min = 2400;
    @V(value = "Ticks até o primeiro chamado: variação aleatória a mais.", min = 0, max = 1000000) public static int par_chamado_primeiro_variacao = 4800;
    @V(value = "Ticks entre chamados: mínimo.", min = 0, max = 1000000) public static int par_chamado_intervalo_min = 3600;
    @V(value = "Ticks entre chamados: variação aleatória a mais.", min = 0, max = 1000000) public static int par_chamado_intervalo_variacao = 6000;
    @V(value = "Só se chamam quando estão mais longe que isto.", min = 0, max = 1000) public static double par_chamado_distancia_min = 24.0;
    @V(value = "Segundos até o outro responder ao chamado.", min = 0, max = 20) public static float par_resposta_atraso = 1.2f;
    @V(value = "Ticks em que um golpe recebido de outro dragão ainda conta como briga.", min = 0, max = 10000) public static int par_briga_lembra = 200;
    @V(value = "Ajuda na briga: voa até o inimigo quando está mais longe que isto (mais a largura do dragão).", min = 0, max = 1000) public static double par_briga_voar_distancia = 32.0;
    @V(value = "Ajuda na briga: chega voando a esta altura acima do inimigo.", min = 0, max = 100) public static double par_briga_voar_altura = 6.0;
    @V(value = "Ajuda na briga: entra no agarrão do parceiro quando está a menos disto vezes o alcance do agarrão.", min = 0, max = 20) public static double par_briga_juntar_alcance = 3.0;
    @V(value = "Ajuda na briga: velocidade máxima (blocos por tick) voando direto até o agarrão do parceiro.", min = 0, max = 5) public static double par_briga_aproximar = 1.4;
    @V(value = "Mais novo seguindo o mais velho: blocos de folga somados às larguras dos dois.", min = 0, max = 100) public static double segue_folga = 4.0;
    @V(value = "Mais novo seguindo: levanta voo para alcançar quando o mais velho está mais longe que isto.", min = 0, max = 1000) public static double segue_voar_distancia = 40.0;
    @V(value = "Mais novo seguindo: corre quando está mais longe que a folga mais isto.", min = 0, max = 1000) public static double segue_correr_distancia = 12.0;
    @V(value = "Mais novo seguindo no ar: impulso extra máximo por tick para alcançar o mais velho (blocos).", min = 0, max = 3) public static double segue_alcance_extra = 0.6;
    @V(value = "Espaço entre os dois: se afastam quando ficam mais perto que isto vezes a soma das meias larguras.", min = 0, max = 3) public static double par_espaco = 1.0;
    @V(value = "Ticks em que o par ainda pede carinho junto depois que o primeiro pediu.", min = 0, max = 10000) public static int carinho_par_janela = 200;
    @S(value = "voo_montado", desc = "Voo do dragão montado (roda no jogo de quem monta). Velocidades em blocos por tick; 'cruzeiro' é a velocidade normal com W.")
    @V(value = "Cruzeiro: multiplica a velocidade de movimento do dragão.", min = 0, max = 50) public static double voo_cruzeiro_base = 5.2;
    @V(value = "Cruzeiro: a mais para os dragões mais rápidos da espécie (de 0 até isto).", min = 0, max = 50) public static double voo_cruzeiro_bonus = 1.5;
    @V(value = "Espaço (impulso): velocidade ganha por tick, em fração do cruzeiro.", min = 0, max = 1) public static double voo_impulso = 0.07;
    @V(value = "W: velocidade ganha por tick até o cruzeiro, em fração do cruzeiro.", min = 0, max = 1) public static double voo_acelerar_w = 0.03;
    @V(value = "Descendo: velocidade ganha por tick (fração do cruzeiro, vezes a inclinação).", min = 0, max = 1) public static double voo_ganho_mergulho = 0.025;
    @V(value = "Subindo: velocidade perdida por tick (fração do cruzeiro, vezes a inclinação).", min = 0, max = 1) public static double voo_perda_subida = 0.012;
    @V(value = "Curva acima do cruzeiro: velocidade perdida por grau virado.", min = 0, max = 1) public static double voo_perda_curva = 0.004;
    @V(value = "Freio (S ou Shift): velocidade perdida por tick, em fração do cruzeiro.", min = 0, max = 1) public static double voo_freio = 0.06;
    @V(value = "Graus por tick que o nariz acompanha a câmera (menor = mais lento para mergulhar).", min = 0.1, max = 90) public static float voo_giro_nariz = 6.0f;
    @V(value = "Velocidade mínima sem frear, em fração do cruzeiro.", min = 0, max = 5) public static double voo_velocidade_min = 0.2;
    @V(value = "Velocidade máxima, em fração do cruzeiro.", min = 0, max = 10) public static double voo_velocidade_max = 1.6;
    @V(value = "Velocidade máxima de subida, em fração do cruzeiro.", min = 0, max = 5) public static double voo_subida_max = 0.75;
    @V(value = "A/D voando: deslocamento para o lado, em fração do cruzeiro.", min = 0, max = 5) public static double voo_lateral = 0.25;
    @V(value = "Quanto a velocidade real se aproxima da desejada por tick (maior = mais seco).", min = 0.01, max = 1) public static double voo_resposta = 0.15;
    @V(value = "Ticks de impulso com estamina cheia.", min = 1, max = 100000) public static float voo_estamina_impulso = 70.0f;
    @V(value = "Ticks planando para recuperar a estamina toda.", min = 1, max = 100000) public static float voo_estamina_planando = 120.0f;
    @V(value = "Ticks voando sem impulso (e sem planar) para recuperar a estamina toda.", min = 1, max = 100000) public static float voo_estamina_outros = 200.0f;
    @S(value = "vinculo", desc = "Vínculo com o dono, de -100 a 100. Faixas: ódio abaixo de -60, antipatia abaixo de -20, carinho acima de 40, amor acima de 80.")
    @V(value = "Vínculo de um dragão com um dono novo.", min = -100, max = 100) public static float vinculo_inicial = 20.0f;
    @V(value = "Abaixo disto: ódio (sai do ninho, desobedece muito).", min = -100, max = 100) public static float vinculo_faixa_odio = -60.0f;
    @V(value = "Abaixo disto: antipatia.", min = -100, max = 100) public static float vinculo_faixa_antipatia = -20.0f;
    @V(value = "Acima disto: carinho (pede carinho sozinho).", min = -100, max = 100) public static float vinculo_faixa_carinho = 40.0f;
    @V(value = "Acima disto: amor.", min = -100, max = 100) public static float vinculo_faixa_amor = 80.0f;
    @V(value = "Chance de desobedecer uma ordem com ódio.", min = 0, max = 1) public static float desobedece_odio = 0.6f;
    @V(value = "Chance de desobedecer uma ordem com antipatia.", min = 0, max = 1) public static float desobedece_antipatia = 0.25f;
    @V(value = "Vínculo ganho com carinho quando ele pediu.", min = -100, max = 100) public static float carinho_pedido = 5.0f;
    @V(value = "Vínculo ganho com carinho (uma vez por minuto).", min = -100, max = 100) public static float carinho_normal = 3.0f;
    @V(value = "Vínculo ganho com carinho repetido dentro do mesmo minuto.", min = -100, max = 100) public static float carinho_repetido = 0.3f;
    @V(value = "Vínculo ganho comendo da mão do dono com fome abaixo de 50.", min = -100, max = 100) public static float comida_com_fome = 3.0f;
    @V(value = "Vínculo ganho comendo da mão do dono sem fome.", min = -100, max = 100) public static float comida_sem_fome = 1.5f;
    @V(value = "Vínculo perdido quando acordado (uma vez a cada 2 minutos).", min = -100, max = 100) public static float acordado = -2.0f;
    @V(value = "Vínculo perdido numa queda forte com o dono montado.", min = -100, max = 100) public static float queda_forte = -3.0f;
    @V(value = "Vínculo ganho por minuto voando com o dono.", min = -100, max = 100) public static float voo_montado = 0.5f;
    @V(value = "Vínculo perdido quando o dono o leva a menos de 25% da vida (uma vez a cada 30 s).", min = -100, max = 100) public static float vida_critica = -5.0f;
    @V(value = "Vínculo perdido por minuto com fome zerada.", min = -100, max = 100) public static float passando_fome = -1.0f;
    @V(value = "Vínculo ganho a cada 5 minutos pelo ouro e prata perto do ninho: máximo.", min = -100, max = 100) public static float metal_no_ninho_max = 3.0f;
    @V(value = "Vínculo ganho por bloco de ouro e prata perto do ninho.", min = -100, max = 100) public static float metal_no_ninho_por_bloco = 0.15f;
    @V(value = "Vínculo perdido quando o dono bate nele.", min = -100, max = 100) public static float golpe_do_dono = -4.0f;
    @V(value = "Vínculo ganho por presa caçada com o dono a menos de 32 blocos.", min = -100, max = 100) public static float caca_com_dono_perto = 1.0f;
    @S(value = "territorio_e_comida", desc = "Dragões selvagens disputando território, e a comida que faz o dragão crescer (pontos de comida por dia).")
    @V(value = "Selvagens só disputam território a partir deste estágio.", min = 1, max = 6) public static int territorio_estagio_min = 3;
    @V(value = "Ticks entre um desafio e outro do mesmo dragão.", min = 0, max = 1000000) public static int territorio_intervalo = 600;
    @V(value = "Raio em que um selvagem nota outro dragão: base.", min = 0, max = 1000) public static double territorio_raio_base = 40.0;
    @V(value = "Raio: a mais por ponto de tamanho.", min = 0, max = 100) public static double territorio_raio_por_tamanho = 4.0;
    @V(value = "Foge de quem for este tanto maior.", min = 0, max = 20) public static float territorio_foge_razao = 1.7f;
    @V(value = "Ticks fugindo de um dragão muito maior.", min = 0, max = 100000) public static int territorio_foge_ticks = 300;
    @V(value = "Só desafia quem tiver pelo menos esta fração do seu tamanho.", min = 0, max = 10) public static float territorio_duelo_razao_min = 0.6f;
    @V(value = "Só desafia quem estiver a menos disto.", min = 0, max = 1000) public static double territorio_duelo_distancia = 40.0;
    @V(value = "Chance de desafiar quando pode.", min = 0, max = 1) public static float territorio_duelo_chance = 0.6f;
    @V(value = "Selvagem ajuda o par domesticado até esta distância.", min = 0, max = 1000) public static double selvagem_ajuda_distancia = 96.0;
    @V(value = "Comida necessária por dia de jogo: base (pontos).", min = 0, max = 1000) public static double comida_por_dia_base = 4.0;
    @V(value = "Comida por dia: a mais é a idade em dias elevada a 1,5 dividida por este número.", min = 0.1, max = 1000) public static double comida_por_dia_divisor = 8.0;
    @V(value = "Pontos da carne assada no fogo do dragão.", min = 0, max = 1000) public static int comida_assada = 20;
    @V(value = "Pontos da ração de dragão.", min = 0, max = 1000) public static int comida_racao = 10;
    @V(value = "Pontos da comida favorita.", min = 0, max = 1000) public static int comida_favorita = 5;
    @V(value = "Pontos de outra comida.", min = 0, max = 1000) public static int comida_comum = 1;
    @V(value = "Dias de crescimento em dobro guardados no máximo (cada assado dá um).", min = 0, max = 100) public static int comida_dias_bonus_max = 4;
    @V(value = "Vínculo ganho com a comida favorita.", min = -100, max = 100) public static float comida_vinculo_favorita = 1.5f;
    @V(value = "Vida curada por bocado: máximo.", min = 0, max = 1000) public static float comida_cura_max = 10.0f;
    @V(value = "Pontos de uma presa favorita caçada.", min = 0, max = 1000) public static int caca_favorita = 10;
    @V(value = "Pontos de outra presa caçada.", min = 0, max = 1000) public static int caca_comum = 5;
    @S(value = "par_carinho_2", desc = "Carinho entre o par: a cabeçada de gato e, com tamanhos parecidos, esfregar o pescoço andando.")
    @V(value = "Ticks até a primeira cabeçada depois que o dragão carrega: mínimo.", min = 0, max = 1000000) public static int cabecada_primeira = 600;
    @V(value = "Ticks entre cabeçadas do par: mínimo.", min = 0, max = 1000000) public static int cabecada_intervalo_min = 2400;
    @V(value = "Ticks entre cabeçadas: variação aleatória a mais.", min = 0, max = 1000000) public static int cabecada_intervalo_variacao = 3600;
    @V(value = "Só vai até o parceiro se ele estiver a menos disto (mais a largura do dragão).", min = 0, max = 1000) public static double cabecada_distancia = 20.0;
    @V(value = "Esfregam o pescoço andando quando o maior tem no máximo este tanto do tamanho do menor; senão é só a cabeçada.", min = 1, max = 10) public static float cabecada_esfregar_razao = 1.25f;
    @V(value = "Velocidade andando enquanto esfregam o pescoço.", min = 0, max = 3) public static double cabecada_esfregar_velocidade = 0.45;
    @V(value = "Ticks que ficam parados rosto com rosto depois da cabeçada.", min = 0, max = 1000) public static int cabecada_parados = 30;
    @S(value = "par_sono", desc = "O par dormindo junto: quem é menor (ou, do mesmo tamanho, um deles) levanta, vai até o outro e dorme nas costas dele ou encostado nele.")
    @V(value = "Só vai dormir junto se o parceiro estiver dormindo a menos disto.", min = 0, max = 256) public static double sono_juntar_distancia = 32.0;
    @V(value = "Só o menor dorme nas costas do outro, e quando o outro tem no máximo este tanto do seu tamanho; maior que isso, dorme encostado do lado.", min = 1, max = 10) public static float sono_em_cima_max = 1.6f;
    @V(value = "Altura nas costas do outro, em parte da altura do outro (0,5 = metade).", min = 0, max = 2) public static double sono_altura_costas = 0.5;
    @V(value = "Encostado do lado: distância entre os dois, em parte da soma das larguras (menor = mais colados).", min = 0, max = 2) public static double sono_lado_encosto = 0.4;
    @V(value = "Ticks andando até o parceiro antes de desistir e dormir onde está.", min = 20, max = 100000) public static int sono_desistir = 600;
    @V(value = "Ticks de espera depois de desistir ou de acordar até tentar de novo.", min = 0, max = 1000000) public static int sono_espera = 1200;
    @V(value = "Quando dá dos dois jeitos: chance (0 a 1) de o menor deitar nas costas do outro em vez de do lado.", min = 0, max = 1) public static double sono_em_cima_chance = 0.5;
    @V(value = "Mesmo tamanho (o maior tem no máximo este tanto do menor): dormem só de lado, ninguém em cima.", min = 1, max = 3) public static float sono_mesmo_tamanho = 1.1f;
    @S(value = "danca_aerea_4", desc = "A dança aérea do par: espiral subindo, voo espelhado, mergulho juntos, a passagem rente com a virada, garras presas girando devagar, soltam e voam espelhados mais um pouco.")
    @V(value = "Ticks entre danças: mínimo.", min = 0, max = 10000000) public static int danca_intervalo_min = 2400;
    @V(value = "Ticks entre danças: variação aleatória a mais.", min = 0, max = 10000000) public static int danca_intervalo_variacao = 3600;
    @V(value = "Só começa se os dois estiverem a menos disto (e um deles já voando).", min = 0, max = 256) public static double danca_distancia = 48.0;
    @V(value = "Altura mínima sobre o chão: o mergulho para e as garras soltam antes de chegar nela.", min = 0, max = 200) public static int danca_altura_min = 30;
    @V(value = "Velocidade no caminho da dança (blocos por tick).", min = 0.05, max = 3) public static double danca_velocidade = 0.9;
    @V(value = "Raio da espiral além do tamanho deles.", min = 0, max = 100) public static double danca_raio = 6.0;
    @V(value = "Ticks da subida em espiral.", min = 0, max = 10000) public static int danca_espiral = 200;
    @V(value = "Altura acima do chão onde a dança acontece (a espiral sobe ou desce até ela).", min = 10, max = 300) public static double danca_altura = 80.0;
    @V(value = "Ticks até a primeira dança depois que o dragão carrega: mínimo (mais uma variação aleatória do mesmo tanto).", min = 0, max = 1000000) public static int danca_primeira = 600;
    @V(value = "Chance (0 a 1) de, depois do mergulho, planarem com as pontas das asas encostadas antes da passagem.", min = 0, max = 1) public static double danca_pontas_chance = 0.5;
    @V(value = "Ticks planando com as pontas das asas encostadas.", min = 0, max = 10000) public static int danca_pontas = 160;
    @V(value = "Meia envergadura (asa aberta planando), em unidades do modelo; as pontas se tocam com a soma das duas.", min = 1, max = 200) public static double danca_envergadura = 55.0;
    @V(value = "Graus que a dupla vira por tick voando junta (faz um círculo largo).", min = 0, max = 10) public static double danca_curva = 1.2;
    @V(value = "Ticks de voo espelhado depois da espiral.", min = 0, max = 10000) public static int danca_espelho = 200;
    @V(value = "Ticks do mergulho juntos.", min = 0, max = 10000) public static int danca_mergulho = 60;
    @V(value = "Ticks com as garras presas.", min = 20, max = 10000) public static int danca_agarrado = 160;
    @V(value = "Ticks para uma volta inteira girando com as garras presas (maior = mais devagar).", min = 20, max = 10000) public static int danca_giro_volta = 320;
    @V(value = "Blocos que descem por tick com as garras presas.", min = 0, max = 1) public static double danca_agarrado_queda = 0.05;
    @V(value = "Blocos por tick que andam para a frente com as garras presas (para não ficarem parados no ar).", min = 0, max = 2) public static double danca_agarrado_frente = 0.3;
    @V(value = "Ticks de cada vez no revezamento: um bate as asas enquanto o outro plana.", min = 10, max = 1000) public static int danca_bater_planar = 40;
    @V(value = "Distância entre os dois presos, em parte da soma das alturas (menor = mais colados).", min = 0.2, max = 2) public static double danca_agarrado_folga = 1.3;
    @V(value = "Ticks de voo espelhado depois de soltar, antes de cada um seguir.", min = 0, max = 10000) public static int danca_espelho_final = 160;
    @V(value = "Voo espelhado: altura das ondas (sobem batendo as asas, descem planando), em blocos.", min = 0, max = 50) public static double danca_onda_altura = 12.0;
    @V(value = "Voo espelhado: ticks de cada onda (subida e descida).", min = 40, max = 2000) public static int danca_onda_ticks = 200;
    @S(value = "pairar_2", desc = "Dragões nunca ficam parados no ar sozinhos: só o jogador faz eles pairarem (montado, flauta). Parado no alto por um tempo, ele volta a voar para a frente; voando sozinho também nunca desacelera até parar.")
    @V(value = "Altura sobre o chão a partir da qual a regra vale (mais baixo é pouso ou decolagem).", min = 0, max = 64) public static double pairar_altura = 6.0;
    @V(value = "Ticks parado no ar antes de voltar a voar.", min = 1, max = 1000) public static int pairar_maximo = 10;
    @V(value = "Voando sozinho: velocidade mínima (blocos por tick); mais devagar que isto ele acelera e segue em frente.", min = 0, max = 2) public static double pairar_velocidade_min = 0.4;
    @V(value = "Voando sozinho: velocidade mínima a mais por tamanho do dragão (os grandes cruzam mais rápido).", min = 0, max = 1) public static double pairar_velocidade_por_tamanho = 0.04;
    @V(value = "Ticks devagar demais no ar antes de seguir em frente.", min = 1, max = 1000) public static int pairar_lento_ticks = 6;
    @S(value = "par_caminhos", desc = "Cada um do par anda pelo seu caminho; só de vez em quando o mais novo acompanha o mais velho, e eles nunca andam colados.")
    @V(value = "Distância mínima entre os dois andando, em parte da soma das meias larguras.", min = 0, max = 10) public static double par_distancia_min = 2.0;
    @V(value = "Acompanhando: blocos de folga somados às larguras dos dois.", min = 0, max = 100) public static double segue_distancia_folga = 10.0;
    @V(value = "Ticks acompanhando o outro de cada vez: mínimo.", min = 20, max = 1000000) public static int segue_vez_min = 400;
    @V(value = "Ticks acompanhando: variação aleatória a mais.", min = 0, max = 1000000) public static int segue_vez_variacao = 600;
    @V(value = "Ticks cada um no seu caminho entre uma vez e outra: mínimo.", min = 0, max = 1000000) public static int segue_pausa_min = 2400;
    @V(value = "Ticks cada um no seu caminho: variação aleatória a mais.", min = 0, max = 1000000) public static int segue_pausa_variacao = 3600;
    @V(value = "Mais longe que isto um do outro, o mais novo volta para perto sempre.", min = 8, max = 1000) public static double segue_longe = 64.0;
    @S(value = "carinho_pedir", desc = "De quanto em quanto tempo ele vai até o dono pedir carinho.")
    @V(value = "Ticks até o primeiro pedido depois que o dragão carrega: mínimo (mais uma variação do mesmo tanto).", min = 0, max = 1000000) public static int carinho_pedir_primeiro = 6000;
    @V(value = "Ticks entre pedidos: mínimo (mais uma variação do mesmo tanto).", min = 0, max = 1000000) public static int carinho_pedir_intervalo = 12000;
    @S(value = "vagar", desc = "Para onde ele vai sozinho (no lugar do vagar do Ice and Fire): um lugar aberto e plano, tão longe quanto o tamanho dele leva. Filhote anda por perto; um enorme pode ir bem longe e depois voltar para casa. Longe, ou com mato fechado no caminho, vai voando.")
    @V(value = "Ticks em média entre um passeio e outro (chance de 1 em tanto a cada tick parado).", min = 1, max = 100000) public static int vagar_pausa = 300;
    @V(value = "Distância mínima do passeio (blocos), para o menor filhote.", min = 1, max = 1000) public static double vagar_raio_min = 8.0;
    @V(value = "Blocos a mais de distância por unidade de tamanho do dragão.", min = 0, max = 1000) public static double vagar_raio_por_tamanho = 24.0;
    @V(value = "Até esta distância (blocos) vai andando; mais longe vai voando (se puder voar).", min = 0, max = 1000) public static double vagar_andar_ate = 40.0;
    @V(value = "Ticks no máximo andando até o destino.", min = 20, max = 100000) public static int vagar_tempo_andando = 1200;
    @V(value = "Ticks no máximo voando até o destino.", min = 20, max = 100000) public static int vagar_tempo_voando = 4800;

    @S(value = "caminho", desc = "Por onde ele anda sozinho: prefere chão plano e aberto, evita onde não cabe (onde teria que quebrar blocos); preso ou na beira de uma queda, abre as asas e desce voando.")
    @V(value = "Desnível máximo (blocos) sob o corpo num ponto do caminho.", min = 0, max = 20) public static int caminho_desnivel = 2;
    @V(value = "Folga (blocos) além do corpo que ele quer livre em volta: tronco, folhas e mato fechado ali contam como lugar apertado.", min = 0, max = 10) public static double caminho_folga = 1.5;
    @V(value = "Quantos dos 12 pontos em volta podem estar fechados e ainda ser lugar aberto.", min = 0, max = 12) public static int caminho_fechado = 3;
    @V(value = "Lugar apertado ou mato fechado no caminho: voa por cima e desce do outro lado (desligado: procura outro lugar a pé).") public static boolean caminho_voar_por_cima = true;
    @V(value = "Ticks parado tentando andar até abrir as asas para sair dali.", min = 20, max = 10000) public static int caminho_preso = 60;
    @V(value = "Caindo de mais alto que isto (blocos), abre as asas e desce voando.", min = 2, max = 100) public static double caminho_queda = 4.0;
    @S(value = "animacao", desc = "Animações por cima do procedural: cauda, pés e asas continuam reagindo ao chão e ao movimento durante qualquer animação.")
    @V(value = "Quanto da cauda vem da animação (0 a 1); o resto é a cauda viva (balanço e peso).", min = 0, max = 1) public static double anim_cauda_clip = 0.7;

    @S(value = "par_chamado", desc = "Passar pelo parceiro montado e dar o rugido suave (tecla 2): ele vem junto por um tempo.")
    @V(value = "Ticks que o parceiro segue depois de chamado (20 = 1 s).", min = 100, max = 24000) public static int par_chamado_tempo = 1200;
    @V(value = "Distância máxima (blocos) do parceiro para ele ser chamado.", min = 4, max = 128) public static double par_chamado_raio = 32.0;

    @S(value = "chefes", desc = "Monstros grandes como chefes (estilo Dragon's Dogma): barra de vida e de atordoamento, pontos fracos, atordoar e derrubar, fúria com pouca vida. Valem para o Ciclope e para os dragões a partir do estágio abaixo.")
    @V(value = "Ligado: dragões e Ciclope viram chefes (barras, pontos fracos, escalada).") public static boolean chefes_ligado = true;
    @V(value = "Estágio mínimo do dragão para ser chefe (e dar para escalar).", min = 1, max = 5) public static int chefe_dragao_estagio = 3;
    @V(value = "Atordoamento: a barra enche com esta fração da vida máxima em dano (0,35 = 35% da vida em golpes comuns).", min = 0.02, max = 5) public static double chefe_atordoar_fracao = 0.35;
    @V(value = "Atordoamento: segundos sem levar golpe até a barra começar a esvaziar.", min = 0, max = 60) public static double chefe_atordoar_espera = 4.0;
    @V(value = "Atordoamento: quanto esvazia por segundo (fração da barra).", min = 0, max = 1) public static double chefe_atordoar_esvazia = 0.06;
    @V(value = "Um golpe só que enche esta fração da barra faz o chefe cambalear (1,2 s parado).", min = 0.01, max = 1) public static double chefe_cambalear_golpe = 0.18;
    @V(value = "Segundos caído quando a barra enche (o Ciclope senta no chão; o dragão cai, e cai do céu se estiver voando).", min = 0.5, max = 30) public static double chefe_caido_tempo = 5.0;
    @V(value = "Caído: multiplicador do dano nos pontos fracos (exposto).", min = 1, max = 10) public static double chefe_caido_dano = 1.5;
    @V(value = "Fúria: abaixo desta fração da vida o chefe fica mais rápido e bate mais forte.", min = 0, max = 1) public static double chefe_furia_vida = 0.4;
    @V(value = "Fúria: multiplicador do dano que ele causa.", min = 1, max = 5) public static double chefe_furia_dano = 1.25;
    @V(value = "Fúria: velocidade a mais (0,2 = +20%).", min = 0, max = 2) public static double chefe_furia_velocidade = 0.2;
    @V(value = "Distância (blocos) em que a barra do chefe aparece para quem lutou com ele.", min = 8, max = 256) public static double chefe_barra_alcance = 48.0;
    @V(value = "Segundos que a barra continua para quem bateu nele ou foi alvo dele.", min = 1, max = 600) public static double chefe_barra_lembra = 30.0;
    @V(value = "Ciclope: tamanho no jogo (1 = a altura da caixa de colisão do Ice and Fire).", min = 0.2, max = 5) public static double ciclope_tamanho = 1.0;

    @S(value = "escalada_2", desc = "Agarrar e escalar chefes (tecla G perto de uma parte que você alcança): anda pela superfície do corpo com W A S D (para onde você olha), golpeia com o botão de ataque, pula fora com ESPAÇO. Quando ele se sacode, clique rápido até vencer; enquanto não vence, o fôlego (a barra larga acima da HUD) se gasta e no fim ele te joga. Caindo, rola ao tocar o chão e leva menos dano.")
    @V(value = "Alcance (blocos) para agarrar uma parte do corpo dele.", min = 0.5, max = 10) public static double escalada_alcance = 2.5;
    @V(value = "Altura máxima (blocos acima dos seus pés) da parte que dá para agarrar: não dá para pegar do ar o que está mais alto.", min = 0.5, max = 20) public static double escalada_altura_entrada = 3.0;
    @V(value = "Velocidade escalando (blocos por segundo).", min = 0.2, max = 20) public static double escalada_velocidade = 2.0;
    @V(value = "Fôlego máximo.", min = 10, max = 1000) public static double escalada_folego = 100.0;
    @V(value = "Fôlego gasto por segundo só pendurado.", min = 0, max = 100) public static double escalada_gasto = 1.6;
    @V(value = "Fôlego gasto por segundo enquanto ele se sacode e você ainda não venceu.", min = 0, max = 200) public static double escalada_gasto_segurar = 14.0;
    @V(value = "Cliques para vencer uma sacudida.", min = 1, max = 100) public static int escalada_cliques = 10;
    @V(value = "Fôlego gasto por golpe dado escalando.", min = 0, max = 100) public static double escalada_gasto_golpe = 4.0;
    @V(value = "Fôlego recuperado por segundo no chão (aos poucos).", min = 0, max = 500) public static double escalada_recupera = 8.0;
    @V(value = "Segundos com alguém escalando até ele se sacudir pela primeira vez.", min = 0.5, max = 60) public static double escalada_sacudir_primeiro = 6.0;
    @V(value = "Segundos entre sacudidas (mais um sorteio de até metade disso).", min = 1, max = 120) public static double escalada_sacudir_intervalo = 10.0;
    @V(value = "Segundos de cada sacudida.", min = 0.3, max = 10) public static double escalada_sacudir_tempo = 3.5;
    @V(value = "Golpe escalando: multiplicador do dano do jogador.", min = 0, max = 10) public static double escalada_dano = 1.0;
    @V(value = "Caindo de um chefe: o dano da queda é multiplicado por isto ao rolar no chão.", min = 0, max = 1) public static double escalada_rolar_dano = 0.4;
    @V(value = "Estágio mínimo do dragão para dar para escalar (abaixo do estágio de chefe, sem barras nem atordoamento).", min = 1, max = 5) public static int escalada_dragao_estagio = 2;
    @V(value = "Fôlego: multiplicador do gasto enquanto o monstro corre (balança muito).", min = 1, max = 10) public static double escalada_gasto_corrida = 2.5;
    @V(value = "Dragão: irritação por golpe de quem está nele (1 = ele se sacode para tirar a pessoa).", min = 0, max = 1) public static double dragao_irritacao_golpe = 0.15;
    @V(value = "Dragão: irritação a mais pelo dano: a fração da vida dele que o golpe tirou, vezes este número.", min = 0, max = 100) public static double dragao_irritacao_dano = 12.0;
    @V(value = "Dragão: irritação que passa por segundo sem ser machucado.", min = 0, max = 1) public static double dragao_irritacao_passa = 0.03;
    @V(value = "Dragão: irritação a partir da qual ele procura quem o machuca (vira a cabeça e rosna).", min = 0, max = 1) public static double dragao_irritacao_olhar = 0.2;
    @V(value = "Dragão: irritação a partir da qual ele se mexe incomodado (uma sacudida curta).", min = 0, max = 1) public static double dragao_irritacao_incomodo = 0.5;
    @V(value = "Dragão: quanto mais irritável é um filhote (estágio 1) que um ancião (estágio 5), que é mais paciente.", min = 0, max = 2) public static double dragao_irritacao_idade = 0.12;
    @V(value = "Dragões usam sozinhos a rabada (alvo atrás), as asas (vários à frente) e o sacudir (alvo pequeno na boca), além da mordida e do fogo do Ice and Fire.") public static boolean dragao_ia_ataques = true;
    @V(value = "Estágio mínimo do dragão para usar esses golpes sozinho.", min = 1, max = 5) public static int dragao_ia_estagio = 2;
    @V(value = "Espera entre esses golpes, em vezes a recarga do golpe montado.", min = 0.2, max = 20) public static double dragao_ia_intervalo = 2.0;
    @V(value = "Chance de agarrar e sacudir um alvo pequeno ao alcance da boca (a cada tentativa).", min = 0, max = 1) public static double dragao_ia_sacudir_chance = 0.25;

    @S(value = "impacto", desc = "Dano só por impacto: uma parte do corpo de um chefe só machuca quando vem contra você rápido (o movimento dela somado ao seu). Encostar, ficar parado junto da barriga ou da perna, ou ser empurrado devagar não machuca; quem já está encostado é só empurrado, e só leva outro golpe depois de se afastar e ser atingido de novo. As caixas de dano de cada região do corpo podem ser aumentadas ou diminuídas aqui, sem mexer no modelo.")
    @V(value = "Velocidade mínima (blocos por segundo) com que a parte tem que vir contra você para contar como golpe.", min = 0, max = 30) public static double impacto_vel_min = 2.0;
    @V(value = "Ticks (1/20 s) separado da parte até poder levar outro golpe dela.", min = 1, max = 100) public static int impacto_separar = 6;
    @V(value = "Tamanho das caixas de dano da cabeça (1 = o modelo).", min = 0.2, max = 4) public static double hitbox_cabeca = 1.0;
    @V(value = "Tamanho das caixas de dano do tronco e das costas.", min = 0.2, max = 4) public static double hitbox_tronco = 1.0;
    @V(value = "Tamanho das caixas de dano da barriga.", min = 0.2, max = 4) public static double hitbox_barriga = 1.0;
    @V(value = "Tamanho das caixas de dano dos ombros e do peito.", min = 0.2, max = 4) public static double hitbox_ombros = 1.0;
    @V(value = "Tamanho das caixas de dano dos braços.", min = 0.2, max = 4) public static double hitbox_bracos = 1.1;
    @V(value = "Tamanho das caixas de dano dos antebraços e mãos.", min = 0.2, max = 4) public static double hitbox_maos = 1.2;
    @V(value = "Tamanho das caixas de dano das coxas.", min = 0.2, max = 4) public static double hitbox_pernas = 1.0;
    @V(value = "Tamanho das caixas de dano das canelas e pés.", min = 0.2, max = 4) public static double hitbox_pes = 1.15;
    @V(value = "Tamanho das caixas de dano das asas (dragões).", min = 0.2, max = 4) public static double hitbox_asas = 1.0;
    @V(value = "Tamanho das caixas de dano da cauda (dragões).", min = 0.2, max = 4) public static double hitbox_cauda = 1.1;
    @V(value = "Mostrar as caixas do corpo dos chefes no jogo (cada região de uma cor), para ajustar.") public static boolean depuracao_hitboxes = false;

    @S(value = "ciclope", desc = "O Ciclope: lento, forte e perigoso. Golpes próprios (soco, pisão, chute, agarrão) que só acertam onde a mão ou o pé encostam. Couro duro: só ferro para cima atravessa (menos no olho). Joelhos e olho são os pontos fracos.")
    @V(value = "Altura dele (blocos).", min = 4, max = 20) public static double ciclope_altura = 10.0;
    @V(value = "Ritmo dos golpes (1 = a velocidade da animação; menor = mais lento).", min = 0.2, max = 2) public static double ciclope_golpe_ritmo_2 = 1.0;
    @V(value = "Dano de quando ele cai em cima de alguém (o corpo descendo).", min = 0, max = 200) public static double ciclope_queda_dano = 20.0;
    @V(value = "Dano de um braço ou do corpo dele acertando alguém no chão enquanto se sacode.", min = 0, max = 200) public static double ciclope_sacudir_dano = 8.0;
    @V(value = "Dano do soco.", min = 0, max = 200) public static double ciclope_soco_dano = 18.0;
    @V(value = "Dano do pisão (no pé; a onda em volta dá menos).", min = 0, max = 200) public static double ciclope_pisao_dano = 24.0;
    @V(value = "Raio (blocos) da onda do pisão.", min = 0, max = 10) public static double ciclope_pisao_raio = 3.0;
    @V(value = "Dano do chute.", min = 0, max = 200) public static double ciclope_chute_dano = 16.0;
    @V(value = "Dano da mordida (no agarrão).", min = 0, max = 200) public static double ciclope_mordida_dano = 20.0;
    @V(value = "Desgaste extra das armaduras por golpe.", min = 0, max = 20) public static double ciclope_armadura_extra = 3.0;
    @V(value = "Alcance (blocos além da beira dele) para começar um golpe.", min = 0.5, max = 10) public static double ciclope_alcance = 3.0;
    @V(value = "Segundos de espera entre golpes.", min = 0, max = 10) public static double ciclope_espera = 1.5;
    @V(value = "Chance de tentar agarrar em vez de bater (alvos pequenos).", min = 0, max = 1) public static double ciclope_agarrar_chance = 0.25;
    @V(value = "Dano mínimo da arma (ferro = 6) para atravessar o couro.", min = 0, max = 50) public static double ciclope_couro_minimo = 6.0;
    @V(value = "Abaixo disso, o dano no couro é multiplicado por isto.", min = 0, max = 1) public static double ciclope_couro_fraco = 0.08;
    @V(value = "Dano no corpo fora dos pontos fracos (multiplicador na vida).", min = 0, max = 2) public static double ciclope_corpo_vida = 0.2;
    @V(value = "Atordoamento por golpe no corpo (multiplicador).", min = 0, max = 5) public static double ciclope_corpo_atordoa = 1.5;
    @V(value = "Dano no olho (multiplicador; era ciclope_olho_dano, que fica sem uso).", min = 0, max = 10) public static double ciclope_olho_mult = 1.3;
    @V(value = "Dano acumulado no olho para cegá-lo.", min = 1, max = 200) public static double ciclope_olho_cegar = 20.0;
    @V(value = "Atordoamento por golpe (multiplicador geral: menor = menos cambaleio).", min = 0, max = 5) public static double ciclope_atordoar_mult = 0.5;
    @V(value = "Vida de cada joelho (fração da vida máxima dele; era ciclope_joelho_vida, que fica sem uso): o dano ali enche o sangramento até ceder.", min = 0.01, max = 2) public static double ciclope_joelho_resistencia = 0.45;
    @V(value = "Quanto do sangramento do joelho passa por segundo, depois de 5 s sem acertarem ali.", min = 0, max = 1) public static double ciclope_joelho_cura = 0.03;
    @V(value = "Segundos cambaleando depois que o joelho cede (um golpe forte o derruba).", min = 0.5, max = 30) public static double ciclope_joelho_tempo = 6.0;
    @V(value = "Dano mínimo de um golpe forte (para derrubá-lo cambaleando).", min = 0, max = 50) public static double ciclope_golpe_forte = 7.0;
    @V(value = "Força do tremor a cada passo (câmera).", min = 0, max = 5) public static double ciclope_tremor = 1.0;
    @V(value = "Distância (blocos) em que o tremor dos passos é sentido.", min = 0, max = 64) public static double ciclope_tremor_alcance = 24.0;
    @S(value = "ciclope_corpo", desc = "O corpo do Ciclope: peso, inércia e limites. As animações dizem o que ele faz; o procedural adapta o corpo (pés no chão de verdade, balanço, gordura, equilíbrio). Velocidades em blocos por segundo.")
    @V(value = "Velocidade andando (blocos por segundo).", min = 0.2, max = 10) public static double ciclope_andar_vel = 2.0;
    @V(value = "Velocidade correndo (blocos por segundo).", min = 0.5, max = 15) public static double ciclope_correr_vel = 4.2;
    @V(value = "Velocidade na corrida furiosa (blocos por segundo, com pouca vida).", min = 0.5, max = 15) public static double ciclope_furia_vel = 5.2;
    @V(value = "Distância (blocos) do alvo a partir da qual ele corre.", min = 2, max = 64) public static double ciclope_correr_distancia = 12.0;
    @V(value = "Segundos para chegar à velocidade cheia (aceleração).", min = 0.1, max = 10) public static double ciclope_aceleracao = 1.6;
    @V(value = "Segundos para parar de vez quando está correndo (freada).", min = 0.1, max = 10) public static double ciclope_freada = 1.2;
    @V(value = "Virada mais rápida (graus por segundo).", min = 5, max = 360) public static double ciclope_virada = 55.0;
    @V(value = "Ângulo (graus) a partir do qual, parado, ele vira dando passos (giro de 90 ou 180).", min = 20, max = 180) public static double ciclope_giro_minimo = 65.0;
    @V(value = "Inclinação máxima do tronco pelo procedural (graus).", min = 0, max = 60) public static double ciclope_inclinacao_max = 18.0;
    @V(value = "Quanto um pé sobe no máximo para pisar num degrau (blocos).", min = 0, max = 4) public static double ciclope_pe_subir_max = 1.6;
    @V(value = "Pés: o quanto a perna pode girar para assentar a sola no chão (graus).", min = 0, max = 60) public static double ciclope_pe_inclinar_max = 30;
    @V(value = "Quanto o corpo desce no máximo para um pé alcançar o chão mais baixo (blocos).", min = 0, max = 4) public static double ciclope_corpo_descer_max = 1.4;
    @V(value = "Extensão máxima da perna (fração do comprimento esticado).", min = 0.8, max = 1) public static double ciclope_perna_ext_max = 0.97;
    @V(value = "Força dos balanços do corpo (1 = normal).", min = 0, max = 3) public static double ciclope_balanco = 1.0;
    @V(value = "Inércia: quanto as partes ficam para trás e passam do ponto (1 = normal).", min = 0, max = 3) public static double ciclope_inercia = 1.0;
    @V(value = "Gordura: quanto a barriga e o peito balançam (1 = normal).", min = 0, max = 3) public static double ciclope_gordura = 1.0;
    @V(value = "Segundos para o corpo assentar depois de um impacto (mais = balança por mais tempo).", min = 0.3, max = 6) public static double ciclope_assentar = 1.6;
    @V(value = "Dano de quem é atropelado pela corrida.", min = 0, max = 200) public static double ciclope_corrida_dano = 12.0;
    @V(value = "Na corrida furiosa, dano dos braços (multiplica o da corrida).", min = 0, max = 10) public static double ciclope_furia_bracos = 1.8;
    @V(value = "Chance (por golpe escolhido) de rosnar antes de atacar.", min = 0, max = 1) public static double ciclope_rosnar_chance = 0.15;
    @V(value = "Chance de varrer de lado em vez de socar.", min = 0, max = 1) public static double ciclope_varrida_chance = 0.3;
    @V(value = "Pressão: segundos com alguém colado nele até os golpes chegarem ao alcance máximo.", min = 0.5, max = 60) public static double ciclope_pressao_tempo = 6.0;
    @V(value = "Pressão: alcance a mais dos golpes com alguém colado o tempo todo (0,6 = +60%).", min = 0, max = 3) public static double ciclope_pressao_alcance = 0.6;
    @V(value = "Chance (a cada 5 s, sem ninguém colado) de ir atrás de quem o feriu de mais longe.", min = 0, max = 1) public static double ciclope_trocar_alvo = 0.35;
    @V(value = "Dano dos braços e pés ao girar 90/180 graus (multiplicado pela força do impacto).", min = 0, max = 200) public static double ciclope_giro_dano = 10.0;
    @V(value = "Fúria: alcance dos golpes (multiplicador).", min = 1, max = 3) public static double ciclope_furia_alcance = 1.2;
    @V(value = "Fúria: espera entre golpes (multiplicador; menor = mais seguido).", min = 0.05, max = 1) public static double ciclope_furia_espera = 0.35;
    @V(value = "Flechas: quanto maior que o olho é a área que conta como acerto no olho.", min = 1, max = 4) public static double ciclope_olho_mira = 1.6;
    @V(value = "Fúria: segundos de fúria cada vez que o olho é ferido (a fúria por pouca vida continua igual).", min = 0, max = 300) public static double ciclope_olho_furia = 20.0;
    @V(value = "Dano da varrida de lado.", min = 0, max = 200) public static double ciclope_varrida_dano = 16.0;
    @V(value = "Dano da sentada (em quem está perto ou nas costas).", min = 0, max = 200) public static double ciclope_sentada_dano = 22.0;
    @V(value = "Dano de cada mastigada (depois da mordida).", min = 0, max = 200) public static double ciclope_mastigar_dano = 5.0;
    // NUMBERS-END

    // =====================================================================================================
    // o arquivo
    // =====================================================================================================
    public static final ModConfigSpec SPEC;
    private static final Map<Field, ModConfigSpec.ConfigValue<?>> VALUES = new LinkedHashMap<>();

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("IaF Vivo: números de jogo.",
                "Edite e salve: com o jogo aberto o arquivo é relido sozinho (alguns valores só valem para o que começar depois).",
                "Apague uma linha para ela voltar ao padrão. 1 segundo = 20 ticks. Distâncias em blocos, salvo quando dito.",
                "Estágios do Ice and Fire: 1-2 filhote, 3 jovem, 4-5 adulto. 'Tamanho' é a escala do dragão (cresce com a idade).");
        boolean open = false;
        try {
            for (Field f : Num.class.getDeclaredFields()) {
                V v = f.getAnnotation(V.class);
                if (v == null) continue;
                int mod = f.getModifiers();
                if (!Modifier.isStatic(mod) || Modifier.isFinal(mod)) throw new IllegalStateException("Num." + f.getName() + " must be static and not final");
                S s = f.getAnnotation(S.class);
                if (s != null) {
                    if (open) b.pop();
                    b.comment(s.desc()).push(s.value());
                    open = true;
                }
                Class<?> t = f.getType();
                String name = f.getName();
                ModConfigSpec.ConfigValue<?> cv;
                if (t == int.class) {
                    cv = b.comment(v.value() + range(v)).defineInRange(name, f.getInt(null), (int) Math.max(Integer.MIN_VALUE, v.min()), (int) Math.min(Integer.MAX_VALUE, v.max()));
                } else if (t == long.class) {
                    cv = b.comment(v.value() + range(v)).defineInRange(name, f.getLong(null), (long) v.min(), (long) v.max());
                } else if (t == float.class) {
                    cv = b.comment(v.value() + range(v)).defineInRange(name, (double) f.getFloat(null), v.min(), v.max());
                } else if (t == double.class) {
                    cv = b.comment(v.value() + range(v)).defineInRange(name, f.getDouble(null), v.min(), v.max());
                } else if (t == boolean.class) {
                    cv = b.comment(v.value()).define(name, f.getBoolean(null));
                } else if (t == double[].class || t == float[].class || t == int[].class) {
                    List<Double> def = new ArrayList<>();
                    Object arr = f.get(null);
                    int n = java.lang.reflect.Array.getLength(arr);
                    for (int i = 0; i < n; i++) def.add(((Number) java.lang.reflect.Array.get(arr, i)).doubleValue());
                    double lo = v.min(), hi = v.max();
                    cv = b.comment(v.value() + range(v), "Lista de " + n + " valores (um por estágio, do 1 ao " + n + ").")
                            .defineList(name, def, () -> 0.0, o -> o instanceof Number x && x.doubleValue() >= lo && x.doubleValue() <= hi);
                } else {
                    throw new IllegalStateException("Num." + name + ": type " + t + " not supported");
                }
                VALUES.put(f, cv);
            }
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
        if (open) b.pop();
        SPEC = b.build();
    }

    private static String range(V v) {
        boolean lo = v.min() > -1e8, hi = v.max() < 1e8;
        if (!lo && !hi) return "";
        return " (" + (lo ? fmt(v.min()) : "...") + " a " + (hi ? fmt(v.max()) : "...") + ")";
    }
    private static String fmt(double d) { return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d); }

    /** copia o que está no arquivo para os campos */
    static void load() {
        for (Map.Entry<Field, ModConfigSpec.ConfigValue<?>> e : VALUES.entrySet()) {
            Field f = e.getKey();
            Object o = e.getValue().get();
            try {
                Class<?> t = f.getType();
                if (t == int.class) f.setInt(null, ((Number) o).intValue());
                else if (t == long.class) f.setLong(null, ((Number) o).longValue());
                else if (t == float.class) f.setFloat(null, ((Number) o).floatValue());
                else if (t == double.class) f.setDouble(null, ((Number) o).doubleValue());
                else if (t == boolean.class) f.setBoolean(null, (Boolean) o);
                else {
                    List<?> l = (List<?>) o;
                    Object def = f.get(null);
                    int n = java.lang.reflect.Array.getLength(def);
                    if (l.size() != n) continue;          // wrong length: the default stays
                    Object arr = java.lang.reflect.Array.newInstance(t.getComponentType(), n);
                    for (int i = 0; i < n; i++) {
                        double x = ((Number) l.get(i)).doubleValue();
                        if (t == double[].class) java.lang.reflect.Array.setDouble(arr, i, x);
                        else if (t == float[].class) java.lang.reflect.Array.setFloat(arr, i, (float) x);
                        else java.lang.reflect.Array.setInt(arr, i, (int) Math.round(x));
                    }
                    f.set(null, arr);
                }
            } catch (IllegalAccessException | RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger("iafvivo").warn("[IaF Vivo] numeros: {} could not be read ({}), default kept", f.getName(), ex.toString());
            }
        }
    }

    public static void register(net.neoforged.fml.ModContainer mc, net.neoforged.bus.api.IEventBus bus) {
        mc.registerConfig(ModConfig.Type.COMMON, SPEC, "iafvivo-numeros.toml");
        bus.addListener((ModConfigEvent.Loading e) -> { if (e.getConfig().getSpec() == SPEC) load(); });
        bus.addListener((ModConfigEvent.Reloading e) -> { if (e.getConfig().getSpec() == SPEC) load(); });
    }

    /** o valor do estágio deste dragão (listas de 5: estágio 1 a 5) */
    public static double st(double[] perStage, com.github.alexthe666.iceandfire.entity.EntityDragonBase d) {
        return perStage[Math.max(0, Math.min(perStage.length - 1, d.getDragonStage() - 1))];
    }
}
