package com.navegador.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Mantém o GPS e os avisos funcionando quando outro app está na tela (rádio, música, câmera de ré).
 * Não faz contas: só diz ao Android que o Lob está em uso, com uma notificação fixa que tem o botão "Parar avisos".
 */
class ServicoAvisos : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(1, notificacao(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1, notificacao())
        } catch (e: Exception) {
            Log.w("LobFundo", "sem segundo plano", e)
            stopSelf()
        }
        if (intent?.action == PARAR) aoParar?.invoke()
        naFrente = true
        // pediram para parar antes de ele terminar de iniciar (parar antes disso derrubaria o app)
        if (!querido) stopSelf()
        return START_NOT_STICKY
    }

    override fun onCreate() { super.onCreate(); instancia = this }
    override fun onDestroy() { instancia = null; naFrente = false; super.onDestroy() }

    /** Fechou o app na lista de recentes: para tudo. */
    override fun onTaskRemoved(rootIntent: Intent?) { stopSelf() }

    private fun notificacao(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel(CANAL, "Avisos em segundo plano", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val fixo = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), fixo)
        val parar = PendingIntent.getService(this, 1, Intent(this, ServicoAvisos::class.java).setAction(PARAR), fixo)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CANAL) else Notification.Builder(this).setPriority(Notification.PRIORITY_LOW)
        @Suppress("DEPRECATION")
        return b.setSmallIcon(R.drawable.ic_arrow_up)
            .setContentTitle("Lob Navegação")
            .setContentText("Avisando radares e rota com o app em segundo plano")
            .setContentIntent(abrir)
            .setOngoing(true)
            .addAction(R.drawable.ic_close, "Parar avisos", parar)
            .build()
    }

    companion object {
        private const val CANAL = "avisos"
        private const val PARAR = "com.navegador.offline.PARAR"
        /** Chamado (na tela principal) quando a pessoa toca em "Parar avisos". */
        var aoParar: (() -> Unit)? = null

        private var instancia: ServicoAvisos? = null
        private var naFrente = false
        private var querido = false

        fun iniciar(ctx: Context) {
            if (querido && instancia != null) return
            querido = true
            val i = Intent(ctx, ServicoAvisos::class.java)
            try { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
            catch (e: Exception) { Log.w("LobFundo", "não iniciou", e) }
        }
        fun encerrar() { querido = false; if (naFrente) instancia?.stopSelf() }
    }
}
