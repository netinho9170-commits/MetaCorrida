package br.com.metacorrida

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Quando o celular liga, volta a enviar a localização (se estiver ativado). */
class AoLigarCelular : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Dados(ctx).locAtiva) {
            try { LocalizacaoService.iniciar(ctx) } catch (_: Exception) {}
        }
    }
}
