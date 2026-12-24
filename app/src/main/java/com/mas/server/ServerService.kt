package com.mas.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class ServerService : Service() {

    companion object {
        const val CH = "mas_srv"
        const val NOTIF_ID = 101

        const val ACT_START = "START"
        const val ACT_RESTART = "RESTART"
        const val ACT_STOP = "STOP"

        const val EXTRA_PORT = "PORT"
        const val EXTRA_FTP_PORT = "FTP_PORT"
        const val EXTRA_RTSP_PORT = "RTSP_PORT"

        var engine: ServerEngine? = null
        var ftpServer: FtpMiniServer? = null
        var rtspServer: RtspSignalingServer? = null
        var lastError: String? = null
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        ServerStore.init(this)
        engine = ServerEngine(applicationContext)
        ftpServer = FtpMiniServer(applicationContext)
        rtspServer = RtspSignalingServer()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACT_START

        if (action == ACT_STOP) {
            stopAllProtocols()
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        acquireLocks()

        val cfg = ServerStore.config
        val httpPort = (intent?.getIntExtra(EXTRA_PORT, cfg.port) ?: cfg.port).coerceIn(1024, 65535)
        val ftpPort = (intent?.getIntExtra(EXTRA_FTP_PORT, cfg.ftpPort) ?: cfg.ftpPort).coerceIn(1024, 65535)
        val rtspPort = (intent?.getIntExtra(EXTRA_RTSP_PORT, cfg.rtspPort) ?: cfg.rtspPort).coerceIn(1024, 65535)

        cfg.port = httpPort
        cfg.ftpPort = ftpPort
        cfg.rtspPort = rtspPort
        ServerStore.save(this)

        val summary = buildSummaryText(cfg, httpPort, ftpPort, rtspPort)
        startForeground(NOTIF_ID, buildNotification(summary))

        try {
            lastError = null
            if (action == ACT_RESTART) {
                stopAllProtocols()
            }
            startEnabledProtocols(cfg, httpPort, ftpPort, rtspPort)
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
            updateNotification("تنبيه: $lastError")
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val cfg = ServerStore.config
        if (cfg.enableHttp || cfg.enableFtp || cfg.enableRtsp) {
            val i = Intent(applicationContext, ServerService::class.java).apply {
                action = ACT_START
                putExtra(EXTRA_PORT, cfg.port)
                putExtra(EXTRA_FTP_PORT, cfg.ftpPort)
                putExtra(EXTRA_RTSP_PORT, cfg.rtspPort)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                applicationContext.startForegroundService(i)
            } else {
                applicationContext.startService(i)
            }
        }
    }

    override fun onDestroy() {
        stopAllProtocols()
        releaseLocks()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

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

    private fun startEnabledProtocols(
        cfg: ServerConfig,
        httpPort: Int,
        ftpPort: Int,
        rtspPort: Int
    ) {
        if (cfg.enableHttp) {
            if (engine == null) engine = ServerEngine(applicationContext)
            if (engine?.isRunning() == true && engine?.activePort != httpPort) {
                engine?.restart(httpPort)
            } else {
                engine?.start(httpPort)
            }
        } else {
            engine?.stop()
        }

        if (cfg.enableFtp) {
            if (ftpServer == null) ftpServer = FtpMiniServer(applicationContext)
            ftpServer?.stop()
            ftpServer?.start(ftpPort)
        } else {
            ftpServer?.stop()
        }

        if (cfg.enableRtsp) {
            if (rtspServer == null) rtspServer = RtspSignalingServer()
            rtspServer?.stop()
            rtspServer?.start(rtspPort, httpPort)
        } else {
            rtspServer?.stop()
        }
    }

    private fun stopAllProtocols() {
        runCatching { engine?.stop() }
        runCatching { ftpServer?.stop() }
        runCatching { rtspServer?.stop() }
    }

    private fun buildSummaryText(cfg: ServerConfig, httpPort: Int, ftpPort: Int, rtspPort: Int): String {
        val parts = mutableListOf<String>()
        if (cfg.enableHttp) parts.add("HTTP:$httpPort")
        if (cfg.enableFtp) parts.add("FTP:$ftpPort")
        if (cfg.enableRtsp) parts.add("RTSP:$rtspPort")
        return if (parts.isEmpty()) "كل البروتوكولات متوقفة" else parts.joinToString(" | ")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CH,
                "MAS Broadcast Server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "بث دائم محلي (HTTP / FTP / RTSP)"
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("MAS Broadcast Server (TX)")
            .setContentText(text)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            mgr.notify(NOTIF_ID, buildNotification(text))
        }
    }
}
