package br.com.metacorrida

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Lê a tela do app da 99 e mostra uma bolinha com a avaliação da oferta.
 * IMPORTANTE: este serviço NÃO toca na tela e NÃO aceita corridas.
 * Ele não usa performAction nem gestos: apenas lê textos e desenha a bolinha.
 */
class LeitorCorridaService : AccessibilityService() {

    companion object {
        /** Pacotes do app de motorista da 99. Se a 99 mudar, adicione aqui. */
        val PACOTES_99 = setOf("com.app99.driver", "com.taxis99.driver", "com.didiglobal.driver")
        fun eh99(pkg: CharSequence?): Boolean {
            val s = pkg?.toString() ?: return false
            return s in PACOTES_99 || s.startsWith("com.app99") || s.startsWith("com.taxis99")
        }
    }

    private lateinit var dados: Dados
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())

    private var bolha: LinearLayout? = null
    private var tituloBolha: TextView? = null
    private var detalheBolha: TextView? = null
    private var ofertaAtual: Oferta? = null
    private var avaliacaoAtual: Avaliacao? = null
    private var ultimaAssinatura: String? = null
    private var registradaAssinatura: String? = null
    private var ultimaVezComOferta = 0L
    private var leituraAgendada = false
    private var gerente: Gerente? = null

    /** Gerente da hora: confere a cada 30 segundos e avisa nos momentos certos. */
    private val relogioGerente = object : Runnable {
        override fun run() {
            try { gerente?.verificar() } catch (_: Exception) {}
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onServiceConnected() {
        dados = Dados(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        gerente = Gerente(this, dados) { texto -> mostrarAviso(texto) }
        handler.post(relogioGerente)
        handler.post(relogioLeitura)
    }

    /** Relê a tela sozinho a cada 1,5 s, para pegar a corrida mesmo quando o cartão fica parado. */
    private val relogioLeitura = object : Runnable {
        override fun run() {
            try { lerTela() } catch (_: Exception) {}
            handler.postDelayed(this, 1_500)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Você tocou num botão da 99: o app só LÊ qual foi (Aceitar ou Recusar)
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && eh99(event.packageName)) {
            tratarClique(event); return
        }
        if (!eh99(event.packageName) && event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return
        if (leituraAgendada) return
        leituraAgendada = true
        handler.postDelayed({ leituraAgendada = false; lerTela() }, 300)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        ocr?.fechar()
        handler.removeCallbacks(relogioGerente)
        handler.removeCallbacks(relogioLeitura)
        gerente?.encerrar()
        esconderBolha()
        super.onDestroy()
    }

    // ---------------- Leitura ----------------

    private fun lerTela() {
        val textos = ArrayList<String>()
        try {
            for (w in windows) {
                val raiz = w.root ?: continue
                if (eh99(raiz.packageName)) coletar(raiz, textos, 0)
            }
        } catch (_: Exception) { /* janela mudou no meio da leitura */ }

        if (textos.isEmpty()) { verificarSumico(textos); return } // a 99 não está na tela
        if (dados.diagnostico) dados.guardarLeitura("TEXTO", textos)

        // 1º jeito: ler o texto da tela (rápido)
        if (analisar(textos)) return

        // 2º jeito: a 99 desenha o cartão da oferta como imagem -> lê a imagem da tela (OCR)
        if (Ocr.disponivel) lerImagem(textos) else verificarSumico(textos)
    }

    /** Procura uma oferta nas linhas lidas. Devolve true se achou (e mostrou a bolinha). */
    private fun analisar(linhas: List<String>): Boolean {
        var oferta = LeitorOferta.ler(linhas)
        // Tela de corrida em andamento também mostra valor e km: não é oferta nova
        if (oferta != null && LeitorOferta.emAndamento(linhas) && !LeitorOferta.temBotaoAceitar(linhas)) oferta = null
        // Oferta que você já aceitou ou recusou não volta a aparecer
        if (oferta != null && oferta.assinatura in tratadas) oferta = null
        if (oferta == null) return false

        ultimaVezComOferta = System.currentTimeMillis()
        if (oferta.assinatura != ultimaAssinatura) {
            ultimaAssinatura = oferta.assinatura
            ofertaAtual = oferta
            dados.iniciarJornada() // a contagem das horas começa na primeira oferta do dia
            val h = dados.horaAtual()
            // usa a meta DESTA hora (sobe até o ideal quando o dia está atrasado)
            val a = LeitorOferta.avaliar(oferta, dados.config.copy(metaHoraCorrida = h.meta), h)
            avaliacaoAtual = a
            mostrarBolha(a)
        }
        return true
    }

    // ---------------- Leitura pela imagem da tela (OCR, sem internet) ----------------
    private var ocr: Ocr? = null
    private var ocrOcupado = false
    private var ultimoOcr = 0L

    private fun lerImagem(textos: List<String>) {
        val agora = System.currentTimeMillis()
        if (ocrOcupado || agora - ultimoOcr < 1200) return
        ocrOcupado = true; ultimoOcr = agora
        val leitor = ocr ?: Ocr(this).also { ocr = it }
        // Área da nossa bolinha: ignorada, para o app não ler a si mesmo
        val ignorar = bolha?.let { b ->
            val xy = IntArray(2); b.getLocationOnScreen(xy)
            android.graphics.Rect(xy[0], xy[1], xy[0] + b.width, xy[1] + b.height)
        }
        leitor.lerTela(ignorar) { linhas ->
            handler.post {
                ocrOcupado = false
                if (linhas == null) { verificarSumico(textos); return@post }
                if (dados.diagnostico && linhas.isNotEmpty()) dados.guardarLeitura("IMAGEM", linhas)
                if (!analisar(linhas)) verificarSumico(textos + linhas)
            }
        }
    }

    private fun coletar(n: AccessibilityNodeInfo, saida: MutableList<String>, nivel: Int) {
        if (nivel > 40 || saida.size > 300) return
        n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { saida.add(it) }
        n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { saida.add(it) }
        for (i in 0 until n.childCount) {
            val f = n.getChild(i) ?: continue
            coletar(f, saida, nivel + 1)
        }
    }

    /** Ofertas já resolvidas (aceitas ou recusadas), para não mostrar de novo. */
    private val tratadas = LinkedHashSet<String>()
    private fun marcarTratada(a: String) {
        tratadas.add(a)
        while (tratadas.size > 30) tratadas.remove(tratadas.first())
    }

    /** Lê qual botão você tocou na 99. */
    private fun tratarClique(event: AccessibilityEvent) {
        val o = ofertaAtual ?: return
        val partes = ArrayList<String>()
        event.text?.forEach { it?.let { t -> partes.add(t.toString()) } }
        event.contentDescription?.let { partes.add(it.toString()) }
        try {
            event.source?.let { n ->
                n.text?.let { partes.add(it.toString()) }
                n.contentDescription?.let { partes.add(it.toString()) }
                n.viewIdResourceName?.let { partes.add(it.substringAfter('/').replace('_', ' ')) }
                for (i in 0 until n.childCount) n.getChild(i)?.text?.let { partes.add(it.toString()) }
            }
        } catch (_: Exception) {}
        if (dados.diagnostico) dados.guardarLeitura("TOQUE", partes)
        when (LeitorOferta.tipoClique(partes.joinToString(" "))) {
            Clique.ACEITAR -> aceitou(o)
            Clique.RECUSAR -> recusou(o)
            null -> {}
        }
    }

    /** Corrida aceita: soma sozinha na hora e mostra a confirmação rapidinho. */
    private fun aceitou(o: Oferta) {
        val av = avaliacaoAtual ?: return
        marcarTratada(o.assinatura)
        if (registradaAssinatura != o.assinatura) {
            dados.registrar(o, av.minutosEstimados)
            registradaAssinatura = o.assinatura
        }
        mostrarConfirmacao()
    }

    /** Corrida recusada (ou o tempo acabou): a bolinha some na hora. */
    private fun recusou(o: Oferta) {
        marcarTratada(o.assinatura)
        esconderBolha()
        ultimaAssinatura = null
    }

    /**
     * A oferta saiu da tela sem você tocar em Aceitar/Recusar (ex.: aceitou deslizando, ou o tempo acabou).
     * Se a 99 mostra a corrida em andamento -> conta como aceita. Senão -> recusada, a bolinha some.
     */
    private fun verificarSumico(textos: List<String>) {
        val o = ofertaAtual ?: return
        if (bolha == null || registradaAssinatura == o.assinatura) return
        val sumiuHa = System.currentTimeMillis() - ultimaVezComOferta
        if (sumiuHa < 700) return // espera a tela da 99 assentar
        if (LeitorOferta.emAndamento(textos)) aceitou(o) else recusou(o)
    }

    // ---------------- Bolinha ----------------

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun br(v: Double) = String.format(Locale("pt", "BR"), "%.2f", v)

    private fun mostrarBolha(a: Avaliacao) {
        if (bolha == null) criarBolha()
        val (corFundo, rotulo) = when (a.cor) {
            Cor.VERDE -> Color.parseColor("#1B8A3A") to "BOA"
            Cor.VERMELHO -> Color.parseColor("#C62828") to "RUIM"
        }
        (bolha!!.background as GradientDrawable).setColor(corFundo)
        val h = dados.horaAtual()
        val meta = h.meta
        tituloBolha!!.text = "$rotulo  •  ${a.motivo}"
        detalheBolha!!.text = "R$ ${br(a.oferta.valor)}  •  ${br(a.oferta.kmTotal)} km  •  ~${a.minutosEstimados.toInt()} min  •  R$ ${br(a.reaisPorHora)}/h\n" +
            "Agora: ${h.numero}ª hora R$ ${br(h.ganho)} de R$ ${br(meta)} • faltam ${h.minutosRestantes.toInt()} min\n" +
            a.depois + "\n" +
            "Aceite ou recuse na 99: eu somo ou sumo sozinho"

        handler.removeCallbacks(esconderDepois)
        handler.postDelayed(esconderDepois, 25_000)
        handler.removeCallbacks(reler)
        handler.postDelayed(reler, 800)
    }

    /** Enquanto há oferta na bolinha, relê a tela da 99 para perceber quando ela some. */
    private val reler: Runnable = object : Runnable {
        override fun run() {
            if (ofertaAtual == null || bolha == null) return
            lerTela()
            handler.postDelayed(this, 800)
        }
    }

    private val esconderDepois = Runnable { esconderBolha() }

    private fun mostrarConfirmacao() {
        if (bolha == null) criarBolha()
        val h = dados.horaAtual()
        val faltaHora = (h.meta - h.ganho).coerceAtLeast(0.0)
        (bolha!!.background as GradientDrawable).setColor(Color.parseColor("#1B8A3A"))
        tituloBolha?.text = "✓ Corrida aceita e somada"
        detalheBolha?.text = "${h.numero}ª hora: R$ ${br(h.ganho)} de R$ ${br(h.meta)}" +
            (if (faltaHora > 0) " • falta R$ ${br(faltaHora)}" else " • meta batida!") +
            "\nHoje: R$ ${br(dados.total)} em ${dados.corridas} " + (if (dados.corridas == 1) "corrida" else "corridas")
        ofertaAtual = null; avaliacaoAtual = null
        handler.removeCallbacks(esconderDepois)
        handler.postDelayed(esconderDepois, 4_000)
    }

    /** Cartão azul do gerente da hora (só aparece se não houver oferta na tela). */
    private fun mostrarAviso(texto: String) {
        if (bolha != null && ofertaAtual != null) return // não atrapalha uma oferta
        if (bolha == null) criarBolha()
        ofertaAtual = null; avaliacaoAtual = null
        (bolha!!.background as GradientDrawable).setColor(Color.parseColor("#1E3A8A"))
        val linhas = texto.lines()
        tituloBolha!!.text = "⏱ " + linhas.first()
        detalheBolha!!.text = linhas.drop(1).joinToString("\n")
        handler.removeCallbacks(esconderDepois)
        handler.postDelayed(esconderDepois, 10_000)
    }

    private fun criarBolha() {
        val fundo = GradientDrawable().apply { cornerRadius = dp(18).toFloat() }
        val caixa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fundo
            setPadding(dp(14), dp(10), dp(14), dp(10))
            elevation = dp(6).toFloat()
        }
        tituloBolha = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        detalheBolha = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f }
        caixa.addView(tituloBolha); caixa.addView(detalheBolha)

        // Toque = "aceitei essa corrida" (só soma no painel do dia; não mexe na 99)
        // Reserva: se o app não perceber o aceite sozinho, tocar na bolinha também soma
        caixa.setOnClickListener {
            val o = ofertaAtual ?: return@setOnClickListener
            aceitou(o)
        }
        // Toque longo = fechar a bolinha
        caixa.setOnLongClickListener { esconderBolha(); true }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(118) // abaixo do X de recusar da 99 e acima do cartão da oferta
        }
        wm.addView(caixa, lp)
        bolha = caixa
    }

    private fun esconderBolha() {
        handler.removeCallbacks(esconderDepois)
        handler.removeCallbacks(reler)
        bolha?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bolha = null; tituloBolha = null; detalheBolha = null
        ofertaAtual = null; avaliacaoAtual = null
    }
}
