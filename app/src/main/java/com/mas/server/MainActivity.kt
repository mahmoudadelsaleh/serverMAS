package com.mas.server

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var etPort: EditText

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        var name = "file"
        var size = 0L
        contentResolver.query(u, null, null, null, null)?.use { c ->
            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val si = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (ni >= 0) name = c.getString(ni) ?: "file"
                if (sizeIdxValid(si)) size = c.getLong(si)
            }
        }
        ServerStore.media.add(
            0,
            MediaItem(
                id = UUID.randomUUID().toString().take(8),
                title = name.substringBeforeLast("."),
                fileName = name,
                mimeType = contentResolver.getType(u) ?: "application/octet-stream",
                uriString = u.toString(),
                sizeBytes = size,
                publicAccess = true
            )
        )
        ServerStore.save(this)
        refresh()
    }

    private fun sizeIdxValid(idx: Int) = idx >= 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServerStore.init(this)

        val sv = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#070B14")) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 48)
        }
        sv.addView(col)

        val title = TextView(this).apply {
            text = "MAS Broadcast Server (إرسال فقط)"
            textSize = 22f
            setTextColor(Color.parseColor("#38BDF8"))
        }
        col.addView(title)

        tvStatus = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, 14, 0, 14)
        }
        col.addView(tvStatus)

        etPort = EditText(this).apply {
            hint = "البورت (1024 - 65535)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ServerStore.config.port.toString())
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        col.addView(etPort)

        col.addView(Button(this).apply {
            text = "تشغيل البث"
            setOnClickListener { sendService(ServerService.ACT_START) }
        })

        col.addView(Button(this).apply {
            text = "حفظ البورت وإعادة التشغيل"
            setOnClickListener {
                val p = etPort.text.toString().toIntOrNull()?.coerceIn(1024, 65535) ?: 9999
                ServerStore.config.port = p
                ServerStore.save(this@MainActivity)
                sendService(ServerService.ACT_RESTART)
            }
        })

        col.addView(Button(this).apply {
            text = "إيقاف البث"
            setOnClickListener { sendService(ServerService.ACT_STOP) }
        })

        col.addView(Button(this).apply {
            text = "نسخ رابط البث"
            setOnClickListener {
                val url = "http://${ip()}:${ServerStore.config.port}"
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("u", url))
                Toast.makeText(this@MainActivity, url, Toast.LENGTH_SHORT).show()
            }
        })

        col.addView(Button(this).apply {
            text = "فتح في المتصفح"
            setOnClickListener {
                val url = "http://${ip()}:${ServerStore.config.port}"
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        })

        col.addView(Button(this).apply {
            text = "+ إضافة ملف للبث"
            setOnClickListener { pick.launch(arrayOf("*/*")) }
        })

        val sp = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                ThemeMode.values().map { it.labelAr }
            )
            setSelection(ServerStore.config.themeMode.ordinal)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    ServerStore.config.themeMode = ThemeMode.values()[pos]
                    ServerStore.save(this@MainActivity)
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        col.addView(sp)

        setContentView(sv)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun sendService(action: String) {
        val port = etPort.text.toString().toIntOrNull()?.coerceIn(1024, 65535) ?: ServerStore.config.port
        val i = Intent(this, ServerService::class.java).apply {
            this.action = action
            putExtra(ServerService.EXTRA_PORT, port)
        }
        if (action == ServerService.ACT_STOP) {
            startService(i)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i)
        } else {
            startService(i)
        }
        tvStatus.postDelayed({ refresh() }, 500)
    }

    private fun refresh() {
        val eng = ServerService.engine
        val running = eng?.isRunning() == true
        val port = if (running) eng?.activePort ?: ServerStore.config.port else ServerStore.config.port
        val err = eng?.lastError ?: ServerService.lastError
        tvStatus.text = buildString {
            append("الوضع: بث بيانات (TX Server)\n")
            append("الحالة: ${if (running) "يعمل" else "متوقف"}\n")
            append("الرابط: http://${ip()}:$port\n")
            append("الجلسات: ${eng?.activeCount() ?: 0}/${ServerStore.config.maxUsers} | الملفات: ${ServerStore.media.size}")
            if (!err.isNullOrBlank()) append("\nخطأ: $err")
        }
    }

    private fun ip(): String = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress
    }.getOrNull() ?: "192.168.43.1"
}
