package br.com.metacorrida

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Guarda configurações e o resumo do dia no próprio celular (funciona sem internet). */
class Dados(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("meta_corrida", Context.MODE_PRIVATE)

    // ---------- Configurações ----------
    var config: Config
        get() = Config(
            metaHoraCorrida = p.getFloat("metaVerdeHora", 18f).toDouble(),
            metaHoraDia = p.getFloat("metaHoraDia", 20f).toDouble(),
            minimoPorKm = p.getFloat("minimoPorKm", 1.8f).toDouble(),
            precoGasolina = p.getFloat("precoGasolina", 6.5f).toDouble(),
            consumoKmL = p.getFloat("consumoKmL", 40f).toDouble(),
            velocidadeMedia = p.getFloat("velocidadeMedia", 25f).toDouble(),
            minutosExtras = p.getFloat("minutosExtras", 2f).toDouble(),
            minutosEspera = p.getFloat("minutosEspera", 5f).toDouble(),
            metaHoraMax = p.getFloat("metaHoraMax", 20f).toDouble()
        )
        set(c) {
            p.edit()
                .putFloat("metaVerdeHora", c.metaHoraCorrida.toFloat())
                .putFloat("metaHoraDia", c.metaHoraDia.toFloat())
                .putFloat("minimoPorKm", c.minimoPorKm.toFloat())
                .putFloat("precoGasolina", c.precoGasolina.toFloat())
                .putFloat("consumoKmL", c.consumoKmL.toFloat())
                .putFloat("velocidadeMedia", c.velocidadeMedia.toFloat())
                .putFloat("minutosExtras", c.minutosExtras.toFloat())
                .putFloat("minutosEspera", c.minutosEspera.toFloat())
                .putFloat("metaHoraMax", c.metaHoraMax.toFloat())
                .apply()
        }

    var horasJornada: Double
        get() = p.getFloat("horasJornada", 10f).toDouble()
        set(v) = p.edit().putFloat("horasJornada", v.toFloat()).apply()

    // ---------- Dia ----------
    private fun hoje(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun garantirDia() {
        val h = hoje()
        if (p.getString("dia", "") != h) {
            p.edit()
                .putString("dia", h)
                .putFloat("total", 0f)
                .putInt("corridas", 0)
                .putFloat("km", 0f)
                .putString("historico", "")
                .putLong("inicio", 0L)
                .putLong("acumuladoMs", 0L)
                .putString("avisos", "")
                .apply()
        }
    }

    val total: Double get() { garantirDia(); return p.getFloat("total", 0f).toDouble() }
    val corridas: Int get() { garantirDia(); return p.getInt("corridas", 0) }
    val kmDia: Double get() { garantirDia(); return p.getFloat("km", 0f).toDouble() }

    /** Registra a corrida aceita: valor, km, quando começou (tempo de jornada) e quanto dura. */
    fun registrar(o: Oferta, minutosCorrida: Double) {
        garantirDia()
        if (!emJornada) iniciarJornada()
        val durMs = (minutosCorrida * 60_000).toLong()
        val hist = p.getString("historico", "") ?: ""
        p.edit()
            .putFloat("total", (total + o.valor).toFloat())
            .putInt("corridas", corridas + 1)
            .putFloat("km", (kmDia + o.kmTotal).toFloat())
            .putString("historico", (hist + ";" + "${o.valor}|${o.kmTotal}|${msTrabalhados()}|$durMs").trim(';'))
            .apply()
    }

    /** Desfaz a última corrida registrada (caso tenha tocado sem querer). */
    fun desfazerUltima(): Boolean {
        garantirDia()
        val itens = (p.getString("historico", "") ?: "").split(';').filter { it.isNotBlank() }
        if (itens.isEmpty()) return false
        val partes = itens.last().split('|').map { it.toDouble() }
        val v = partes[0]; val k = partes[1]
        p.edit()
            .putFloat("total", (total - v).coerceAtLeast(0.0).toFloat())
            .putInt("corridas", (corridas - 1).coerceAtLeast(0))
            .putFloat("km", (kmDia - k).coerceAtLeast(0.0).toFloat())
            .putString("historico", itens.dropLast(1).joinToString(";"))
            .apply()
        return true
    }

    // ---------- Jornada (tempo trabalhado) ----------
    val emJornada: Boolean get() { garantirDia(); return p.getLong("inicio", 0L) > 0L }

    fun iniciarJornada() {
        garantirDia()
        if (!emJornada) p.edit().putLong("inicio", System.currentTimeMillis()).apply()
    }

    fun pausarJornada() {
        garantirDia()
        val ini = p.getLong("inicio", 0L)
        if (ini > 0L) {
            p.edit()
                .putLong("acumuladoMs", p.getLong("acumuladoMs", 0L) + (System.currentTimeMillis() - ini))
                .putLong("inicio", 0L)
                .apply()
        }
    }

    private fun msTrabalhados(): Long {
        val ini = p.getLong("inicio", 0L)
        return p.getLong("acumuladoMs", 0L) + if (ini > 0L) System.currentTimeMillis() - ini else 0L
    }

    val horasTrabalhadas: Double
        get() { garantirDia(); return msTrabalhados() / 3_600_000.0 }

    /** Quanto entrou em cada hora da jornada (1ª, 2ª, ... até a atual). */
    fun ganhosPorHora(): List<Double> {
        garantirDia()
        val hora = 3_600_000L
        val bloco = msTrabalhados() / hora
        val corridas = (p.getString("historico", "") ?: "").split(';')
            .filter { it.isNotBlank() }
            .map { it.split('|') }
            .filter { it.size >= 3 }
        // O valor de cada corrida é dividido entre as horas pelo tempo que ela ocupa em cada uma
        fun ganhoNoBloco(b: Long): Double = corridas.sumOf { r ->
            val valor = r[0].toDouble()
            val ini = r[2].toDouble().toLong()
            val dur = if (r.size >= 4) r[3].toDouble().toLong() else 0L
            if (dur <= 0L) { if (ini / hora == b) valor else 0.0 }
            else {
                val sobre = minOf(ini + dur, (b + 1) * hora) - maxOf(ini, b * hora)
                if (sobre > 0) valor * sobre / dur else 0.0
            }
        }
        return (0..bloco + 1).map { ganhoNoBloco(it) } // inclui a próxima hora (corrida que passa da hora)
    }

    /**
     * Meta de cada hora: começa no mínimo (R$ 18). Se o dia estiver atrasado,
     * a meta da hora sobe para recuperar, até o ideal (R$ 20).
     */
    fun metasPorHora(ganhos: List<Double> = ganhosPorHora()): List<Double> {
        val c = config
        val metas = ArrayList<Double>()
        var feito = 0.0
        for (i in ganhos.indices) {
            val atraso = c.metaHoraCorrida * i - feito
            metas.add((c.metaHoraCorrida + atraso.coerceAtLeast(0.0)).coerceIn(c.metaHoraCorrida, c.metaHoraMax.coerceAtLeast(c.metaHoraCorrida)))
            feito += ganhos[i]
        }
        return metas
    }

    /** Hora atual da jornada: quanto já entrou nela, quantos minutos faltam e a meta dela. */
    fun horaAtual(): HoraAtual {
        garantirDia()
        val hora = 3_600_000L
        val agora = msTrabalhados()
        val bloco = (agora / hora).toInt()
        val ganhos = ganhosPorHora()
        val metas = metasPorHora(ganhos)
        val restante = (hora - (agora % hora)) / 60_000.0
        return HoraAtual(bloco + 1, ganhos[bloco], restante, ganhos[bloco + 1], metas[bloco])
    }

    // ---------- Avisos do gerente (para não repetir) ----------
    fun jaAvisou(chave: String) = (p.getString("avisos", "") ?: "").split(',').contains(chave)
    fun marcarAviso(chave: String) {
        garantirDia()
        p.edit().putString("avisos", ((p.getString("avisos", "") ?: "") + "," + chave).trim(',')).apply()
    }

    var falarAvisos: Boolean
        get() = p.getBoolean("falarAvisos", true)
        set(v) = p.edit().putBoolean("falarAvisos", v).apply()

    // ---------- Diagnóstico ----------
    var ultimosTextos: String
        get() = p.getString("ultimosTextos", "") ?: ""
        set(v) = p.edit().putString("ultimosTextos", v.take(8000)).apply()

    /** Guarda as últimas leituras diferentes (as mais novas em cima), para o diagnóstico. */
    fun guardarLeitura(origem: String, linhas: List<String>) {
        val corpo = linhas.joinToString(" | ")
        val atual = ultimosTextos
        if (atual.contains(corpo.take(200))) return // igual a uma já guardada
        val hora = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val bloco = "[$hora $origem] $corpo"
        val linhasAntigas = atual.split("\n\n").filter { it.isNotBlank() }.take(9)
        ultimosTextos = (listOf(bloco) + linhasAntigas).joinToString("\n\n")
    }

    // ---------- Localização da moto ----------
    var locAtiva: Boolean
        get() = p.getBoolean("locAtiva", false)
        set(v) = p.edit().putBoolean("locAtiva", v).apply()
    var locUrl: String
        get() = p.getString("locUrl", "") ?: ""
        set(v) = p.edit().putString("locUrl", v.trim()).apply()
    var locCodigo: String
        get() = p.getString("locCodigo", "") ?: ""
        set(v) = p.edit().putString("locCodigo", v.trim()).apply()
    var locNome: String
        get() = p.getString("locNome", "") ?: ""
        set(v) = p.edit().putString("locNome", v.trim()).apply()
    var locDono: String
        get() = p.getString("locDono", "") ?: ""
        set(v) = p.edit().putString("locDono", v.trim()).apply()
    var locIntervalo: Int
        get() = p.getInt("locIntervalo", 60)
        set(v) = p.edit().putInt("locIntervalo", v.coerceAtLeast(10)).apply()

    /** Fila de pontos de localização ainda não enviados (um por linha). */
    fun enfileirarLocal(ponto: String) {
        val atual = (p.getString("filaLocal", "") ?: "")
        val novo = (if (atual.isBlank()) ponto else "$atual\n$ponto")
        // mantém no máximo os últimos 800 pontos
        val linhas = novo.split("\n").takeLast(800)
        p.edit().putString("filaLocal", linhas.joinToString("\n")).apply()
    }
    fun filaLocal(): List<String> =
        (p.getString("filaLocal", "") ?: "").split("\n").filter { it.isNotBlank() }
    fun salvarFilaLocal(linhas: List<String>) {
        p.edit().putString("filaLocal", linhas.takeLast(800).joinToString("\n")).apply()
    }

    var diagnostico: Boolean
        get() = p.getBoolean("diagnostico", false)
        set(v) = p.edit().putBoolean("diagnostico", v).apply()
}
