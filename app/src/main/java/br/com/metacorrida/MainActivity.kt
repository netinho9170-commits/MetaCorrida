package br.com.metacorrida

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var dados: Dados
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var status: TextView
    private lateinit var btnAtivar: Button
    private lateinit var painel: TextView
    private lateinit var btnJornada: Button
    private lateinit var diagTexto: TextView
    private lateinit var locStatus: TextView
    private lateinit var btnPermLoc: Button
    private lateinit var btnPermBg: Button
    private lateinit var locSwitch: Switch
    private lateinit var campoDono: EditText
    private lateinit var campoNome: EditText
    private lateinit var campoUrl: EditText
    private lateinit var campoCodigo: EditText
    private lateinit var campoIntervalo: EditText
    private val campos = LinkedHashMap<String, EditText>()

    private fun br(v: Double) = String.format(Locale("pt", "BR"), "%.2f", v)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dados = Dados(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(32))
        }
        fun titulo(t: String) = TextView(this).apply {
            text = t; textSize = 18f; setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(18), 0, dp(6)); setTextColor(Color.parseColor("#222222"))
        }.also { col.addView(it) }

        TextView(this).apply {
            text = "Meta Corrida"; textSize = 26f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#1B8A3A"))
        }.also { col.addView(it) }
        TextView(this).apply {
            text = "Lê a oferta da 99 e mostra se a corrida vale a pena. Não aceita nada sozinho."
            textSize = 14f
        }.also { col.addView(it) }

        // ----- Leitor -----
        titulo("1. Leitor de ofertas")
        status = TextView(this).apply { textSize = 15f }.also { col.addView(it) }
        btnAtivar = Button(this).apply {
            text = "Ativar leitor (Acessibilidade)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }.also { col.addView(it) }

        // ----- Painel do dia -----
        titulo("2. Hoje")
        painel = TextView(this).apply { textSize = 17f; setLineSpacing(0f, 1.2f) }.also { col.addView(it) }
        val linhaBotoes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnJornada = Button(this).apply {
            setOnClickListener {
                if (dados.emJornada) dados.pausarJornada() else dados.iniciarJornada()
                atualizar()
            }
        }
        val btnDesfazer = Button(this).apply {
            text = "Desfazer última"
            setOnClickListener {
                val ok = dados.desfazerUltima()
                Toast.makeText(this@MainActivity, if (ok) "Última corrida removida" else "Nenhuma corrida hoje", Toast.LENGTH_SHORT).show()
                atualizar()
            }
        }
        val lpBtn = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        linhaBotoes.addView(btnJornada, lpBtn); linhaBotoes.addView(btnDesfazer, lpBtn)
        col.addView(linhaBotoes)

        Switch(this).apply {
            text = "Gerente da hora: falar os avisos em voz alta"
            isChecked = dados.falarAvisos
            setPadding(0, dp(12), 0, 0)
            setOnCheckedChangeListener { _, v -> dados.falarAvisos = v }
        }.also { col.addView(it) }

        // ----- Configurações -----
        titulo("3. Minhas metas e custos")
        val c = dados.config
        fun campo(chave: String, rotulo: String, valor: Double) {
            TextView(this).apply { text = rotulo; textSize = 14f; setPadding(0, dp(8), 0, 0) }.also { col.addView(it) }
            EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(br(valor))
            }.also { col.addView(it); campos[chave] = it }
        }
        campo("metaHoraDia", "Meta média do dia (R$ por hora)", c.metaHoraDia)
        campo("horasJornada", "Horas por dia", dados.horasJornada)
        campo("metaHoraCorrida", "Meta MÍNIMA em cada hora de trabalho (R$)", c.metaHoraCorrida)
        campo("metaHoraMax", "Meta IDEAL por hora (R$)\nSe uma hora ficar abaixo, a meta das próximas sobe até aqui para recuperar", c.metaHoraMax)
                campo("precoGasolina", "Preço da gasolina (R$/litro)", c.precoGasolina)
        campo("consumoKmL", "Consumo da moto (km por litro)", c.consumoKmL)
        campo("velocidadeMedia", "Velocidade média na cidade (km/h)\nUsada quando a 99 não mostra os minutos", c.velocidadeMedia)
        campo("minutosExtras", "Minutos extras por corrida (embarque)", c.minutosExtras)
        campo("minutosEspera", "Minutos esperando a próxima chamada\nUsado para saber se ainda dá tempo de bater a hora", c.minutosEspera)
        Button(this).apply {
            text = "Salvar"
            setOnClickListener { salvar() }
        }.also { col.addView(it) }

        // ----- Localização da moto -----
        titulo("4. Rastreamento da moto (localização)")
        TextView(this).apply {
            text = "Envia a posição da moto para você ver no mapa. Enquanto estiver ligado, aparece uma " +
                "notificação fixa avisando que a localização está sendo compartilhada (combine com quem usa a moto)."
            textSize = 13f
        }.also { col.addView(it) }

        fun campoTexto(chave: String, rotulo: String, valor: String, numero: Boolean = false): EditText {
            TextView(this).apply { text = rotulo; textSize = 14f; setPadding(0, dp(8), 0, 0) }.also { col.addView(it) }
            val e = EditText(this).apply {
                if (numero) inputType = InputType.TYPE_CLASS_NUMBER
                setText(valor)
            }
            col.addView(e); return e
        }
        campoDono = campoTexto("locDono", "Nome de quem recebe (aparece no aviso): ex. Pai", dados.locDono)
        campoNome = campoTexto("locNome", "Nome da moto (ex. Moto do João)", dados.locNome)
        campoUrl = campoTexto("locUrl", "Link do Firebase (ex. https://xxx-default-rtdb.firebaseio.com)", dados.locUrl)
        if (dados.locCodigo.isBlank()) dados.locCodigo = ("" + (100000..999999).random()) + ("" + (100000..999999).random())
        campoCodigo = campoTexto("locCodigo", "Código secreto (o mesmo no mapa)", dados.locCodigo)
        campoIntervalo = campoTexto("locIntervalo", "Enviar a cada quantos segundos", dados.locIntervalo.toString(), true)

        locStatus = TextView(this).apply { textSize = 14f; setPadding(0, dp(10), 0, dp(4)) }.also { col.addView(it) }
        btnPermLoc = Button(this).apply {
            text = "1) Permitir localização"
            setOnClickListener {
                requestPermissions(arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION), 2)
            }
        }.also { col.addView(it) }
        btnPermBg = Button(this).apply {
            text = "2) Permitir localização o tempo todo"
            setOnClickListener {
                if (android.os.Build.VERSION.SDK_INT >= 30)
                    requestPermissions(arrayOf(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION), 3)
                else Toast.makeText(this@MainActivity, "Já está liberado", Toast.LENGTH_SHORT).show()
            }
        }.also { col.addView(it) }

        locSwitch = Switch(this).apply {
            text = "Compartilhar localização da moto"
            isChecked = dados.locAtiva
            setPadding(0, dp(8), 0, 0)
            setOnCheckedChangeListener { _, v ->
                salvarLoc()
                if (v) {
                    if (!LocalizacaoService.temPermissaoLocal(this@MainActivity)) {
                        Toast.makeText(this@MainActivity, "Primeiro permita a localização (botões acima)", Toast.LENGTH_LONG).show()
                        isChecked = false; return@setOnCheckedChangeListener
                    }
                    if (dados.locUrl.isBlank() || dados.locCodigo.isBlank()) {
                        Toast.makeText(this@MainActivity, "Preencha o link do Firebase primeiro", Toast.LENGTH_LONG).show()
                        isChecked = false; return@setOnCheckedChangeListener
                    }
                    dados.locAtiva = true
                    LocalizacaoService.iniciar(this@MainActivity)
                } else {
                    dados.locAtiva = false
                    LocalizacaoService.parar(this@MainActivity)
                }
                atualizar()
            }
        }.also { col.addView(it) }
        Button(this).apply {
            text = "Salvar e copiar o link do mapa (para você)"
            setOnClickListener {
                salvarLoc()
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("codigo", "Firebase: ${dados.locUrl}\nCódigo: ${dados.locCodigo}\nMoto: ${dados.locNome}"))
                Toast.makeText(this@MainActivity, "Dados copiados. Cole no mapa.", Toast.LENGTH_LONG).show()
            }
        }.also { col.addView(it) }

        // ----- Diagnóstico -----
        titulo("5. Diagnóstico (se a bolinha não aparecer)")
        TextView(this).apply {
            text = "Ligue, abra uma oferta na 99 e volte aqui. Aparece o que o app conseguiu ler da tela. Copie e mande para quem fez o app ajustar."
            textSize = 13f
        }.also { col.addView(it) }
        Switch(this).apply {
            text = "Guardar o que foi lido da tela da 99"
            isChecked = dados.diagnostico
            setOnCheckedChangeListener { _, v -> dados.diagnostico = v; atualizar() }
        }.also { col.addView(it) }
        diagTexto = TextView(this).apply {
            textSize = 12f; typeface = Typeface.MONOSPACE
            setBackgroundColor(Color.parseColor("#F1F1F1")); setPadding(dp(8), dp(8), dp(8), dp(8))
        }.also { col.addView(it) }
        Button(this).apply {
            text = "Copiar leitura"
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("leitura 99", dados.ultimosTextos))
                Toast.makeText(this@MainActivity, "Copiado", Toast.LENGTH_SHORT).show()
            }
        }.also { col.addView(it) }

        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun salvarLoc() {
        dados.locDono = campoDono.text.toString()
        dados.locNome = campoNome.text.toString()
        dados.locUrl = campoUrl.text.toString()
        dados.locCodigo = campoCodigo.text.toString()
        campoIntervalo.text.toString().trim().toIntOrNull()?.let { dados.locIntervalo = it }
    }

    private fun salvar() {
        fun v(k: String, padrao: Double) = LeitorOferta.numero(campos[k]?.text?.toString()?.trim() ?: "")
            .takeIf { it > 0 } ?: padrao
        val atual = dados.config
        dados.config = Config(
            metaHoraCorrida = v("metaHoraCorrida", atual.metaHoraCorrida),
            metaHoraDia = v("metaHoraDia", atual.metaHoraDia),
            minimoPorKm = v("minimoPorKm", atual.minimoPorKm),
            precoGasolina = v("precoGasolina", atual.precoGasolina),
            consumoKmL = v("consumoKmL", atual.consumoKmL),
            velocidadeMedia = v("velocidadeMedia", atual.velocidadeMedia),
            minutosExtras = v("minutosExtras", atual.minutosExtras),
            minutosEspera = v("minutosEspera", atual.minutosEspera),
            metaHoraMax = v("metaHoraMax", atual.metaHoraMax)
        )
        dados.horasJornada = v("horasJornada", dados.horasJornada)
        Toast.makeText(this, "Salvo", Toast.LENGTH_SHORT).show()
        atualizar()
    }

    private fun leitorAtivo(): Boolean {
        val ativos = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val meu = ComponentName(this, LeitorCorridaService::class.java).flattenToString()
        return ativos.split(':').any { it.equals(meu, ignoreCase = true) }
    }

    private fun atualizar() {
        val ativo = leitorAtivo()
        status.text = if (ativo) "✅ Leitor ligado. Abra a 99 e fique online." else "❌ Leitor desligado. Toque no botão abaixo e ative \"Meta Corrida\"."
        status.setTextColor(Color.parseColor(if (ativo) "#1B8A3A" else "#C62828"))
        btnAtivar.visibility = if (ativo) View.GONE else View.VISIBLE

        val c = dados.config
        val horas = dados.horasTrabalhadas
        val media = if (horas > 0.05) dados.total / horas else 0.0
        val metaDia = c.metaHoraDia * dados.horasJornada
        val falta = (metaDia - dados.total).coerceAtLeast(0.0)
        val gasolina = dados.kmDia * c.precoGasolina / c.consumoKmL
        val h = horas.toInt(); val m = ((horas - h) * 60).toInt()
        val ha = dados.horaAtual()
        val faltaHora = (ha.meta - ha.ganho).coerceAtLeast(0.0)
        val ganhos = dados.ganhosPorHora()
        val metas = dados.metasPorHora(ganhos)
        painel.text = buildString {
            append("${ha.numero}ª hora: R$ ${br(ha.ganho)} de R$ ${br(ha.meta)}")
            append(if (faltaHora > 0) "  •  falta R$ ${br(faltaHora)}" else "  •  batida ✓")
            append("  •  ${ha.minutosRestantes.toInt()} min restantes\n")
            for (i in 0 until ha.numero - 1) {
                val ok = ganhos[i] >= metas[i] - 0.01
                append("   ${i + 1}ª hora: R$ ${br(ganhos[i])} de R$ ${br(metas[i])} ${if (ok) "✓" else "✗"}\n")
            }
            append("\n")
            append("Faturado: R$ ${br(dados.total)}  (${dados.corridas} corridas)\n")
            append("Tempo trabalhado: ${h}h${"%02d".format(m)}\n")
            append("Média: R$ ${br(media)}/h  (meta R$ ${br(c.metaHoraDia)}/h)\n")
            append("Meta do dia: R$ ${br(metaDia)}  •  Falta: R$ ${br(falta)}\n")
            append("Gasolina estimada: R$ ${br(gasolina)} (${br(dados.kmDia)} km)")
        }
        btnJornada.text = if (dados.emJornada) "Pausar jornada" else "Iniciar jornada"
        val temLoc = LocalizacaoService.temPermissaoLocal(this)
        val temBg = android.os.Build.VERSION.SDK_INT < 30 ||
            checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        locStatus.text = (if (temLoc) "✅" else "❌") + " Localização permitida\n" +
            (if (temBg) "✅" else "❌") + " Localização o tempo todo\n" +
            (if (LocalizacaoService.rodando) "📍 Enviando a posição da moto" else "⏸ Compartilhamento desligado")
        btnPermLoc.visibility = if (temLoc) View.GONE else View.VISIBLE
        btnPermBg.visibility = if (temLoc && !temBg) View.VISIBLE else View.GONE
        if (dados.locAtiva && !LocalizacaoService.rodando && temLoc) try { LocalizacaoService.iniciar(this) } catch (_: Exception) {}
        diagTexto.text = if (dados.diagnostico) dados.ultimosTextos.ifBlank { "(nada lido ainda)" } else "(desligado)"
    }

    private val relogio = object : Runnable {
        override fun run() { atualizar(); handler.postDelayed(this, 30_000) }
    }

    override fun onResume() { super.onResume(); handler.post(relogio) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(relogio) }
}
