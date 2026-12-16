package br.com.metacorrida

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Envia a localização da moto para o Firebase, para o DONO ver no mapa.
 *
 * TRANSPARENTE: enquanto roda, mostra uma notificação fixa dizendo que a
 * localização está sendo compartilhada e com quem. Nada é escondido de quem usa o celular.
 *
 * Funciona sem internet guardando os pontos e enviando quando a conexão volta.
 */
class LocalizacaoService : Service(), LocationListener {

    companion object {
        @Volatile var rodando = false
        private const val CANAL = "localizacao"
        private const val ID = 9

        fun iniciar(ctx: Context) {
            val i = Intent(ctx, LocalizacaoService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun parar(ctx: Context) { ctx.stopService(Intent(ctx, LocalizacaoService::class.java)) }

        fun temPermissaoLocal(ctx: Context) =
            ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private lateinit var dados: Dados
    private lateinit var lm: LocationManager
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var ultimoEnvioMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        dados = Dados(this)
        lm = getSystemService(LOCATION_SERVICE) as LocationManager

        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CANAL, "Localização da moto", NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)   // sem bolinha no ícone do app
                    enableVibration(false)
                    setSound(null, null)
                })
        }
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val dono = dados.locDono.ifBlank { "o dono da moto" }
val notif = Notification.Builder(this, CANAL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Localização compartilhada com $dono")
            .setContentText("Toque para ligar ou desligar.")
            .setContentIntent(abrir)
            .setOngoing(true)
            .setPriority(Notification.PRIORITY_MIN)   // silenciosa, fica recolhida embaixo
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_SECRET) // não aparece na tela bloqueada
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(ID, notif)
        }

        iniciarGps()
        rodando = true
    }

    private fun iniciarGps() {
        if (!temPermissaoLocal(this)) return
        val intervalo = (dados.locIntervalo * 1000L).coerceAtLeast(10_000L)
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalo, 15f, this, Looper.getMainLooper())
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, intervalo, 15f, this, Looper.getMainLooper())
        } catch (_: SecurityException) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // tenta esvaziar a fila guardada quando o serviço (re)inicia
        executor.execute { enviarFila() }
        return START_STICKY
    }

    override fun onDestroy() {
        rodando = false
        try { lm.removeUpdates(this) } catch (_: Exception) {}
        executor.shutdown()
        super.onDestroy()
    }

    // ---------------- Localização ----------------

    override fun onLocationChanged(loc: Location) {
        val agora = System.currentTimeMillis()
        val intervalo = (dados.locIntervalo * 1000L).coerceAtLeast(10_000L)
        if (agora - ultimoEnvioMs < intervalo - 2000) return
        ultimoEnvioMs = agora

        val velKmh = if (loc.hasSpeed()) (loc.speed * 3.6).toInt() else -1
        val ts = agora / 1000
        val ponto = """{"lat":${loc.latitude},"lng":${loc.longitude},"ts":$ts,"vel":$velKmh}"""
        dados.enfileirarLocal(ponto)
        executor.execute { enviarFila() }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    // ---------------- Envio ao Firebase (REST, sem biblioteca) ----------------

    private fun enviarFila() {
        val base = dados.locUrl.trim().removeSuffix("/")
        val codigo = dados.locCodigo.trim()
        val nome = dados.locNome.trim().ifBlank { "moto" }
        if (base.isBlank() || codigo.isBlank()) return

        val fila = dados.filaLocal()
        if (fila.isEmpty()) return
        val restantes = ArrayList<String>()
        var ultimo: String? = null
        for ((i, ponto) in fila.withIndex()) {
            val ts = Regex(""""ts":(\d+)""").find(ponto)?.groupValues?.get(1) ?: continue
            val okHist = put("$base/t/$codigo/motos/$nome/historico/$ts.json", ponto)
            if (okHist) { if (i == fila.size - 1) ultimo = ponto } else restantes.add(ponto)
        }
        // posição atual (sempre a última conhecida)
        (ultimo ?: fila.last()).let { put("$base/t/$codigo/motos/$nome/atual.json", it) }
        dados.salvarFilaLocal(restantes)
    }

    private fun put(url: String, corpo: String): Boolean {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "PUT"
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { o: OutputStream -> o.write(corpo.toByteArray()) }
            val ok = c.responseCode in 200..299
            c.disconnect()
            ok
        } catch (_: Exception) { false }
    }
}
