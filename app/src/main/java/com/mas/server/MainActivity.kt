package com.mas.server

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvUrl: TextView
    private lateinit var tvCounts: TextView
    private lateinit var tvAddress: TextView
    private lateinit var tvIptv: TextView
    private lateinit var etPort: EditText
    private lateinit var btnAddress: View

    private lateinit var clientsContainer: LinearLayout
    private lateinit var clientsEmpty: TextView
    private lateinit var devicesContainer: LinearLayout
    private lateinit var devicesEmpty: TextView
    private lateinit var pairCodeLabel: TextView
    private lateinit var pairRequestsContainer: LinearLayout
    private var pairRequestsSignature: String = ""
    private lateinit var mediaContainer: LinearLayout
    private lateinit var mediaEmpty: TextView
    private lateinit var usersContainer: LinearLayout
    private lateinit var sectionsContainer: LinearLayout

    private lateinit var clientRows: Ui.Rows<ClientInfo>
    private lateinit var mediaRows: Ui.Rows<MediaItem>
    private lateinit var userRows: Ui.Rows<UserAccount>
    private lateinit var sectionRows: Ui.Rows<String>

    private val handler = Handler(Looper.getMainLooper())
    private var lastCategory: String = MediaItem.DEFAULT_CATEGORY
    private var cachedAddresses: List<Net.LocalAddress> = emptyList()
    private var devicesSignature: String = ""
    private var addressesAt: Long = 0L

    private val ticker = object : Runnable {
        override fun run() {
            refreshLive()
            handler.postDelayed(this, 1000L)
        }
    }

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        var name = "ملف"
        var size = 0L
        runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) cursor.getString(nameIndex)?.let { name = it }
                    if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
                }
            }
        }
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull() ?: "application/octet-stream"
        addMediaDialog(uri, name, size, mime)
    }

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        addFolderDialog(uri)
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Re-picks the same folder so the provider hands over a persisted write grant. */
    private var writeTargetId: String? = null
    private val pickWriteFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val targetId = writeTargetId
        writeTargetId = null
        if (uri == null || targetId == null) return@registerForActivityResult
        val item = Store.findMedia(targetId) ?: return@registerForActivityResult
        val sameFolder = runCatching {
            Documents.rootDocId(uri) == Documents.rootDocId(Uri.parse(item.uriString))
        }.getOrDefault(false)
        if (!sameFolder) {
            toast("ده مجلد تاني — اختار نفس المجلد المشارك")
            return@registerForActivityResult
        }
        val granted = runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            true
        }.getOrDefault(false)
        if (!granted) {
            toast("المكان ده مش بيسمح بالكتابة")
            return@registerForActivityResult
        }
        Store.updateMedia(item.copy(uriString = uri.toString(), writable = true))
        refreshMedia()
        toast("الكتابة اتفعّلت لـ " + item.title)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(Ui.BG))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(40))
        }
        scroll.addView(root)

        root.addView(buildHeader())
        root.addView(buildStatusCard())
        root.addView(buildClientsCard())
        root.addView(buildDevicesCard())
        root.addView(buildLibraryCard())
        root.addView(buildSectionsCard())
        root.addView(buildAccountsCard())
        root.addView(buildSettingsCard())
        root.addView(buildAboutCard())

        setContentView(scroll)
        // Keep the focus off the text fields so the keyboard never opens by itself.
        scroll.isFocusableInTouchMode = true
        scroll.requestFocus()
        askForNotificationPermission()
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000L)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    // ------------------------------------------------------------------ views

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_mas_prism)
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
        })
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        column.addView(TextView(this).apply {
            text = "MAS Broadcast Server"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(Ui.ACCENT))
        })
        column.addView(TextView(this).apply {
            text = "مكتبة ملفاتك على شبكة الموبايل"
            textSize = 12.5f
            setTextColor(Color.parseColor(Ui.MUTED))
        })
        header.addView(column)
        return header
    }

    private fun buildStatusCard(): View {
        val card = Ui.card(this)
        tvStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setLineSpacing(0f, 1.25f)
        }
        tvUrl = TextView(this).apply {
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(Ui.ACCENT))
            setPadding(0, dp(8), 0, dp(4))
        }
        tvCounts = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor(Ui.MUTED))
            setPadding(0, 0, 0, dp(10))
        }
        tvAddress = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor(Ui.MUTED))
        }
        etPort = Ui.field(this, "بورت HTTP", InputType.TYPE_CLASS_NUMBER).apply {
            setText(Store.config().port.toString())
        }

        card.addView(tvStatus)
        card.addView(tvUrl)

        val iptvRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(2))
        }
        tvIptv = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor(Ui.MUTED))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        iptvRow.addView(tvIptv, Ui.weight())
        iptvRow.addView(Ui.button(this, "نسخ IPTV", Ui.SLATE).apply {
            textSize = 11f
            setOnClickListener {
                val account = Store.users().firstOrNull { it.isAdmin } ?: Store.users().firstOrNull()
                if (account == null) toast("مفيش حساب") else showPlaylistDialog(account)
            }
        })
        card.addView(iptvRow)
        card.addView(tvCounts)

        val portRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        portRow.addView(etPort, Ui.weight())
        portRow.addView(Ui.gap(this, 8))
        portRow.addView(Ui.button(this, "تطبيق البورت", Ui.SLATE).apply {
            setOnClickListener { applyPortAndRestart() }
        })
        card.addView(portRow)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        actions.addView(Ui.button(this, "تشغيل", Ui.GREEN).apply {
            layoutParams = Ui.weight()
            setOnClickListener { startServer(ServerService.ACTION_START) }
        })
        actions.addView(Ui.gap(this, 8))
        actions.addView(Ui.button(this, "إيقاف", Ui.RED).apply {
            layoutParams = Ui.weight()
            setOnClickListener { stopServer() }
        })
        card.addView(actions)

        val actions2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        actions2.addView(Ui.button(this, "نسخ الرابط", "#1E293B").apply {
            layoutParams = Ui.weight()
            setOnClickListener { copyUrl() }
        })
        actions2.addView(Ui.gap(this, 8))
        actions2.addView(Ui.button(this, "فتح في المتصفح", "#1D4ED8").apply {
            layoutParams = Ui.weight()
            setOnClickListener { openInBrowser() }
        })
        card.addView(actions2)

        val actions3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        actions3.addView(Ui.button(this, "عرض QR للدخول", "#0F766E").apply {
            layoutParams = Ui.weight()
            setOnClickListener { showQr() }
        })
        actions3.addView(Ui.gap(this, 8))
        btnAddress = Ui.button(this, "تغيير العنوان", Ui.SLATE).apply {
            layoutParams = Ui.weight()
            setOnClickListener { showAddressPicker() }
        }
        actions3.addView(btnAddress)
        card.addView(actions3)
        card.addView(tvAddress)
        return card
    }

    private fun buildClientsCard(): View {
        val card = Ui.card(this)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = Ui.sectionTitle(this, "المتصلون الآن")
        header.addView(title, Ui.weight())
        header.addView(Ui.button(this, "مسح المحظورين", Ui.SLATE).apply {
            textSize = 11f
            setOnClickListener {
                ServerService.server?.clearBlocks()
                toast("تم مسح قائمة الحظر")
            }
        })
        card.addView(header)
        clientsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        clientsEmpty = Ui.label(this, "لا يوجد أحد متصل دلوقتي.")
        card.addView(clientsEmpty)
        card.addView(clientsContainer)
        clientRows = Ui.Rows(
            clientsContainer,
            { it.key },
            { buildClientRow() },
            { view, info -> bindClientRow(view, info) }
        )
        return card
    }

    private fun buildClientRow(): View {
        val row = Ui.rowBox(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            tag = "name"
        })
        column.addView(TextView(this).apply {
            setTextColor(Color.parseColor(Ui.MUTED))
            textSize = 11.5f
            tag = "meta"
        })
        row.addView(column, Ui.weight())
        row.addView(Ui.button(this, "طرد", Ui.RED).apply {
            textSize = 12f
            tag = "kick"
        })
        return row
    }

    private fun bindClientRow(view: View, info: ClientInfo) {
        val row = view as LinearLayout
        val column = row.getChildAt(0) as LinearLayout
        (column.getChildAt(0) as TextView).text = info.username
        (column.getChildAt(1) as TextView).text = info.address + " · متصل " + Fmt.ago(info.connectedAt)
        (row.getChildAt(1) as TextView).apply {
            setOnClickListener {
                ServerService.server?.kick(info.key)
                toast("تم طرد " + info.username)
                refreshLive()
            }
        }
    }


    /** Phones that run the client app: pairing code, and the list of paired devices. */
    private fun buildDevicesCard(): View {
        val card = Ui.card(this)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(Ui.sectionTitle(this, "تطبيق الكلاينت"), Ui.weight())
        header.addView(Ui.button(this, "فتح الإقران", "#0F766E").apply {
            textSize = 11f
            setOnClickListener { openPairingDialog() }
        })
        card.addView(header)
        card.addView(Ui.label(this, "أي موبايل عليه تطبيق MAS Client بيلاقي الخادم لوحده على نفس الشبكة. للربط: افتح الإقران هنا، واكتب الـ6 أرقام في التطبيق.", 11.5f))
        pairCodeLabel = Ui.label(this, "", 15f, Ui.TEXT).apply {
            setPadding(0, dp(8), 0, dp(2))
            visibility = View.GONE
        }
        card.addView(pairCodeLabel)
        pairRequestsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(pairRequestsContainer)
        devicesEmpty = Ui.label(this, "مفيش أجهزة مربوطة لسه.")
        card.addView(devicesEmpty)
        devicesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(devicesContainer)
        return card
    }


    private fun refreshPairRequests() {
        if (!::pairRequestsContainer.isInitialized) return
        val pending = Store.pendingPairs()
        val signature = pending.joinToString("|") { it.id }
        if (signature == pairRequestsSignature) return
        pairRequestsSignature = signature
        pairRequestsContainer.removeAllViews()
        pending.forEach { request ->
            val row = Ui.rowBox(this)
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            column.addView(TextView(this).apply {
                text = "طلب إقران من: " + request.name
                setTextColor(Color.WHITE)
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
            })
            column.addView(TextView(this).apply {
                text = "لو مش عارفه، ارفض الطلب."
                setTextColor(Color.parseColor(Ui.MUTED))
                textSize = 11f
            })
            row.addView(column, Ui.weight())
            row.addView(Ui.button(this, "موافقة", "#0F766E").apply {
                textSize = 12f
                setOnClickListener {
                    Store.approvePair(request.id)
                    toast("تمت الموافقة على " + request.name)
                    pairRequestsSignature = ""
                    refreshPairRequests()
                    refreshDevices(true)
                }
            })
            row.addView(Ui.gap(this, 6))
            row.addView(Ui.button(this, "رفض", Ui.RED).apply {
                textSize = 12f
                setOnClickListener {
                    Store.rejectPair(request.id)
                    toast("تم رفض الطلب")
                    pairRequestsSignature = ""
                    refreshPairRequests()
                }
            })
            pairRequestsContainer.addView(row)
        }
    }

    private fun openPairingDialog() {
        if (!ServerService.isRunning()) {
            toast("شغّل الخادم الأول")
            return
        }
        val code = Store.openPairing()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        box.addView(TextView(this).apply {
            text = code
            setTextColor(Color.WHITE)
            textSize = 40f
            letterSpacing = 0.25f
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
        })
        box.addView(Ui.label(this, "اكتب الرقم ده في تطبيق الكلاينت. صالح 5 دقايق ولجهاز واحد بس.", 11.5f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("إقران جهاز")
            .setView(box)
            .setPositiveButton("قفل الإقران") { _, _ ->
                Store.closePairing()
                toast("الإقران اتقفل")
            }
            .setNegativeButton("تم") { _, _ -> refreshDevices() }
            .show()
        refreshDevices()
        refreshPairRequests()
    }

    private fun refreshDevices(force: Boolean = false) {
        if (!::devicesContainer.isInitialized) return
        val container = devicesContainer
        val empty = devicesEmpty
        val devices = Store.devices()
        val signature = devices.joinToString("|") { it.id + ":" + it.lastSeen }
        if (!force && signature == devicesSignature) return
        devicesSignature = signature
        empty.visibility = if (devices.isEmpty()) View.VISIBLE else View.GONE
        container.removeAllViews()
        devices.forEach { device ->
            val row = Ui.rowBox(this)
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            column.addView(TextView(this).apply {
                text = device.name
                setTextColor(Color.WHITE)
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
            })
            column.addView(TextView(this).apply {
                text = "اتضاف " + Fmt.ago(device.createdAt) +
                    (if (device.lastSeen > 0L) " · آخر استخدام " + Fmt.ago(device.lastSeen) else "")
                setTextColor(Color.parseColor(Ui.MUTED))
                textSize = 11f
            })
            row.addView(column, Ui.weight())
            row.addView(Ui.button(this, "إزالة", Ui.RED).apply {
                textSize = 12f
                setOnClickListener {
                    Store.removeDevice(device.id)
                    toast("تم إزالة " + device.name)
                    refreshDevices(true)
                }
            })
            container.addView(row)
        }
    }


    private fun buildAboutCard(): View {
        val card = Ui.card(this)
        card.addView(Ui.sectionTitle(this, "MAS Server"))
        card.addView(Ui.label(this, "المطور: محمود عادل", 13f, Ui.TEXT))
        return card
    }

    private fun buildLibraryCard(): View {
        val card = Ui.card(this)
        card.addView(Ui.sectionTitle(this, "المحتوى على الموقع"))
        card.addView(Ui.button(this, "+ إضافة ملف (فيديو / صورة / صوت / PDF / أي ملف)", Ui.BLUE).apply {
            setOnClickListener { pickFile.launch(arrayOf("*/*")) }
        })
        card.addView(Ui.button(this, "+ مشاركة مجلد من الذاكرة أو كارت الميموري", "#0F766E").apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { pickFolder.launch(null) }
        })
        card.addView(Ui.label(this, "الملفات بتتشارك من مكانها الأصلي، من غير نسخ ولا نقل.", 11.5f).apply {
            setPadding(0, dp(8), 0, 0)
        })
        mediaContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        mediaEmpty = Ui.label(this, "لسه مفيش ملفات. اضغط إضافة ملف.")
        card.addView(mediaEmpty)
        card.addView(mediaContainer)
        mediaRows = Ui.Rows(
            mediaContainer,
            { it.id },
            { buildMediaRow() },
            { view, item -> bindMediaRow(view, item) }
        )
        return card
    }

    private fun buildMediaRow(): View {
        val box = Ui.rowBox(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        box.addView(TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14.5f
            setTypeface(typeface, Typeface.BOLD)
            tag = "title"
        })
        box.addView(TextView(this).apply {
            setTextColor(Color.parseColor(Ui.MUTED))
            textSize = 11.5f
            setPadding(0, dp(3), 0, 0)
            tag = "meta"
        })
        box.addView(TextView(this).apply {
            setTextColor(Color.parseColor("#7DD3FC"))
            textSize = 11.5f
            setPadding(0, dp(3), 0, dp(8))
            tag = "access"
        })
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.button(this, "تعديل", Ui.SLATE).apply {
            layoutParams = Ui.weight()
            tag = "edit"
        })
        buttons.addView(Ui.gap(this, 6))
        buttons.addView(Ui.button(this, "الصلاحيات", "#1E40AF").apply {
            layoutParams = Ui.weight()
            tag = "perm"
        })
        buttons.addView(Ui.gap(this, 6))
        buttons.addView(Ui.button(this, "الاسم", Ui.SLATE).apply {
            layoutParams = Ui.weight()
            tag = "rename"
        })
        buttons.addView(Ui.gap(this, 6))
        buttons.addView(Ui.button(this, "حذف", Ui.RED).apply {
            layoutParams = Ui.weight()
            tag = "del"
        })
        box.addView(buttons)
        return box
    }

    private fun bindMediaRow(view: View, item: MediaItem) {
        val box = view as LinearLayout
        (box.getChildAt(0) as TextView).text = item.title
        (box.getChildAt(1) as TextView).text = if (item.isFolder) {
            val grant = runCatching { Documents.hasGrant(this, Uri.parse(item.uriString)) }.getOrDefault(false)
            "مجلد مشترك · " + (if (item.writable) "قراءة وكتابة" else "قراءة فقط") + " · " +
                item.entryNames.size + " عنصر معروف · " + Fmt.date(item.addedAt) +
                (if (grant) "" else " · الصلاحية اتلغت، أضف المجلد تاني")
        } else {
            Fmt.kindLabel(item.mimeType, item.fileName) + " · " + Fmt.size(item.sizeBytes) + " · " + Fmt.date(item.addedAt)
        }
        (box.getChildAt(2) as TextView).text = accessText(item)
        val buttons = box.getChildAt(3) as LinearLayout
        (buttons.getChildAt(0) as TextView).setOnClickListener { editMediaDialog(item) }
        (buttons.getChildAt(2) as TextView).setOnClickListener { permissionsDialog(item) }
        val nameButton = buttons.getChildAt(4) as TextView
        if (item.isFolder) {
            nameButton.text = "تصفح"
            nameButton.setOnClickListener { openFolderBrowser(item) }
        } else {
            nameButton.text = "اسم الملف"
            nameButton.setOnClickListener { renameFileDialog(item) }
        }
        (buttons.getChildAt(6) as TextView).setOnClickListener { confirmDelete(item) }
    }

    private fun accessText(item: MediaItem): String = when {
        item.publicAccess -> "القسم: " + Fmt.sectionOf(item) + " · متاح للجميع (حتى الزائر)"
        item.allowedUsers.isEmpty() -> "القسم: " + Fmt.sectionOf(item) + " · خاص بالأدمن فقط"
        else -> "القسم: " + Fmt.sectionOf(item) + " · متاح لـ " + item.allowedUsers.joinToString("، ")
    }

    private fun buildSectionsCard(): View {
        val card = Ui.card(this)
        card.addView(Ui.sectionTitle(this, "الأقسام"))
        card.addView(Ui.label(this, "أي ملف من غير قسم بيتجمع لوحده حسب النوع. من هنا تغيّر الاسم أو ترتّب الأقسام.", 11.5f))
        sectionsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(sectionsContainer)
        sectionRows = Ui.Rows(
            sectionsContainer,
            { it },
            { buildSectionRow() },
            { view, name -> bindSectionRow(view, name) }
        )
        return card
    }

    private fun buildSectionRow(): View {
        val row = Ui.rowBox(this)
        row.addView(TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            tag = "name"
        }, Ui.weight())
        row.addView(Ui.button(this, "▲", Ui.SLATE).apply {
            textSize = 11f
            tag = "up"
        })
        row.addView(Ui.gap(this, 4))
        row.addView(Ui.button(this, "▼", Ui.SLATE).apply {
            textSize = 11f
            tag = "down"
        })
        row.addView(Ui.gap(this, 4))
        row.addView(Ui.button(this, "تعديل", "#1E40AF").apply {
            textSize = 11f
            tag = "edit"
        })
        return row
    }

    private fun bindSectionRow(view: View, name: String) {
        val row = view as LinearLayout
        (row.getChildAt(0) as TextView).text = name
        (row.getChildAt(1) as TextView).setOnClickListener {
            Store.moveSection(name, -1)
            refreshSections()
        }
        (row.getChildAt(3) as TextView).setOnClickListener {
            Store.moveSection(name, 1)
            refreshSections()
        }
        (row.getChildAt(5) as TextView).setOnClickListener { renameSectionDialog(name) }
    }

    private fun renameSectionDialog(name: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val field = Ui.field(this, "اسم القسم", InputType.TYPE_CLASS_TEXT).apply { setText(name) }
        box.addView(field)
        box.addView(Ui.label(this, "الاسم بيتغير لكل الملفات اللي في القسم ده.", 11.5f).apply {
            setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("تعديل القسم")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val newName = field.text.toString().trim()
                if (newName.isEmpty()) {
                    toast("اكتب اسم القسم")
                    return@setPositiveButton
                }
                Store.renameSection(name, newName)
                refreshMedia()
                toast("تم تغيير الاسم")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun buildAccountsCard(): View {
        val card = Ui.card(this)
        card.addView(Ui.sectionTitle(this, "الحسابات"))
        val userField = Ui.field(this, "اسم المستخدم", InputType.TYPE_CLASS_TEXT)
        val passField = Ui.field(this, "كلمة المرور", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        val adminBox = CheckBox(this).apply {
            text = "أدمن (يشوف كل الملفات ويطرد المتصلين)"
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        card.addView(userField)
        card.addView(passField)
        card.addView(adminBox)
        card.addView(Ui.button(this, "+ إضافة مستخدم", Ui.GREEN).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener {
                val name = userField.text.toString().trim()
                val pass = passField.text.toString().trim()
                if (name.isEmpty() || pass.isEmpty()) {
                    toast("اكتب اسم المستخدم وكلمة المرور")
                    return@setOnClickListener
                }
                Store.upsertUser(UserAccount(name, pass, adminBox.isChecked))
                userField.setText("")
                passField.setText("")
                adminBox.isChecked = false
                refreshUsers()
                toast("تم حفظ المستخدم")
            }
        })
        usersContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(usersContainer)
        userRows = Ui.Rows(
            usersContainer,
            { it.username },
            { buildUserRow() },
            { view, user -> bindUserRow(view, user) }
        )
        return card
    }

    private fun buildUserRow(): View {
        val row = Ui.rowBox(this)
        row.addView(TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            tag = "name"
        }, Ui.weight())
        row.addView(Ui.button(this, "كلمة المرور", Ui.SLATE).apply {
            textSize = 11.5f
            tag = "pass"
        })
        row.addView(Ui.gap(this, 6))
        row.addView(Ui.button(this, "IPTV", "#0F766E").apply {
            textSize = 11.5f
            tag = "iptv"
        })
        row.addView(Ui.gap(this, 6))
        row.addView(Ui.button(this, "حذف", Ui.RED).apply {
            textSize = 11.5f
            tag = "del"
        })
        return row
    }

    private fun bindUserRow(view: View, user: UserAccount) {
        val row = view as LinearLayout
        (row.getChildAt(0) as TextView).text = user.username + (if (user.isAdmin) "  (أدمن)" else "")
        (row.getChildAt(1) as TextView).setOnClickListener { changePasswordDialog(user) }
        (row.getChildAt(3) as TextView).setOnClickListener { showPlaylistDialog(user) }
        (row.getChildAt(5) as TextView).apply {
            isEnabled = user.username != Store.ADMIN
            alpha = if (user.username == Store.ADMIN) 0.4f else 1f
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("حذف " + user.username + "؟")
                    .setMessage("هيتشال من الملفات اللي متاحة له كمان.")
                    .setPositiveButton("حذف") { _, _ ->
                        Store.removeUser(user.username)
                        refreshUsers()
                        refreshMedia()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
    }

    private fun buildSettingsCard(): View {
        val card = Ui.card(this)
        card.addView(Ui.sectionTitle(this, "إعدادات الموقع"))
        val titleField = Ui.field(this, "اسم الموقع", InputType.TYPE_CLASS_TEXT).apply {
            setText(Store.config().siteTitle)
        }
        card.addView(titleField)

        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                ThemeMode.values().map { it.labelAr }
            )
            setSelection(Store.config().themeMode.ordinal)
            background = android.graphics.drawable.ColorDrawable(Color.parseColor("#16233B"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        card.addView(Ui.label(this, "شكل الموقع", 12.5f))
        card.addView(spinner)

        val maxField = Ui.field(this, "أقصى عدد متصلين", InputType.TYPE_CLASS_NUMBER).apply {
            setText(Store.config().maxUsers.toString())
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        card.addView(maxField)

        val guestSwitch = Switch(this).apply {
            text = "السماح بالدخول كزائر"
            setTextColor(Color.WHITE)
            isChecked = Store.config().allowGuest
            setPadding(0, dp(10), 0, dp(4))
        }
        val authSwitch = Switch(this).apply {
            text = "إجبار تسجيل الدخول قبل العرض"
            setTextColor(Color.WHITE)
            isChecked = Store.config().requireAuth
            setPadding(0, dp(4), 0, dp(10))
        }
        card.addView(guestSwitch)
        card.addView(authSwitch)
        card.addView(Ui.button(this, "حفظ الإعدادات", "#0369A1").apply {
            setOnClickListener {
                val title = titleField.text.toString().trim().ifBlank { "MAS Broadcast Server" }
                val max = maxField.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 10
                Store.updateConfig {
                    it.siteTitle = title
                    it.themeMode = ThemeMode.values()[spinner.selectedItemPosition.coerceIn(0, ThemeMode.values().size - 1)]
                    it.maxUsers = max
                    it.allowGuest = guestSwitch.isChecked
                    it.requireAuth = authSwitch.isChecked
                }
                toast("تم حفظ الإعدادات")
                refreshAll()
            }
        })
        card.addView(Ui.label(this, "التغييرات بتظهر للطلبة تلقائيًا من غير ما يعملوا تحديث.", 11.5f).apply {
            setPadding(0, dp(10), 0, 0)
        })
        return card
    }

    // ------------------------------------------------------------- refreshing

    private fun refreshAll() {
        refreshLive()
        refreshMedia()
        refreshUsers()
    }

    private fun refreshLive() {
        val cfg = Store.config()
        val engine = ServerService.server
        val running = engine?.isRunning() == true
        val port = if (running) engine?.activePort ?: cfg.port else cfg.port
        val ip = currentIp()

        tvStatus.text = buildString {
            append(if (running) "الخادم يعمل" else "الخادم متوقف")
            append(" · ").append(if (cfg.requireAuth) "الدخول بكلمة سر" else "مفتوح على الشبكة")
            val error = engine?.lastError ?: ServerService.lastError
            if (!error.isNullOrBlank()) append("\nتنبيه: ").append(error)
        }
        val urlLine = if (ip == null) "لا يوجد اتصال بشبكة — شغّل الهوت سبوت أو الواي فاي" else "http://$ip:$port"
        if (tvUrl.text.toString() != urlLine) tvUrl.text = urlLine
        val count = ServerService.viewers().size
        tvCounts.text = "المتصلون: $count / ${cfg.maxUsers}   ·   الملفات: ${Store.media().size}"
        val account = Store.users().firstOrNull { it.isAdmin } ?: Store.users().firstOrNull()
        val playlist = account?.let { playlistUrlFor(it) }
        val iptvLine = if (playlist == null) "IPTV: مفيش شبكة" else "IPTV: " + playlist
        if (tvIptv.text.toString() != iptvLine) tvIptv.text = iptvLine
        tvAddress.text = addressLine()
        btnAddress.visibility = if (addresses().size > 1) View.VISIBLE else View.GONE
        if (!etPort.hasFocus()) etPort.setText(cfg.port.toString())

        val viewers = ServerService.viewers()
        clientsEmpty.visibility = if (viewers.isEmpty()) View.VISIBLE else View.GONE
        clientRows.set(viewers)
        if (::pairCodeLabel.isInitialized) {
            if (Store.pairingOpen()) {
                pairCodeLabel.text = "كود الإقران: " + Store.pairCode() + "  (صالح " + Store.pairingSecondsLeft() / 60 + ":" + String.format("%02d", Store.pairingSecondsLeft() % 60) + ")"
                pairCodeLabel.visibility = View.VISIBLE
            } else {
                pairCodeLabel.visibility = View.GONE
            }
        }
        refreshDevices()
        refreshPairRequests()
    }

    private fun refreshMedia() {
        val items = Store.media()
        mediaEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        mediaRows.set(items)
        refreshSections()
    }

    private fun refreshSections() {
        sectionRows.set(Store.sections())
    }

    private fun refreshUsers() {
        userRows.set(Store.users())
    }

    private fun addresses(): List<Net.LocalAddress> {
        val now = System.currentTimeMillis()
        if (now - addressesAt > 5000L) {
            cachedAddresses = Net.candidates()
            addressesAt = now
        }
        return cachedAddresses
    }

    private fun addressLine(): String {
        val cfg = Store.config()
        val candidates = addresses()
        if (candidates.isEmpty()) return ""
        val chosen = candidates.firstOrNull { it.ip == cfg.preferredIp } ?: candidates.first()
        return "الشبكة: " + chosen.label + (if (candidates.size > 1) "  (اضغط تغيير العنوان لو ده مش العنوان الصح)" else "")
    }

    private fun currentIp(): String? {
        val cfg = Store.config()
        val candidates = addresses()
        if (cfg.preferredIp.isNotBlank()) {
            candidates.firstOrNull { it.ip == cfg.preferredIp }?.let { return it.ip }
        }
        return candidates.firstOrNull()?.ip
    }

    private fun currentUrl(): String? {
        val ip = currentIp() ?: return null
        val engine = ServerService.server
        val port = if (engine?.isRunning() == true) engine.activePort else Store.config().port
        return "http://$ip:$port"
    }

    // ---------------------------------------------------------------- actions

    private fun startServer(action: String) {
        val port = etPort.text.toString().toIntOrNull()?.coerceIn(1024, 65535) ?: Store.config().port
        Store.updateConfig { it.port = port }
        val intent = Intent(this, ServerService::class.java).apply {
            this.action = action
            putExtra(ServerService.EXTRA_PORT, port)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        handler.postDelayed({ refreshLive() }, 700L)
    }

    private fun stopServer() {
        val intent = Intent(this, ServerService::class.java).apply { action = ServerService.ACTION_STOP }
        startService(intent)
        handler.postDelayed({ refreshLive() }, 500L)
    }

    private fun applyPortAndRestart() {
        if (!ServerService.isRunning()) {
            toast("شغّل الخادم الأول")
            return
        }
        startServer(ServerService.ACTION_RESTART)
    }

    private fun copyUrl() {
        val url = currentUrl() ?: run {
            toast("مفيش عنوان شبكة")
            return
        }
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("url", url))
        toast("تم نسخ $url")
    }

    private fun openInBrowser() {
        val url = currentUrl() ?: run {
            toast("مفيش عنوان شبكة")
            return
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    private fun showQr() {
        val url = currentUrl() ?: run {
            toast("مفيش عنوان شبكة")
            return
        }
        val bitmap = Qr.bitmap(url, 720)
        if (bitmap == null) {
            toast("مش قادر أرسم الكود")
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(18), dp(18), dp(8))
        }
        box.addView(ImageView(this).apply {
            setImageBitmap(bitmap)
            layoutParams = LinearLayout.LayoutParams(dp(250), dp(250))
        })
        box.addView(TextView(this).apply {
            text = url
            textSize = 14f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("امسح الكود للدخول")
            .setView(box)
            .setPositiveButton("إغلاق", null)
            .show()
    }

    private fun showAddressPicker() {
        addressesAt = 0L
        val candidates = addresses()
        if (candidates.isEmpty()) {
            toast("مفيش شبكة متصلة")
            return
        }
        val labels = candidates.map { it.label }.toTypedArray()
        val selected = candidates.indexOfFirst { it.ip == Store.config().preferredIp }.let { if (it < 0) 0 else it }
        AlertDialog.Builder(this)
            .setTitle("اختار العنوان اللي الطلبة هيوصلوا بيه")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                Store.updateConfig { it.preferredIp = candidates[which].ip }
                dialog.dismiss()
                refreshLive()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun addMediaDialog(uri: Uri, fileName: String, size: Long, mime: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val titleField = Ui.field(this, "الاسم في الموقع", InputType.TYPE_CLASS_TEXT).apply {
            setText(fileName.substringBeforeLast('.').ifBlank { fileName })
        }
        val categoryField = Ui.field(this, "القسم (اختياري)", InputType.TYPE_CLASS_TEXT).apply {
            setText(lastCategory)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        box.addView(titleField)
        box.addView(categoryField)
        box.addView(Ui.label(this, "الملف هيبقى خاص بيك لحد ما تفتحه من الصلاحيات.", 11.5f).apply {
            setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("إضافة ملف")
            .setView(box)
            .setPositiveButton("إضافة") { _, _ ->
                val title = titleField.text.toString().trim().ifBlank { fileName }
                val category = categoryField.text.toString().trim().ifBlank { MediaItem.DEFAULT_CATEGORY }
                lastCategory = category
                Store.addMedia(
                    MediaItem(
                        id = UUID.randomUUID().toString().replace("-", "").take(10),
                        title = title,
                        fileName = fileName,
                        mimeType = mime,
                        uriString = uri.toString(),
                        sizeBytes = size,
                        addedAt = System.currentTimeMillis(),
                        category = category,
                        publicAccess = false,
                        allowedUsers = emptySet()
                    )
                )
                refreshMedia()
                toast("تمت إضافة $title")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun editMediaDialog(item: MediaItem) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val titleField = Ui.field(this, "الاسم في الموقع", InputType.TYPE_CLASS_TEXT).apply { setText(item.title) }
        val categoryField = Ui.field(this, "القسم (اختياري)", InputType.TYPE_CLASS_TEXT).apply {
            setText(item.category)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        box.addView(titleField)
        box.addView(categoryField)
        AlertDialog.Builder(this)
            .setTitle("تعديل الملف")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                Store.updateMedia(
                    item.copy(
                        title = titleField.text.toString().trim().ifBlank { item.title },
                        category = categoryField.text.toString().trim().ifBlank { MediaItem.DEFAULT_CATEGORY }
                    )
                )
                refreshMedia()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun permissionsDialog(item: MediaItem) {
        val others = Store.users().filter { !it.isAdmin }
        if (others.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("مفيش مستخدمين")
                .setMessage("ضيف مستخدم الأول من قسم الحسابات، أو خلي الملف متاح للجميع.")
                .setPositiveButton("تمام", null)
                .show()
            return
        }
        val names = others.map { it.username }.toTypedArray()
        val checked = others.map { item.allowedUsers.contains(it.username) }.toBooleanArray()
        val updated = item.allowedUsers.toMutableSet()
        AlertDialog.Builder(this)
            .setTitle("مين يشوف: " + item.title)
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) updated.add(names[which]) else updated.remove(names[which])
            }
            .setNeutralButton("متاح للجميع") { _, _ ->
                Store.updateMedia(item.copy(publicAccess = true, allowedUsers = emptySet()))
                refreshMedia()
            }
            .setPositiveButton("حفظ") { _, _ ->
                Store.updateMedia(item.copy(publicAccess = false, allowedUsers = updated.toSet()))
                refreshMedia()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun confirmDelete(item: MediaItem) {
        AlertDialog.Builder(this)
            .setTitle("حذف " + item.title + "؟")
            .setMessage("هيتشال من الموقع. الملف الأصلي على الموبايل مش هيتأثر.")
            .setPositiveButton("حذف") { _, _ ->
                Store.removeMedia(item.id)
                refreshMedia()
                toast("تم الحذف")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun changePasswordDialog(user: UserAccount) {
        val field = Ui.field(this, "كلمة المرور الجديدة", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        box.addView(field)
        AlertDialog.Builder(this)
            .setTitle("كلمة مرور " + user.username)
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val pass = field.text.toString().trim()
                if (pass.length < 4) {
                    toast("كلمة المرور قصيرة")
                    return@setPositiveButton
                }
                Store.changePassword(user.username, pass)
                toast("تم تغيير كلمة المرور")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    /** Browses a shared folder inside the app: rename the real file, or set the name the link shows. */
    private fun openFolderBrowser(shareIn: MediaItem) {
        var share = shareIn
        val treeUri = Uri.parse(share.uriString)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(Ui.BG))
            setPadding(dp(14), dp(16), dp(14), dp(10))
        }
        val title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        }
        val crumb = TextView(this).apply {
            setTextColor(Color.parseColor(Ui.MUTED))
            textSize = 11.5f
            setPadding(0, dp(3), 0, dp(8))
        }
        val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(listWrap)
        body.addView(title)
        body.addView(crumb)
        val rootDocForLink = runCatching { Documents.rootDocId(treeUri) }.getOrNull()
        val hasSite = rootDocForLink != null && runCatching {
            Documents.children(this, treeUri, rootDocForLink).any {
                !it.isDir && (it.name.equals("index.html", ignoreCase = true) || it.name.equals("index.htm", ignoreCase = true))
            }
        }.getOrDefault(false)
        currentUrl()?.let { base ->
            val link = if (hasSite) base + "/site/" + share.id + "/" else base + "/f?s=" + share.id
            body.addView(TextView(this).apply {
                text = link
                setTextColor(Color.parseColor("#9EC9EE"))
                textSize = 11f
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                setPadding(0, dp(6), 0, dp(5))
            })
            val linkRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            linkRow.addView(Ui.button(this, "نسخ الرابط", Ui.SLATE).apply {
                textSize = 11.5f
                layoutParams = Ui.weight()
                setOnClickListener {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("url", link))
                    toast("تم نسخ الرابط")
                }
            })
            if (hasSite) {
                linkRow.addView(Ui.gap(this, 8))
                linkRow.addView(Ui.button(this, "افتح الموقع", "#0F766E").apply {
                    textSize = 11.5f
                    layoutParams = Ui.weight()
                    setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
                })
            }
            body.addView(linkRow)
        }
        val writeRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val writeHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val writeSwitch = android.widget.Switch(this).apply {
            text = "الكتابة للعملاء"
            setTextColor(Color.WHITE)
            textSize = 13f
            isChecked = share.writable
        }
        writeHead.addView(writeSwitch, Ui.weight())
        writeRow.addView(writeHead)
        val writeNote = Ui.label(this, "", 11f)
        writeRow.addView(writeNote)
        val grantButton = Ui.button(this, "منح الكتابة للمجلد", "#0F766E").apply {
            textSize = 11.5f
            visibility = View.GONE
            setOnClickListener {
                writeTargetId = share.id
                pickWriteFolder.launch(null)
            }
        }
        writeRow.addView(grantButton)

        fun paintWriteRow() {
            val granted = runCatching { Documents.hasWriteGrant(this, treeUri) }.getOrDefault(false)
            writeSwitch.isChecked = share.writable
            when {
                share.writable && granted -> {
                    writeNote.text = "العملاء المربوطين يقدروا يضيفوا ملفات ومجلدات ويعدّلوا ويحذفوا جوه المجلد ده."
                    grantButton.visibility = View.GONE
                }
                share.writable && !granted -> {
                    writeNote.text = "الكتابة متسجّلة بس صلاحية المجلد على الجهاز قراءة بس. لازم تختار المجلد تاني وتدّي صلاحية الكتابة."
                    grantButton.visibility = View.VISIBLE
                }
                else -> {
                    writeNote.text = "المجلد للقراءة بس. لو فعّلت الكتابة، هيتطلب منك تختار المجلد تاني مرة عشان صلاحية الكتابة."
                    grantButton.visibility = View.GONE
                }
            }
        }
        paintWriteRow()
        writeSwitch.setOnCheckedChangeListener { _, checked ->
            val granted = runCatching { Documents.hasWriteGrant(this, treeUri) }.getOrDefault(false)
            val updated = share.copy(writable = checked)
            Store.updateMedia(updated)
            share = updated
            refreshMedia()
            paintWriteRow()
            if (checked && !granted) {
                AlertDialog.Builder(this)
                    .setTitle("محتاج صلاحية كتابة")
                    .setMessage("المجلد اتضاف قبل كده بصلاحية قراءة بس. دوس منح الكتابة واختار نفس المجلد من الليستة، وبعدها العملاء هيقدروا يكتبوا فيه.")
                    .setPositiveButton("منح الكتابة") { _, _ ->
                        writeTargetId = share.id
                        pickWriteFolder.launch(null)
                    }
                    .setNegativeButton("بعدين", null)
                    .show()
            }
        }
        body.addView(writeRow)
        body.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val dialog = android.app.Dialog(this)
        dialog.setContentView(body)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        fun row(entryName: String, sub: String?, onTap: (() -> Unit)?, actions: List<Pair<String, () -> Unit>>): View {
            val box = Ui.rowBox(this).apply { orientation = LinearLayout.VERTICAL }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val textBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            textBox.addView(TextView(this).apply {
                text = entryName
                setTextColor(Color.WHITE)
                textSize = 13.5f
                maxLines = 2
            })
            if (!sub.isNullOrBlank()) {
                textBox.addView(TextView(this).apply {
                    text = sub
                    setTextColor(Color.parseColor(Ui.MUTED))
                    textSize = 10.5f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                })
            }
            head.addView(textBox, Ui.weight())
            if (onTap != null) {
                head.setOnClickListener { onTap() }
                textBox.setOnClickListener { onTap() }
            }
            box.addView(head)
            if (actions.isNotEmpty()) {
                val buttons = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(6), 0, 0)
                }
                actions.forEachIndexed { index, action ->
                    if (index > 0) buttons.addView(Ui.gap(this, 6))
                    buttons.addView(Ui.button(this, action.first, Ui.SLATE).apply {
                        textSize = 11f
                        layoutParams = Ui.weight()
                        setOnClickListener { action.second() }
                    })
                }
                box.addView(buttons)
            }
            return box
        }

        fun rerender(docId: String) {
            val entries = runCatching { Documents.children(this, treeUri, docId) }.getOrDefault(emptyList())
            title.text = share.title
            crumb.text = (listOf(share.title) + Documents.pathSegments(docId)).joinToString(" / ")
            listWrap.removeAllViews()
            val rootDoc = runCatching { Documents.rootDocId(treeUri) }.getOrNull()
            if (rootDoc != null && docId != rootDoc) {
                listWrap.addView(row("⬅ رجوع", null, { rerender(Documents.parentDocId(treeUri, docId) ?: rootDoc) }, emptyList()))
            }
            if (entries.isEmpty()) {
                listWrap.addView(Ui.label(this, "المجلد فاضي أو الصلاحية اتلغت. جرّب تضيف المجلد تاني.", 12f).apply {
                    setPadding(0, dp(10), 0, 0)
                })
            }
            entries.forEach { entry ->
                val shown = share.entryNames[entry.docId] ?: entry.name
                if (entry.isDir) {
                    listWrap.addView(row("📁 " + shown, null, { rerender(entry.docId) }, emptyList()))
                } else {
                    listWrap.addView(
                        row(shown, entry.name, null, listOf(
                            "تسمية" to { setEntryDisplayName(share, entry.docId, shown) { updated -> share = updated; rerender(docId) } },
                            "إعادة تسمية" to { renameEntryOnDisk(share, entry.docId, entry.name) { updated -> share = updated; rerender(docId) } }
                        ))
                    )
                }
            }
            listWrap.addView(Ui.button(this, "تحديث من الجهاز", "#1E40AF").apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
                setOnClickListener { rescanFolder(share); toast("بنقرأ المجلد...") }
            })
        }

        dialog.setOnShowListener { rerender(runCatching { Documents.rootDocId(treeUri) }.getOrDefault("")) }
        dialog.show()
    }

    private fun setEntryDisplayName(share: MediaItem, docId: String, current: String, done: (MediaItem) -> Unit) {
        val field = Ui.field(this, "الاسم اللي يظهر في الموقع", InputType.TYPE_CLASS_TEXT).apply { setText(current) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        box.addView(field)
        AlertDialog.Builder(this)
            .setTitle("اسم العرض")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val value = field.text.toString().trim()
                if (value.isEmpty()) return@setPositiveButton
                val updated = share.entryNames.toMutableMap()
                updated[docId] = value
                val newShare = share.copy(entryNames = updated)
                Store.updateMedia(newShare)
                refreshMedia()
                done(newShare)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun renameEntryOnDisk(share: MediaItem, docId: String, current: String, done: (MediaItem) -> Unit) {
        val field = Ui.field(this, "الاسم الحقيقي على الجهاز", InputType.TYPE_CLASS_TEXT).apply { setText(current) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        box.addView(field)
        AlertDialog.Builder(this)
            .setTitle("إعادة تسمية على الجهاز")
            .setView(box)
            .setPositiveButton("إعادة التسمية") { _, _ ->
                val value = field.text.toString().trim()
                if (value.isEmpty()) return@setPositiveButton
                val treeUri = Uri.parse(share.uriString)
                val target = runCatching { Documents.documentUri(treeUri, docId) }.getOrNull()
                val renamed = if (target == null) null else Documents.renameDocument(this, target, value)
                if (renamed == null) {
                    toast("المكان ده مش بيسمح بإعادة التسمية")
                    return@setPositiveButton
                }
                val newDocId = Documents.documentIdOf(renamed) ?: docId
                val updated = share.entryNames.toMutableMap()
                val keptName = updated.remove(docId)
                updated[newDocId] = keptName ?: value
                val newShare = share.copy(entryNames = updated)
                Store.updateMedia(newShare)
                refreshMedia()
                done(newShare)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun addFolderDialog(uri: Uri) {
        val fallbackName = Documents.pathSegments(Documents.rootDocId(uri)).lastOrNull() ?: "مجلد"
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val nameField = Ui.field(this, "الاسم اللي هيظهر للطلبة", InputType.TYPE_CLASS_TEXT).apply {
            setText(fallbackName)
        }
        val categoryField = Ui.field(this, "القسم (اختياري)", InputType.TYPE_CLASS_TEXT).apply {
            setText(lastCategory)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        box.addView(nameField)
        box.addView(categoryField)
        box.addView(Ui.label(this, "المجلد هيظهر باسم اللي تكتبه هنا. المسار الحقيقي على الموبايل مش بيظهر للطلبة.", 11.5f).apply {
            setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("مشاركة مجلد")
            .setView(box)
            .setPositiveButton("مشاركة") { _, _ ->
                val title = nameField.text.toString().trim().ifBlank { fallbackName }
                val category = categoryField.text.toString().trim().ifBlank { MediaItem.DEFAULT_CATEGORY }
                lastCategory = category
                toast("بنجهز أسماء المحتوى...")
                Thread {
                    val names = runCatching { Documents.scan(this, uri) }.getOrDefault(emptyMap())
                    runOnUiThread {
                        Store.addMedia(
                            MediaItem(
                                id = UUID.randomUUID().toString().replace("-", "").take(10),
                                title = title,
                                fileName = title,
                                mimeType = "inode/directory",
                                uriString = uri.toString(),
                                sizeBytes = 0L,
                                addedAt = System.currentTimeMillis(),
                                category = category,
                                publicAccess = false,
                                allowedUsers = emptySet(),
                                isFolder = true,
                                entryNames = names
                            )
                        )
                        refreshMedia()
                        toast("تمت المشاركة (" + names.size + " عنصر)")
                    }
                }.start()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun renameFileDialog(item: MediaItem) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val field = Ui.field(this, "الاسم الجديد على الجهاز", InputType.TYPE_CLASS_TEXT).apply {
            setText(item.fileName)
        }
        box.addView(field)
        box.addView(Ui.label(this, "ده بيغيّر اسم الملف الحقيقي في مكانه. الاسم اللي بيظهر في الموقع حاجة تانية خالص.", 11.5f).apply {
            setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("إعادة تسمية الملف")
            .setView(box)
            .setPositiveButton("إعادة التسمية") { _, _ ->
                val newName = field.text.toString().trim()
                if (newName.isEmpty()) {
                    toast("اكتب اسم")
                    return@setPositiveButton
                }
                val newUri = Documents.renameDocument(this, Uri.parse(item.uriString), newName)
                if (newUri == null) {
                    toast("المكان ده مش بيسمح بإعادة التسمية")
                    return@setPositiveButton
                }
                Store.updateMedia(item.copy(uriString = newUri.toString(), fileName = newName))
                refreshMedia()
                toast("تم تغيير الاسم على الجهاز")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun namesDialog(share: MediaItem) {
        if (share.entryNames.isEmpty()) {
            toast("افتح المجلد وحدّث الأسماء الأول")
            return
        }
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val fields = LinkedHashMap<String, EditText>()
        val entries = share.entryNames.entries.toList()
        entries.take(60).forEach { entry ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(4), 0, dp(8))
            }
            val nameField = Ui.field(this, entry.value, InputType.TYPE_CLASS_TEXT).apply { setText(entry.value) }
            fields[entry.key] = nameField
            row.addView(nameField)
            row.addView(Ui.button(this, "إعادة تسمية الملف على الجهاز", Ui.SLATE).apply {
                textSize = 11.5f
                setOnClickListener { renameEntry(share, entry.key, nameField.text.toString().trim()) }
            })
            list.addView(row)
        }
        scroll.addView(list)
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(-1, dp(380))
        }
        wrapper.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        AlertDialog.Builder(this)
            .setTitle("أسماء المحتوى (" + entries.size + ")")
            .setView(wrapper)
            .setNeutralButton("تحديث من الجهاز") { _, _ -> rescanFolder(share) }
            .setPositiveButton("حفظ الأسماء") { _, _ ->
                val updated = share.entryNames.toMutableMap()
                fields.forEach { (docId, field) ->
                    val value = field.text.toString().trim()
                    if (value.isNotEmpty()) updated[docId] = value
                }
                Store.updateMedia(share.copy(entryNames = updated))
                refreshMedia()
                toast("تم حفظ الأسماء")
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun renameEntry(share: MediaItem, docId: String, newName: String) {
        if (newName.isBlank()) {
            toast("اكتب اسم")
            return
        }
        val treeUri = Uri.parse(share.uriString)
        val target = runCatching { Documents.documentUri(treeUri, docId) }.getOrNull()
        if (target == null) {
            toast("الملف مش موجود")
            return
        }
        val newUri = Documents.renameDocument(this, target, newName)
        if (newUri == null) {
            toast("المكان ده مش بيسمح بإعادة التسمية")
            return
        }
        val newDocId = Documents.documentIdOf(newUri) ?: docId
        val updated = share.entryNames.toMutableMap()
        updated.remove(docId)
        updated[newDocId] = newName
        Store.updateMedia(share.copy(entryNames = updated))
        refreshMedia()
        toast("تم تغيير الاسم على الجهاز")
    }

    private fun rescanFolder(share: MediaItem) {
        val treeUri = Uri.parse(share.uriString)
        toast("بنقرأ المجلد...")
        Thread {
            val found = runCatching { Documents.scan(this, treeUri) }.getOrDefault(emptyMap())
            runOnUiThread {
                val merged = share.entryNames.toMutableMap()
                found.forEach { (docId, name) -> if (!merged.containsKey(docId)) merged[docId] = name }
                Store.updateMedia(share.copy(entryNames = merged))
                refreshMedia()
                toast("اتضاف " + (merged.size - share.entryNames.size) + " عنصر جديد")
            }
        }.start()
    }

    private fun playlistUrlFor(account: UserAccount): String? {
        val ip = currentIp() ?: return null
        val engine = ServerService.server
        val port = if (engine?.isRunning() == true) engine.activePort else Store.config().port
        return "http://" + ip + ":" + port + "/playlist.m3u?username=" + Uri.encode(account.username) +
            "&password=" + Uri.encode(account.password)
    }

    private fun showPlaylistDialog(account: UserAccount) {
        val url = playlistUrlFor(account)
        if (url == null) {
            toast("مفيش عنوان شبكة")
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
        }
        val field = Ui.field(this, "رابط قائمة IPTV", InputType.TYPE_CLASS_TEXT).apply {
            setText(url)
            isFocusable = false
        }
        box.addView(field)
        box.addView(Ui.label(this, "حطه في TiviMate أو IPTV Smarters، أو افتحه في المتصفح. اسم المستخدم وكلمة المرور هما بتوع الحساب ده.", 11.5f).apply {
            setPadding(0, dp(10), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle("قائمة " + account.username)
            .setView(box)
            .setPositiveButton("نسخ") { _, _ ->
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("iptv", url))
                toast("تم نسخ رابط IPTV")
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun askForNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = Ui.dp(this, value)
}
