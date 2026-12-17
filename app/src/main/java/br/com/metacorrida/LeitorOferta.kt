package br.com.metacorrida

/**
 * Lê os textos da tela da 99 e tenta achar uma oferta de corrida:
 * valor (R$), distâncias (km / m) e tempos (min).
 * Não depende do Android, para poder ser testado fora do celular.
 */
data class Oferta(
    val valor: Double,
    val kmTotal: Double,
    val minutos: Int?,     // soma dos minutos mostrados (busca + viagem), se a tela mostrar
    val assinatura: String // usada para não mostrar a mesma oferta duas vezes
)

data class Avaliacao(
    val oferta: Oferta,
    val reaisPorKm: Double,
    val reaisPorHora: Double,
    val minutosEstimados: Double,
    val combustivel: Double,
    val lucro: Double,
    val cor: Cor,
    val motivo: String,
    val depois: String   // como fica a hora quando a corrida terminar
)

/** Situação da hora de trabalho atual (blocos de 60 min contados desde o início da jornada). */
data class HoraAtual(
    val numero: Int,              // 1ª hora, 2ª hora...
    val ganho: Double,            // quanto já entrou nesta hora
    val minutosRestantes: Double, // quanto falta para esta hora acabar
    val ganhoProxima: Double = 0.0, // parte de corridas já aceitas que cai na próxima hora
    val meta: Double = 18.0         // meta DESTA hora (entre o mínimo e o ideal, conforme o atraso do dia)
)

enum class Cor { VERDE, VERMELHO }

enum class Clique { ACEITAR, RECUSAR }

data class Config(
    val metaHoraCorrida: Double = 18.0,  // a partir daqui (R$/h) a bolinha fica VERDE; abaixo, VERMELHA
    val metaHoraDia: Double = 20.0,      // meta média do dia
    val minimoPorKm: Double = 1.80,
    val precoGasolina: Double = 6.50,
    val consumoKmL: Double = 40.0,
    val velocidadeMedia: Double = 25.0,  // km/h, usada quando a tela não mostra minutos
    val minutosExtras: Double = 2.0,     // embarque/desembarque
    val minutosEspera: Double = 5.0,     // tempo parado esperando a próxima chamada
    val metaHoraMax: Double = 20.0       // meta ideal: quando atrasa, a meta da hora sobe até aqui
)

object LeitorOferta {

    // R$ 12,50  |  R$12,50  |  R$ 1.234,56  |  R$ 12
    private val reDinheiro = Regex("""R\s?[${'$'}S]\s*(\d{1,3}(?:\.\d{3})*(?:,\d{1,2})?|\d+(?:,\d{1,2})?)(\s*/\s*km)?""", RegexOption.IGNORE_CASE)
    // 5,3 km | 5.3km | 12 km  (ignora "R$/km")
    private val reKm = Regex("""(?<![\d/])(\d+(?:[.,]\d+)?)\s*km\b""", RegexOption.IGNORE_CASE)
    // 800 m  (metros, não pega "min")
    private val reMetros = Regex("""(?<![\d.,])(\d{2,4})\s*m\b(?!in)""", RegexOption.IGNORE_CASE)
    // 12 min
    private val reMin = Regex("""(?<!\d)(\d{1,3})\s*min""", RegexOption.IGNORE_CASE)
    // "Aceitar por R$ 11,31"  (valor real da corrida nas ofertas com contraproposta)
    private val reAceitarPor = Regex("""aceit\w*\s*por\s*R\s?[${'$'}S]\s*(\d{1,3}(?:\.\d{3})*(?:,\d{1,2})?|\d+(?:,\d{1,2})?)""", RegexOption.IGNORE_CASE)

    // Palavras do botão que você tocou na 99 (o app só LÊ o toque; quem toca é você)
    private val palavrasAceitar = listOf("aceitar", "aceito", "aceite", "confirmar corrida", "accept")
    private val palavrasRecusar = listOf("recusar", "rejeitar", "ignorar", "pular", "dispensar", "não aceitar", "nao aceitar", "reject", "decline", "refuse", "skip", "ignore", "fechar", "close")

    // Palavras que aparecem na 99 depois que a corrida foi aceita (indo buscar / em viagem)
    private val palavrasEmAndamento = listOf(
        "a caminho", "ir até", "ir ate", "buscar passageiro", "indo buscar", "embarque",
        "iniciar corrida", "iniciar viagem", "cheguei", "chegou ao local", "no local",
        "finalizar", "encerrar corrida", "ligar para", "mensagem para", "cancelar corrida")

    fun tipoClique(texto: String): Clique? {
        val t = texto.lowercase()
        if (t.isBlank()) return null
        if (palavrasRecusar.any { t.contains(it) }) return Clique.RECUSAR // vem antes: "não aceitar" contém "aceitar"
        if (palavrasAceitar.any { t.contains(it) }) return Clique.ACEITAR
        return null
    }

    /** A tela da 99 mostra uma corrida em andamento (ou seja, a oferta foi aceita)? */
    fun emAndamento(textos: List<String>): Boolean {
        val t = textos.joinToString(" ").lowercase()
        return palavrasEmAndamento.any { t.contains(it) }
    }

    /** A tela ainda tem botão de aceitar (ou seja, ainda é uma oferta, não a corrida em andamento)? */
    fun temBotaoAceitar(textos: List<String>): Boolean =
        textos.any { val t = it.lowercase(); t.contains("aceit") && !t.contains("aceita ") && !t.contains("aceitou") }

    fun numero(s: String): Double {
        val limpo = if (s.contains(',')) s.replace(".", "").replace(',', '.') else s
        return limpo.toDoubleOrNull() ?: 0.0
    }

    fun ler(textos: List<String>): Oferta? {
        val tudo = textos.joinToString(" \n ")

        // Valores em R$ que não sejam "R$/km"
        val valores = reDinheiro.findAll(tudo)
            .filter { it.groupValues[2].isBlank() }
            .map { numero(it.groupValues[1]) }
            .filter { it in 3.0..400.0 }
            .toList()
        if (valores.isEmpty()) return null
        // Nas corridas "Negocia" há botões de contraproposta (valores maiores).
        // O valor certo é o do botão "Aceitar por R$...". Se existir, usa ele.
        val mAceitar = reAceitarPor.find(tudo)
        val valor = if (mAceitar != null) numero(mAceitar.groupValues[1]) else valores.max()

        var km = reKm.findAll(tudo).map { numero(it.groupValues[1]) }.filter { it in 0.0..300.0 }.sum()
        km += reMetros.findAll(tudo).map { numero(it.groupValues[1]) / 1000.0 }.sum()
        if (km <= 0.05) return null // sem distância não é tela de oferta

        val mins = reMin.findAll(tudo).map { it.groupValues[1].toInt() }.filter { it in 1..240 }.toList()
        val minutos = if (mins.isEmpty()) null else mins.sum()

        val assinatura = "%.2f|%.2f|%s".format(valor, km, minutos ?: "-")
        return Oferta(valor, km, minutos, assinatura)
    }

    /**
     * Regra: só VERDE ou VERMELHO, simulando a hora DEPOIS que a corrida terminar.
     *
     * Ideia: a meta é R$ X por hora (ex.: R$ 18). Em ritmo de meta, cada minuto vale X/60 (R$ 0,30).
     * - Corrida termina dentro desta hora: depois dela, o que ainda falta para a meta precisa caber
     *   no tempo que sobra, nesse ritmo. Ex.: R$ 12,50 em 25 min no começo da hora ->
     *   sobram 35 min; tirando 5 min de espera pela próxima chamada, ficam 30 min, que em ritmo
     *   de meta valem R$ 9,00; faltam R$ 5,50, então dá -> VERDE.
     * - Corrida passa para a próxima hora: o valor é dividido pelo tempo em cada hora.
     *   Esta hora tem que fechar a meta e a próxima não pode começar atrasada.
     * - Se esta hora já não tem como fechar, ou já foi batida, vale a corrida que paga a meta por hora.
     */
    fun avaliar(o: Oferta, c: Config, hora: HoraAtual = HoraAtual(1, 0.0, 60.0)): Avaliacao {
        val minutos = (o.minutos?.toDouble() ?: (o.kmTotal / c.velocidadeMedia * 60.0)) + c.minutosExtras
        val porKm = o.valor / o.kmTotal
        val porHora = o.valor / (minutos / 60.0)
        val combustivel = o.kmTotal * c.precoGasolina / c.consumoKmL
        val meta = c.metaHoraCorrida
        val ritmo = meta / 60.0          // R$ por minuto no ritmo da meta
        val folga = 0.01
        val rest = hora.minutosRestantes
        val pagaMeta = porHora >= meta - folga

        val jaBatida = hora.ganho >= meta - folga
        val espera = c.minutosEspera
        // Tempo que dá para usar depois de uma corrida: tira a espera pela próxima chamada
        fun util(min: Double) = (min - espera).coerceAtLeast(0.0)
        // Agora a oferta já chegou (não há espera); a espera só conta depois da corrida
        val jaPerdida = !jaBatida && hora.ganho + ritmo * rest < meta - folga

        val cor: Cor
        val motivo: String
        val depois: String

        if (minutos <= rest) {
            // Termina dentro desta hora
            val ganhoDepois = hora.ganho + o.valor
            val livre = rest - minutos
            val falta = (meta - ganhoDepois).coerceAtLeast(0.0)
            val daTempo = ganhoDepois + ritmo * util(livre) >= meta - folga
            depois = "Ao terminar: ${hora.numero}ª hora R$ ${br(ganhoDepois)} de R$ ${br(meta)}" +
                if (falta > 0) " • faltam R$ ${br(falta)} em ${livre.toInt()} min" else " ✓"
            when {
                jaBatida -> if (pagaMeta) { cor = Cor.VERDE; motivo = "Meta da hora batida; essa paga bem" }
                            else { cor = Cor.VERMELHO; motivo = "Meta da hora batida; essa paga pouco" }
                jaPerdida -> if (pagaMeta) { cor = Cor.VERDE; motivo = "Paga acima de R$ ${br0(meta)}/h" }
                             else { cor = Cor.VERMELHO; motivo = "Paga pouco por hora" }
                falta <= 0 -> { cor = Cor.VERDE; motivo = "Completa a meta desta hora" }
                daTempo -> { cor = Cor.VERDE; motivo = "Dá tempo de bater a meta da hora" }
                else -> { cor = Cor.VERMELHO; motivo = "Não dá tempo: sobra pouco tempo para o que falta" }
            }
        } else {
            // Passa para a próxima hora: divide o valor pelo tempo em cada hora
            val parteAtual = o.valor * rest / minutos
            val excesso = minutos - rest
            val parteProx = o.valor - parteAtual
            val ganhoAtual = hora.ganho + parteAtual
            val okAtual = ganhoAtual >= meta - folga
            val okProx = if (excesso >= 60) pagaMeta
                         else hora.ganhoProxima + parteProx + ritmo * util(60 - excesso) >= meta - folga
            depois = "Ao terminar: ${hora.numero}ª hora R$ ${br(ganhoAtual)} de R$ ${br(meta)} • " +
                "entra ${excesso.toInt()} min na ${hora.numero + 1}ª hora"
            when {
                !okProx -> { cor = Cor.VERMELHO; motivo = "Atrasa a próxima hora: paga pouco pelo tempo" }
                okAtual || jaBatida -> { cor = Cor.VERDE; motivo = "Fecha esta hora e começa bem a próxima" }
                jaPerdida -> if (pagaMeta) { cor = Cor.VERDE; motivo = "Paga acima de R$ ${br0(meta)}/h" }
                             else { cor = Cor.VERMELHO; motivo = "Paga pouco por hora" }
                else -> { cor = Cor.VERMELHO; motivo = "A hora acaba no meio da corrida sem bater a meta" }
            }
        }
        return Avaliacao(o, porKm, porHora, minutos, combustivel, o.valor - combustivel, cor, motivo, depois)
    }

    fun br(v: Double) = String.format(java.util.Locale("pt", "BR"), "%.2f", v)
    private fun br0(v: Double) = String.format(java.util.Locale("pt", "BR"), "%.0f", v)
}
