package com.mas.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class ServerService : Service() {

    companion object {
        const val CH = "mas_srv"
        const val ACT_START = "START"
        const val ACT_RESTART = "RESTART"
        const val ACT_STOP = "STOP"
        const val EXTRA_PORT = "PORT"

        var engine: ServerEngine? = null
        var lastError: String? = null
    }

    override fun onCreate() {
        super.onCreate()
        ServerStore.init(this)
        engine = ServerEngine(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            mgr.createNotificationChannel(
                NotificationChannel(CH, "MAS Broadcast Server", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACT_START
        val port = (intent?.getIntExtra(EXTRA_PORT, ServerStore.config.port) ?: ServerStore.config.port)
            .coerceIn(1024, 65535)

        if (action == ACT_STOP) {
            engine?.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notif: Notification = NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("MAS Broadcast Server (TX)")
            .setContentText("يبث على المنفذ $port")
            .setOngoing(true)
            .build()

        startForeground(1, notif)
        try {
            lastError = null
            if (action == ACT_RESTART) {
                engine?.restart(port)
            } else {
                engine?.start(port)
            }
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
