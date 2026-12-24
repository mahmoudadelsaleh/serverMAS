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
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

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
            updateNotification("خطأ تشغيل: $lastError")
        }

        return START_STICKY
    }

    override fun onDestroy() {
        stopAllProtocols()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startEnabledProtocols(
        cfg: ServerConfig,
        httpPort: Int,
        ftpPort: Int,
        rtspPort: Int
    ) {
        if (cfg.enableHttp) {
            if (engine == null) engine = ServerEngine(applicationContext)
            if (actionNeedsRestart(engine?.isRunning() == true, engine?.activePort, httpPort)) {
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

    private fun actionNeedsRestart(running: Boolean, currentPort: Int?, targetPort: Int): Boolean {
        return running && currentPort != null && currentPort != targetPort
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
        return if (parts.isEmpty()) "لا توجد بروتوكولات مفعلة" else parts.joinToString(" | ")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CH,
                "MAS Broadcast Server",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "خدمة بث البيانات المحلية (HTTP / FTP / RTSP)"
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
