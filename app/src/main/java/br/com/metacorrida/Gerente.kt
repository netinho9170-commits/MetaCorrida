package br.com.metacorrida

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Gerente da hora: acompanha cada hora de trabalho e avisa (notificação + voz):
 *  - quando uma hora fecha: quanto fez, se bateu a meta e qual a meta da próxima hora
 *  - na metade da hora: quanto já fez e quanto falta
 *  - faltando 15 minutos: o valor mínimo de corrida que ainda fecha a hora
 * Tudo funciona sem internet.
 */
class Gerente(private val ctx: Context, private val dados: Dados, private val mostrarNaTela: (String) -> Unit) {

    private val canal = "gerente_hora"
    private var tts: TextToSpeech? = null
    private var ttsPronto = false
    private var idNotif = 100

    init {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(canal, "Gerente da hora", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Avisos de meta a cada hora de trabalho" })
        }
        tts = TextToSpeech(ctx.applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("pt", "BR")
                ttsPronto = true
            }
        }
    }

    fun encerrar() { tts?.shutdown(); tts = null }

    private fun br(v: Double) = String.format(Locale("pt", "BR"), "%.2f", v)

    /** "12 reais e 50 centavos" para a voz */
    private fun fala(v: Double): String {
        val cent = Math.round(v * 100)
        val r = cent / 100; val c = cent % 100
        return when {
            r == 0L -> "$c centavos"
            c == 0L -> "$r reais"
            else -> "$r reais e $c centavos"
        }
    }

    /** Chamado a cada 30 segundos pelo serviço. */
    fun verificar() {
        if (!dados.emJornada) return
        val h = dados.horaAtual()
        val n = h.numero
        val passados = 60 - h.minutosRestantes
        val falta = (h.meta - h.ganho).coerceAtLeast(0.0)

        // 1) Fechou a hora anterior
        if (n >= 2 && !dados.jaAvisou("fim${n - 1}")) {
            dados.marcarAviso("fim${n - 1}")
            val ganhos = dados.ganhosPorHora()
            val metas = dados.metasPorHora(ganhos)
            val g = ganhos[n - 2]; val m = metas[n - 2]
            val bateu = g >= m - 0.01
            val media = if (dados.horasTrabalhadas > 0.05) dados.total / dados.horasTrabalhadas else 0.0
            val subiu = h.meta > dados.config.metaHoraCorrida + 0.01
            val texto = "${n - 1}ª hora fechou: R$ ${br(g)} " +
                (if (bateu) "✓ meta batida!" else "✗ faltaram R$ ${br(m - g)}") +
                "\nMeta da ${n}ª hora: R$ ${br(h.meta)}" + (if (subiu) " (subiu para recuperar)" else "") +
                "\nDia: R$ ${br(dados.total)} • média R$ ${br(media)}/h"
            val voz = "Hora ${n - 1} fechada com ${fala(g)}. " +
                (if (bateu) "Meta batida! " else "Faltaram ${fala(m - g)}. ") +
                "Meta desta hora: ${fala(h.meta)}."
            avisar("Hora ${n - 1} fechada", texto, voz)
            return
        }

        // 2) Faltando 15 minutos (se ainda falta dinheiro)
        if (passados >= 45 && !dados.jaAvisou("q$n")) {
            dados.marcarAviso("q$n"); dados.marcarAviso("meio$n")
            if (falta > 0.01) {
                val texto = "Faltam ${h.minutosRestantes.toInt()} min e R$ ${br(falta)} na ${n}ª hora." +
                    "\nUma corrida de R$ ${br(falta)} ou mais, até uns 10 min, fecha a hora."
                val voz = "Faltam ${h.minutosRestantes.toInt()} minutos e ${fala(falta)}. " +
                    "Uma corrida de ${fala(falta)} fecha a hora."
                avisar("Reta final da ${n}ª hora", texto, voz)
            }
            return
        }

        // 3) Metade da hora
        if (passados >= 30 && !dados.jaAvisou("meio$n")) {
            dados.marcarAviso("meio$n")
            val texto: String; val voz: String
            if (falta > 0.01) {
                val ritmo = falta / (h.minutosRestantes / 60.0)
                texto = "Meia hora: R$ ${br(h.ganho)} de R$ ${br(h.meta)}.\nFaltam R$ ${br(falta)} em ${h.minutosRestantes.toInt()} min" +
                    " (corridas de R$ ${br(ritmo)}/h ou mais)."
                voz = "Meia hora. Você fez ${fala(h.ganho)}. Faltam ${fala(falta)}."
            } else {
                texto = "Meia hora e meta da ${n}ª hora já batida (R$ ${br(h.ganho)})! Agora é extra."
                voz = "Meia hora e meta já batida. Agora é extra."
            }
            avisar("Metade da ${n}ª hora", texto, voz)
        }
    }

    private fun avisar(titulo: String, texto: String, voz: String) {
        // Notificação
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = android.app.Notification.Builder(ctx, canal).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(titulo)
            .setContentText(texto.lineSequence().first())
            .setStyle(android.app.Notification.BigTextStyle().bigText(texto))
            .setAutoCancel(true)
            .build()
        try { nm.notify(idNotif++, notif) } catch (_: SecurityException) { /* sem permissão de notificação */ }
        // Cartão na tela por cima da 99
        mostrarNaTela("$titulo\n$texto")
        // Voz
        if (dados.falarAvisos && ttsPronto) tts?.speak(voz, TextToSpeech.QUEUE_ADD, null, "gerente$idNotif")
    }
}
