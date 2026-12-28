package com.mas.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat

/**
 * Keeps the server alive while the phone is in a pocket or the screen is off.
 * The old version restarted a dataSync foreground service from onTaskRemoved,
 * which Android 12+ refuses and which crashed the app on some phones.
 */
class ServerService : Service() {

    companion object {
        const val CHANNEL_ID = "mas_server"
        const val NOTIFICATION_ID = 101

        const val ACTION_START = "com.mas.server.action.START"
        const val ACTION_STOP = "com.mas.server.action.STOP"
        const val ACTION_RESTART = "com.mas.server.action.RESTART"
        const val EXTRA_PORT = "port"

        @Volatile var server: HttpServer? = null
            private set
        @Volatile var lastError: String? = null
            private set

        fun isRunning(): Boolean = server?.isRunning() == true

        fun viewers(): List<ClientInfo> = server?.viewers() ?: emptyList()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val ticker = object : Runnable {
        override fun run() {
            updateNotification()
            handler.postDelayed(this, 5000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        if (action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }

        // The foreground notification has to exist before anything slow happens.
        startForeground(NOTIFICATION_ID, buildNotification("جارٍ التشغيل..."))
        acquireLocks()

        val cfg = Store.config()
        val port = (intent?.getIntExtra(EXTRA_PORT, cfg.port) ?: cfg.port).coerceIn(1024, 65535)
        Store.updateConfig { it.port = port }

        val engine = server ?: HttpServer(applicationContext).also { server = it }
        try {
            if (action == ACTION_RESTART && engine.isRunning()) {
                engine.restart(port)
            } else if (!engine.isRunning() || engine.activePort != port) {
                engine.stop()
                engine.start(port)
            }
            lastError = engine.lastError
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
        }

        if (engine.isRunning()) {
            Beacon.start(applicationContext, engine.activePort, Store.config().siteTitle)
        }
        updateNotification()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 5000L)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Nothing to do: START_STICKY brings the service back if the system kills
        // it, and starting a dataSync foreground service from the background is
        // not allowed on Android 12+.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun shutdown() {
        Beacon.stop()
        runCatching { server?.stop() }
        releaseLocks()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MAS:ServerWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire()
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                } else {
                    WifiManager.WIFI_MODE_FULL
                }
                wifiLock = wm.createWifiLock(mode, "MAS:ServerWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) wifiLock?.acquire()
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MAS Broadcast Server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "حالة الخادم والمتصلين"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification() {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.notify(NOTIFICATION_ID, buildNotification(summary()))
        }
    }

    private fun summary(): String {
        val cfg = Store.config()
        val engine = server
        if (engine == null || !engine.isRunning()) {
            return lastError ?: "الخادم متوقف"
        }
        val count = viewers().size
        return "http://" + (Net.primary()?.ip ?: "?") + ":" + engine.activePort + " · " + count + " متصل"
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle("MAS Broadcast Server")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
