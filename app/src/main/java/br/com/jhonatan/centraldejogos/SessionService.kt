package br.com.jhonatan.centraldejogos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class SessionService : Service() {

    companion object {
        const val ACTION_START = "br.com.jhonatan.centraldejogos.START"
        const val ACTION_STOP = "br.com.jhonatan.centraldejogos.STOP"
        const val EXTRA_PKG = "pkg"
        const val EXTRA_LABEL = "label"
        const val CHANNEL_ID = "sessoes"
        const val NOTIF_ID = 1001

        fun start(context: Context, pkg: String, label: String) {
            val i = Intent(context, SessionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PKG, pkg)
                putExtra(EXTRA_LABEL, label)
            }
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            val i = Intent(context, SessionService::class.java).apply { action = ACTION_STOP }
            context.startService(i)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            updateNotification()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val pkg = intent.getStringExtra(EXTRA_PKG) ?: return START_NOT_STICKY
                val label = intent.getStringExtra(EXTRA_LABEL) ?: pkg
                // Encerra uma sessão anterior, se houver
                endSession()
                Store.setActiveSession(
                    this,
                    ActiveSession(pkg, label, System.currentTimeMillis(), Store.getMode(this))
                )
                createChannel()
                running = true
                startForegroundCompat()
                handler.post(ticker)
            }
            ACTION_STOP -> {
                endSession()
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun endSession() {
        val active = Store.getActiveSession(this) ?: return
        Store.setActiveSession(this, null)
        val end = System.currentTimeMillis()
        if (end - active.start >= 5000) {
            Store.addSession(
                this,
                GameSession(active.pkg, active.label, active.start, end, active.mode)
            )
        }
        running = false
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        endSession()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Sessões de jogo",
                NotificationManager.IMPORTANCE_LOW
            )
            ch.description = "Mostra o tempo da sessão de jogo em andamento"
            nm?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val active = Store.getActiveSession(this)
        val elapsed = if (active != null) System.currentTimeMillis() - active.start else 0L
        val stopIntent = Intent(this, SessionService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openIntent = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 1, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Jogando: ${active?.label ?: ""}")
            .setContentText("Tempo de sessão: ${formatDuration(elapsed)} — toque em Encerrar para salvar")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Encerrar", stopPi)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIF_ID, buildNotification())
    }
}
