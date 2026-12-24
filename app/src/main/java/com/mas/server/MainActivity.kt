package com.mas.server

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvUrl: TextView
    private lateinit var etPort: EditText
    private lateinit var etFtpPort: EditText
    private lateinit var etRtspPort: EditText
    private lateinit var swHttp: Switch
    private lateinit var swFtp: Switch
    private lateinit var swRtsp: Switch
    private lateinit var usersContainer: LinearLayout
    private lateinit var mediaContainer: LinearLayout

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        var name = "file"
        var size = 0L
        contentResolver.query(u, null, null, null, null)?.use { c ->
            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val si = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (ni >= 0) name = c.getString(ni) ?: "file"
                if (si >= 0) size = c.getLong(si)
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
        renderAll()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServerStore.init(this)

        val sv = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#070B14"))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 42, 28, 56)
        }
        sv.addView(root)

        val header = cardBox("#0E1A30", "#1E3A5F").apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_mas_prism)
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        titleCol.addView(TextView(this).apply {
            text = "MAS Broadcast Server"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
        })
        titleCol.addView(TextView(this).apply {
            text = "بث دائم • HTTP / FTP / RTSP • تحكم بالصلاحيات"
            textSize = 12.5f
            setTextColor(Color.parseColor("#93A7C7"))
        })
        header.addView(iconView)
        header.addView(titleCol)
        root.addView(header)

        val statusCard = cardBox("#0D1628", "#223659")
        tvStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        tvUrl = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, dp(6), 0, dp(10))
        }
        etPort = styledEditText("بورت HTTP (1024 - 65535)", InputType.TYPE_CLASS_NUMBER).apply {
            setText(ServerStore.config.port.toString())
        }
        statusCard.addView(tvStatus)
        statusCard.addView(tvUrl)
        statusCard.addView(etPort)

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row1.addView(styledButton("تشغيل", "#15803D").apply {
            layoutParams = weightParams()
            setOnClickListener { sendService(ServerService.ACT_START) }
        })
        row1.addView(spaceH(8))
        row1.addView(styledButton("إعادة بالبورت", "#0284C7").apply {
            layoutParams = weightParams()
            setOnClickListener { sendService(ServerService.ACT_RESTART) }
        })
        row1.addView(spaceH(8))
        row1.addView(styledButton("إيقاف", "#991B1B").apply {
            layoutParams = weightParams()
            setOnClickListener { sendService(ServerService.ACT_STOP) }
        })
        statusCard.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        row2.addView(styledButton("نسخ الرابط", "#1E293B").apply {
            layoutParams = weightParams()
            setOnClickListener {
                val url = currentUrl()
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("url", url))
                Toast.makeText(this@MainActivity, "تم نسخ $url", Toast.LENGTH_SHORT).show()
            }
        })
        row2.addView(spaceH(8))
        row2.addView(styledButton("فتح في المتصفح", "#1D4ED8").apply {
            layoutParams = weightParams()
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl())))
            }
        })
        statusCard.addView(row2)

        val qrBtn = styledButton("عرض QR الدخول", "#0F766E").apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener {
                val bmp = QrGenerator.createBitmap(currentUrl(), 540)
                val iv = ImageView(this@MainActivity).apply {
                    setImageBitmap(bmp)
                    setPadding(32, 32, 32, 32)
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("امسح للاتصال بالسيرفر")
                    .setMessage(currentUrl())
                    .setView(iv)
                    .setPositiveButton("إغلاق", null)
                    .show()
            }
        }
        statusCard.addView(qrBtn)
        root.addView(statusCard)

        val protoCard = cardBox("#0D1628", "#223659")
        protoCard.addView(sectionTitle("البروتوكولات (HTTP / FTP / RTSP)"))

        swHttp = Switch(this).apply {
            text = "تفعيل HTTP (الواجهة والبث)"
            setTextColor(Color.WHITE)
            isChecked = ServerStore.config.enableHttp
        }
        swFtp = Switch(this).apply {
            text = "تفعيل FTP (نقل الملفات)"
            setTextColor(Color.WHITE)
            isChecked = ServerStore.config.enableFtp
        }
        swRtsp = Switch(this).apply {
            text = "تفعيل RTSP (إشارة البث)"
            setTextColor(Color.WHITE)
            isChecked = ServerStore.config.enableRtsp
        }
        etFtpPort = styledEditText("بورت FTP (افتراضي 2121)", InputType.TYPE_CLASS_NUMBER).apply {
            setText(ServerStore.config.ftpPort.toString())
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        etRtspPort = styledEditText("بورت RTSP (افتراضي 8554)", InputType.TYPE_CLASS_NUMBER).apply {
            setText(ServerStore.config.rtspPort.toString())
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        protoCard.addView(swHttp)
        protoCard.addView(swFtp)
        protoCard.addView(swRtsp)
        protoCard.addView(etFtpPort)
        protoCard.addView(etRtspPort)
        protoCard.addView(styledButton("حفظ وتطبيق البروتوكولات", "#6D28D9").apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { sendService(ServerService.ACT_RESTART) }
        })
        root.addView(protoCard)

        val authCard = cardBox("#0D1628", "#223659")
        authCard.addView(sectionTitle("الدخول والواجهة"))

        val sp = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                ThemeMode.values().map { it.labelAr }
            )
            setSelection(ServerStore.config.themeMode.ordinal)
            setBackgroundColor(Color.parseColor("#16233B"))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    ServerStore.config.themeMode = ThemeMode.values()[pos]
                    ServerStore.save(this@MainActivity)
                    renderAll()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        authCard.addView(sp)

        val etMaxUsers = styledEditText("الحد الأقصى للمستخدمين", InputType.TYPE_CLASS_NUMBER).apply {
            setText(ServerStore.config.maxUsers.toString())
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        val swGuest = Switch(this).apply {
            text = "السماح بالدخول المجهول (Guest)"
            setTextColor(Color.WHITE)
            isChecked = ServerStore.config.allowGuest
            setPadding(0, dp(10), 0, dp(4))
        }
        val swAuth = Switch(this).apply {
            text = "إجبار تسجيل الدخول قبل العرض"
            setTextColor(Color.WHITE)
            isChecked = ServerStore.config.requireAuth
            setPadding(0, dp(4), 0, dp(10))
        }
        authCard.addView(etMaxUsers)
        authCard.addView(swGuest)
        authCard.addView(swAuth)
        authCard.addView(styledButton("حفظ إعدادات الدخول", "#0369A1").apply {
            setOnClickListener {
                ServerStore.config.maxUsers = etMaxUsers.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 10
                ServerStore.config.allowGuest = swGuest.isChecked
                ServerStore.config.requireAuth = swAuth.isChecked
                ServerStore.save(this@MainActivity)
                Toast.makeText(this@MainActivity, "تم حفظ إعدادات الدخول", Toast.LENGTH_SHORT).show()
                renderAll()
            }
        })
        root.addView(authCard)

        val usersCard = cardBox("#0D1628", "#223659")
        usersCard.addView(sectionTitle("المستخدمون وحسابات الدخول"))
        val etUser = styledEditText("اسم المستخدم", InputType.TYPE_CLASS_TEXT)
        val etPass = styledEditText("كلمة المرور", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        val cbAdmin = CheckBox(this).apply {
            text = "صلاحية أدمن (يرى كل الملفات)"
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        usersCard.addView(etUser)
        usersCard.addView(etPass)
        usersCard.addView(cbAdmin)
        usersCard.addView(styledButton("+ إضافة مستخدم", "#15803D").apply {
            setOnClickListener {
                val u = etUser.text.toString().trim()
                val p = etPass.text.toString().trim()
                if (u.isEmpty() || p.isEmpty()) {
                    Toast.makeText(this@MainActivity, "أدخل اسم المستخدم وكلمة المرور", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                ServerStore.users.removeAll { it.username == u }
                ServerStore.users.add(UserAccount(u, p, cbAdmin.isChecked))
                ServerStore.save(this@MainActivity)
                etUser.setText("")
                etPass.setText("")
                cbAdmin.isChecked = false
                renderAll()
            }
        })
        usersContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        usersCard.addView(usersContainer)
        root.addView(usersCard)

        val mediaCard = cardBox("#0D1628", "#223659")
        mediaCard.addView(sectionTitle("المحتوى وصلاحيات الوصول"))
        mediaCard.addView(styledButton("+ إضافة ملف (فيديو/صور/صوت/نصوص/ZIP)", "#0284C7").apply {
            setOnClickListener { pick.launch(arrayOf("*/*")) }
        })
        mediaContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        mediaCard.addView(mediaContainer)
        root.addView(mediaCard)

        setContentView(sv)
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        renderAll()
    }

    private fun replaceMediaItem(index: Int, updated: MediaItem) {
        if (index in ServerStore.media.indices) {
            ServerStore.media[index] = updated
            ServerStore.save(this)
            renderAll()
        }
    }

    private fun renderAll() {
        val cfg = ServerStore.config
        val eng = ServerService.engine
        val running = eng?.isRunning() == true
        val port = if (running) eng?.activePort ?: cfg.port else cfg.port
        val err = eng?.lastError ?: ServerService.lastError
        val host = ip()

        tvStatus.text = buildString {
            append("الوضع: بث (TX) | الواجهة: ${cfg.themeMode.labelAr}\n")
            append("HTTP: ${if (running && cfg.enableHttp) "يعمل ($port)" else "متوقف"} | ")
            append("FTP: ${if (ServerService.ftpServer?.isRunning() == true) "يعمل (${cfg.ftpPort})" else "متوقف"} | ")
            append("RTSP: ${if (ServerService.rtspServer?.isRunning() == true) "يعمل (${cfg.rtspPort})" else "متوقف"}\n")
            append("المتصلون: ${eng?.activeCount() ?: 0}/${cfg.maxUsers} | الملفات: ${ServerStore.media.size}")
            if (!err.isNullOrBlank()) append("\nتنبيه: $err")
        }
        tvUrl.text = "http://$host:$port  •  ftp://$host:${cfg.ftpPort}  •  rtsp://$host:${cfg.rtspPort}/live"

        renderUsers()
        renderMedia()
    }

    private fun renderUsers() {
        usersContainer.removeAllViews()
        ServerStore.users.forEach { u ->
            val row = cardBox("#12203A", "#2A436E").apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val info = TextView(this).apply {
                layoutParams = weightParams()
                setTextColor(Color.WHITE)
                text = "${u.username} (${if (u.isAdmin) "أدمن" else "مستخدم"})"
            }
            row.addView(info)
            if (u.username != "admin") {
                row.addView(styledButton("حذف", "#7F1D1D").apply {
                    setOnClickListener {
                        ServerStore.users.removeAll { it.username == u.username }
                        ServerStore.media.forEach { it.allowedUsers.remove(u.username) }
                        ServerStore.save(this@MainActivity)
                        renderAll()
                    }
                })
            }
            usersContainer.addView(row)
        }
    }

    private fun renderMedia() {
        mediaContainer.removeAllViews()
        if (ServerStore.media.isEmpty()) {
            mediaContainer.addView(TextView(this).apply {
                text = "لا توجد ملفات مضافة بعد."
                setTextColor(Color.parseColor("#93A7C7"))
            })
            return
        }
        ServerStore.media.forEachIndexed { index, item ->
            val box = cardBox("#12203A", "#2A436E")
            val accessText = if (item.publicAccess) {
                "عام (يشمله المجهول والجميع)"
            } else {
                "مخصص: ${if (item.allowedUsers.isEmpty()) "الأدمن فقط" else item.allowedUsers.joinToString(", ")}"
            }
            box.addView(TextView(this).apply {
                text = "${item.title}  •  ${item.fileName}"
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
            })
            box.addView(TextView(this).apply {
                text = accessText
                textSize = 12.5f
                setTextColor(Color.parseColor("#7DD3FC"))
                setPadding(0, dp(4), 0, dp(8))
            })

            val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            btns.addView(styledButton(if (item.publicAccess) "جعله مخصصًا" else "جعله عامًا", "#0369A1").apply {
                layoutParams = weightParams()
                setOnClickListener {
                    replaceMediaItem(index, item.copy(publicAccess = !item.publicAccess))
                }
            })
            btns.addView(spaceH(6))
            btns.addView(styledButton("تحديد مستخدمين", "#334155").apply {
                layoutParams = weightParams()
                setOnClickListener { showUserPermissionsDialog(index, item) }
            })
            btns.addView(spaceH(6))
            btns.addView(styledButton("حذف", "#7F1D1D").apply {
                layoutParams = weightParams()
                setOnClickListener {
                    if (index in ServerStore.media.indices) {
                        ServerStore.media.removeAt(index)
                        ServerStore.save(this@MainActivity)
                        renderAll()
                    }
                }
            })
            box.addView(btns)
            mediaContainer.addView(box)
        }
    }

    private fun showUserPermissionsDialog(index: Int, item: MediaItem) {
        val candidates = ServerStore.users.filter { !it.isAdmin }
        if (candidates.isEmpty()) {
            Toast.makeText(this, "أضف مستخدمين عاديين أولًا", Toast.LENGTH_SHORT).show()
            return
        }
        val names = candidates.map { it.username }.toTypedArray()
        val updatedAllowed = item.allowedUsers.toMutableSet()
        val checked = candidates.map { updatedAllowed.contains(it.username) }.toBooleanArray()

        AlertDialog.Builder(this)
            .setTitle("صلاحيات: ${item.title}")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) updatedAllowed.add(names[which]) else updatedAllowed.remove(names[which])
            }
            .setPositiveButton("حفظ") { _, _ ->
                replaceMediaItem(index, item.copy(publicAccess = false, allowedUsers = updatedAllowed))
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun sendService(action: String) {
        val cfg = ServerStore.config
        cfg.enableHttp = swHttp.isChecked
        cfg.enableFtp = swFtp.isChecked
        cfg.enableRtsp = swRtsp.isChecked
        cfg.port = etPort.text.toString().toIntOrNull()?.coerceIn(1024, 65535) ?: cfg.port
        cfg.ftpPort = etFtpPort.text.toString().toIntOrNull()?.coerceIn(1024, 65535) ?: cfg.ftpPort
        cfg.rtspPort = etRtspPort.text.toString().toIntOrNull()?.coerceIn(1024, 65535) ?: cfg.rtspPort
        ServerStore.save(this)

        val i = Intent(this, ServerService::class.java).apply {
            this.action = action
            putExtra(ServerService.EXTRA_PORT, cfg.port)
            putExtra(ServerService.EXTRA_FTP_PORT, cfg.ftpPort)
            putExtra(ServerService.EXTRA_RTSP_PORT, cfg.rtspPort)
        }
        if (action == ServerService.ACT_STOP) {
            startService(i)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i)
        } else {
            startService(i)
        }
        tvStatus.postDelayed({ renderAll() }, 500)
    }

    private fun currentUrl(): String {
        val eng = ServerService.engine
        val p = if (eng?.isRunning() == true) eng.activePort else ServerStore.config.port
        return "http://${ip()}:$p"
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor("#38BDF8"))
        setPadding(0, 0, 0, dp(8))
    }

    private fun cardBox(bgHex: String, strokeHex: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        background = GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun styledEditText(hintText: String, inputTypeFlag: Int) = EditText(this).apply {
        hint = hintText
        inputType = inputTypeFlag
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#7C8FA9"))
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#08101E"))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), Color.parseColor("#2A436E"))
        }
    }

    private fun styledButton(label: String, bgHex: String) = Button(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13f
        background = GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = dp(10).toFloat()
        }
    }

    private fun weightParams() = LinearLayout.LayoutParams(0, -2, 1f)
    private fun spaceH(d: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(d), 1) }
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun ip(): String = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress
    }.getOrNull() ?: "192.168.43.1"
}
