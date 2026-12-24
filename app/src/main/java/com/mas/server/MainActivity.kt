package com.mas.server

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        ServerStore.init(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 48)
            setBackgroundColor(Color.parseColor("#070B14"))
        }
        val tv = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            text = "MAS Server\nhttp://${ip()}:${ServerStore.config.port}"
        }
        col.addView(tv)
        col.addView(Button(this).apply {
            text = "نسخ الرابط"
            setOnClickListener {
                val url = "http://${ip()}:${ServerStore.config.port}"
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("u", url))
                Toast.makeText(this@MainActivity, url, Toast.LENGTH_SHORT).show()
            }
        })
        setContentView(col)
    }
    private fun ip() = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress
    }.getOrNull() ?: "192.168.43.1"
}