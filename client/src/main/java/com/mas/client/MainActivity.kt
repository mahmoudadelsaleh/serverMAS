package com.mas.client

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * The client: find a server on the same network, pair with the six digits it shows,
 * then browse and watch its library without anything being saved on this phone.
 */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "mas-client-io").apply { isDaemon = true } }

    private var discovery: Discovery? = null
    private val found = LinkedHashMap<String, Discovery.Found>()
    private var foundContainer: LinearLayout? = null

    private var server: ClientStore.Server? = null
    private var shareId: String = ""
    private var shareTitle: String = ""
    private val trail = ArrayList<String?>()      // browse tokens; null = folder root
    private val trailTitles = ArrayList<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        buildChrome()
        showServers()
    }

    override fun onDestroy() {
        stopDiscovery()
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (trail.isNotEmpty()) {
            trail.removeAt(trail.size - 1)
            trailTitles.removeAt(trailTitles.size - 1)
            val token = trail.lastOrNull()
            showBrowse(server, shareId, token, trailTitles.lastOrNull() ?: shareTitle, false)
            return
        }
        if (server != null) {
            server = null
            showServers()
            return
        }
        super.onBackPressed()
    }

    // ----------------------------------------------------------------- chrome

    private fun buildChrome() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(UiKit.BG))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 14), UiKit.dp(this@MainActivity, 16), UiKit.dp(this@MainActivity, 10))
        }
        header.addView(UiKit.title(this, "MAS Client").apply {
            textSize = 18f
            setTextColor(Color.WHITE)
        }, UiKit.weight())
        header.addView(UiKit.label(this, "مكتبة على الشبكة", 11.5f))
        outer.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isFocusableInTouchMode = true
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 14), 0, UiKit.dp(this@MainActivity, 14), UiKit.dp(this@MainActivity, 24))
        }
        scroll.addView(content)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root = outer
        setContentView(outer)
        scroll.requestFocus()
    }

    private fun reset() {
        content.removeAllViews()
        foundContainer = null
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- servers

    private fun showServers() {
        reset()
        server = null

        val paired = ClientStore.servers(this)
        val card = UiKit.card(this)
        card.addView(UiKit.title(this, "الخوادم المربوطة"))
        if (paired.isEmpty()) {
            card.addView(UiKit.label(this, "مفيش خادم مربوط لسه. اضغط بحث تحت، واختار الخادم اللي ظهر.", 12f))
        } else {
            paired.forEach { item ->
                val row = UiKit.rowBox(this)
                val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                column.addView(UiKit.title(this, item.name).apply { textSize = 14f })
                column.addView(UiKit.label(this, item.base, 11f))
                row.addView(column, UiKit.weight())
                row.addView(UiKit.button(this, "فتح", UiKit.DEEP).apply {
                    textSize = 12f
                    setOnClickListener { openLibrary(item) }
                })
                row.addView(UiKit.gap(this, 6))
                row.addView(UiKit.button(this, "حذف", UiKit.SLATE).apply {
                    textSize = 12f
                    setOnClickListener {
                        ClientStore.remove(this@MainActivity, item.id)
                        showServers()
                    }
                })
                card.addView(row)
            }
        }
        content.addView(card)

        val findCard = UiKit.card(this)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(UiKit.title(this, "خوادم على الشبكة"), UiKit.weight())
        head.addView(UiKit.button(this, "بحث", UiKit.GREEN).apply {
            textSize = 12f
            setOnClickListener { startDiscovery() }
        })
        findCard.addView(head)
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        foundContainer = container
        findCard.addView(container)
        findCard.addView(UiKit.label(this, "لو مفيش حاجة ظهرت، اكتب عنوان الخادم تحت.", 11.5f))
        content.addView(findCard)

        val manual = UiKit.card(this)
        manual.addView(UiKit.title(this, "إضافة بعنوان"))
        val field = UiKit.field(this, "192.168.1.5:9999", InputType.TYPE_CLASS_TEXT).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        manual.addView(field)
        manual.addView(UiKit.button(this, "اتصال", UiKit.DEEP).apply {
            setOnClickListener {
                val raw = field.text.toString().trim()
                if (raw.isEmpty()) {
                    toast("اكتب العنوان الأول")
                    return@setOnClickListener
                }
                val clean = raw.removePrefix("http://").removePrefix("https://").trimEnd('/')
                val base = "http://" + clean
                probe(base, clean)
            }
        })
        content.addView(manual)

        content.addView(UiKit.card(this).apply {
            addView(UiKit.title(this@MainActivity, "MAS Client"))
            addView(UiKit.label(this@MainActivity, "المطور: محمود عادل", 12.5f, UiKit.TEXT))
        })

        renderFound()
        startDiscovery()
    }

    private fun startDiscovery() {
        if (discovery != null) return
        val listener = Discovery { item ->
            handler.post {
                found[item.id] = item
                renderFound()
            }
        }
        discovery = listener
        listener.start(this)
        handler.postDelayed({ stopDiscovery() }, 15000L)
    }

    private fun stopDiscovery() {
        discovery?.stop()
        discovery = null
    }

    private fun renderFound() {
        val container = foundContainer ?: return
        container.removeAllViews()
        if (found.isEmpty()) {
            container.addView(UiKit.label(this, "بندور على خوادم... لو مفيش، استخدم العنوان تحت.", 11.5f))
            return
        }
        found.values.forEach { item ->
            val row = UiKit.rowBox(this)
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            column.addView(UiKit.title(this, item.name).apply { textSize = 14f })
            column.addView(UiKit.label(this, item.base, 11f))
            row.addView(column, UiKit.weight())
            row.addView(UiKit.button(this, "ربط", UiKit.GREEN).apply {
                textSize = 12f
                setOnClickListener { pairDialog(item.name, item.base) }
            })
            container.addView(row)
        }
    }

    /** Checks the address really is a MAS server before offering to pair. */
    private fun probe(base: String, label: String) {
        io.execute {
            val reply = Api.get(base, "/api/info", null)
            handler.post {
                val body = reply.body
                if (reply.code == 200 && body != null && body.optString("app") == "mas-server") {
                    pairDialog(body.optString("name", label), base)
                } else {
                    toast("مفيش خادم MAS على العنوان ده")
                }
            }
        }
    }

    // ----------------------------------------------------------------- pairing

    private fun pairDialog(serverName: String, base: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 20), UiKit.dp(this@MainActivity, 6), UiKit.dp(this@MainActivity, 20), 0)
        }
        box.addView(UiKit.label(this, "افتح الإقران في تطبيق الخادم واكتب الـ6 أرقام هنا.", 12f))
        val code = UiKit.field(this, "123456", InputType.TYPE_CLASS_NUMBER).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            letterSpacing = 0.3f
        }
        box.addView(code)
        val name = UiKit.field(this, "اسم الجهاز", InputType.TYPE_CLASS_TEXT).apply {
            setText(android.os.Build.MODEL ?: "موبايل")
        }
        box.addView(name)
        AlertDialog.Builder(this)
            .setTitle("ربط مع " + serverName)
            .setView(box)
            .setPositiveButton("ربط") { _, _ ->
                val digits = code.text.toString().trim()
                if (digits.length < 4) {
                    toast("اكتب الأرقام كاملة")
                    return@setPositiveButton
                }
                doPair(base, serverName, digits, name.text.toString().trim())
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun doPair(base: String, serverName: String, code: String, deviceName: String) {
        io.execute {
            val payload = JSONObject().put("code", code).put("name", deviceName)
            val reply = Api.post(base, "/api/pair", null, payload)
            handler.post {
                val body = reply.body
                if (reply.code == 200 && body != null) {
                    val token = body.optString("token", "")
                    if (token.isEmpty()) {
                        toast("الرد ناقص، جرّب تاني")
                        return@post
                    }
                    val saved = ClientStore.Server(
                        id = base,
                        name = body.optString("server", serverName),
                        base = base,
                        token = token,
                        pairedAt = System.currentTimeMillis()
                    )
                    ClientStore.save(this, saved)
                    openLibrary(saved)
                    return@post
                }
                val error = body?.optString("error").orEmpty()
                toast(
                    when (error) {
                        "closed" -> "الإقران مقفول. افتحه من تطبيق الخادم الأول."
                        "code" -> "الأرقام غلط"
                        else -> "الربط فشل (" + reply.code + ")"
                    }
                )
            }
        }
    }

    // ----------------------------------------------------------------- library

    private fun openLibrary(item: ClientStore.Server) {
        server = item
        trail.clear()
        trailTitles.clear()
        showLibrary(item)
    }

    private fun showLibrary(item: ClientStore.Server) {
        reset()
        val loading = UiKit.card(this).apply { addView(UiKit.label(this@MainActivity, "بنجيب المكتبة...", 13f)) }
        content.addView(loading)

        io.execute {
            val reply = Api.get(item.base, "/api/site", item.token)
            handler.post {
                content.removeAllViews()
                val body = reply.body
                if (reply.code != 200 || body == null) {
                    val card = UiKit.card(this)
                    card.addView(UiKit.title(this, "مش قادر أوصل للخادم"))
                    card.addView(UiKit.label(this, "اتأكد إن الخادم شغال وإن الموبايلين على نفس الشبكة.", 12f))
                    card.addView(UiKit.button(this, "حاول تاني", UiKit.DEEP).apply {
                        setOnClickListener { showLibrary(item) }
                    })
                    card.addView(UiKit.button(this, "رجوع", UiKit.SLATE).apply {
                        setOnClickListener { showServers() }
                    })
                    content.addView(card)
                    return@post
                }
                renderLibrary(item, body)
            }
        }
    }

    private fun renderLibrary(item: ClientStore.Server, body: JSONObject) {
        val header = UiKit.card(this)
        header.addView(UiKit.title(this, body.optString("title", "المكتبة")).apply { textSize = 17f })
        header.addView(UiKit.label(this, item.base + " · " + body.optString("user", ""), 11f))
        content.addView(header)

        val items = body.optJSONArray("items") ?: return
        val categories = LinkedHashMap<String, Int>()
        val sections = body.optJSONArray("categories")
        if (sections != null) {
            for (i in 0 until sections.length()) {
                val entry = sections.optJSONObject(i) ?: continue
                categories[entry.optString("name")] = entry.optInt("count")
            }
        }

        val list = ArrayList<JSONObject>()
        for (i in 0 until items.length()) {
            items.optJSONObject(i)?.let { list.add(it) }
        }

        var activeCategory = ""

        val searchCard = UiKit.card(this)
        val searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val field = UiKit.field(this, "ابحث باسم الملف أو القسم", InputType.TYPE_CLASS_TEXT)
        searchRow.addView(field, UiKit.weight())
        searchRow.addView(UiKit.gap(this, 6))
        searchRow.addView(UiKit.button(this, "بحث", UiKit.BLUE).apply {
            textSize = 12f
            setOnClickListener {
                renderItems(item, list, field.text.toString().trim(), activeCategory)
            }
        })
        searchCard.addView(searchRow)
        content.addView(searchCard)

        val chipsCard = UiKit.card(this)
        chipsCard.addView(UiKit.title(this, "الأقسام"))
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chipScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        chipScroll.addView(chips)
        chipsCard.addView(chipScroll)
        fun chip(name: String, label: String) {
            chips.addView(UiKit.button(this, label, UiKit.SLATE).apply {
                textSize = 11.5f
                setOnClickListener {
                    activeCategory = name
                    renderItems(item, list, field.text.toString().trim(), activeCategory)
                }
            })
            chips.addView(UiKit.gap(this, 6))
        }
        chip("", "الكل")
        categories.forEach { entry -> chip(entry.key, entry.key + " " + entry.value) }
        content.addView(chipsCard)

        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(holder)
        itemsHolder = holder
        renderItems(item, list, "", "")
    }

    private var itemsHolder: LinearLayout? = null

    private fun renderItems(item: ClientStore.Server, list: List<JSONObject>, query: String, category: String) {
        val holder = itemsHolder ?: return
        holder.removeAllViews()
        val q = query.lowercase()
        val visible = list.filter { entry ->
            val title = entry.optString("title").lowercase()
            val cat = entry.optString("category")
            (category.isEmpty() || cat == category) && (q.isEmpty() || title.contains(q) || cat.lowercase().contains(q))
        }
        if (visible.isEmpty()) {
            val card = UiKit.card(this)
            card.addView(UiKit.label(this, "مفيش نتائج.", 12.5f))
            holder.addView(card)
            return
        }
        var row: LinearLayout? = null
        visible.forEachIndexed { index, entry ->
            if (index % 2 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                holder.addView(row)
            }
            val cell = itemCard(item, entry)
            row?.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = UiKit.dp(this@MainActivity, 5)
                marginStart = UiKit.dp(this@MainActivity, 5)
            })
        }
    }

    private fun itemCard(item: ClientStore.Server, entry: JSONObject): View {
        val kind = entry.optString("kind")
        val card = UiKit.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = UiKit.dp(this@MainActivity, 8) }
        }
        card.addView(UiKit.label(this, entry.optString("kindLabel", ""), 10.5f, UiKit.BLUE))
        card.addView(UiKit.title(this, entry.optString("title", "")).apply {
            textSize = 13.5f
            maxLines = 3
        })
        val meta = if (kind == "folder") entry.optString("category") else entry.optString("size") + " · " + entry.optString("date")
        card.addView(UiKit.label(this, meta, 10.5f))
        card.addView(UiKit.button(this, if (kind == "folder") "فتح" else "تشغيل", UiKit.DEEP).apply {
            textSize = 12f
            setOnClickListener {
                if (kind == "folder") {
                    shareId = entry.optString("id")
                    shareTitle = entry.optString("title")
                    trail.clear()
                    trailTitles.clear()
                    trail.add(null)
                    trailTitles.add(shareTitle)
                    showBrowse(item, shareId, null, shareTitle, true)
                } else {
                    openPlayer(item, entry)
                }
            }
        })
        return card
    }

    // ------------------------------------------------------------------ browse

    private fun showBrowse(item: ClientStore.Server?, share: String, token: String?, title: String, push: Boolean) {
        val target = item ?: return
        reset()
        content.addView(UiKit.card(this).apply {
            addView(UiKit.title(this@MainActivity, title).apply { textSize = 16f })
            addView(UiKit.label(this@MainActivity, "بنجيب الملفات...", 12f))
        })
        val path = "/api/browse?s=" + share + (if (token.isNullOrBlank()) "" else "&t=" + token)
        io.execute {
            val reply = Api.get(target.base, path, target.token)
            handler.post {
                content.removeAllViews()
                val body = reply.body
                if (reply.code != 200 || body == null) {
                    val card = UiKit.card(this)
                    card.addView(UiKit.title(this, "مش قادر أفتح المجلد"))
                    card.addView(UiKit.button(this, "رجوع", UiKit.SLATE).apply {
                        setOnClickListener { onBackPressed() }
                    })
                    content.addView(card)
                    return@post
                }
                val head = UiKit.card(this)
                head.addView(UiKit.title(this, body.optString("shareTitle", title)).apply { textSize = 16f })
                head.addView(UiKit.label(this, body.optString("title", ""), 11f))
                content.addView(head)

                val entries = body.optJSONArray("items")
                if (entries == null || entries.length() == 0) {
                    content.addView(UiKit.card(this).apply { addView(UiKit.label(this@MainActivity, "المجلد فاضي.", 12.5f)) })
                    return@post
                }
                for (i in 0 until entries.length()) {
                    val entry = entries.optJSONObject(i) ?: continue
                    val row = UiKit.rowBox(this)
                    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    column.addView(UiKit.title(this, entry.optString("title")).apply { textSize = 13.5f })
                    val isFolder = entry.optString("kind") == "folder"
                    column.addView(
                        UiKit.label(
                            this,
                            if (isFolder) "مجلد" else entry.optString("size") + " · " + entry.optString("date"),
                            10.5f
                        )
                    )
                    row.addView(column, UiKit.weight())
                    row.addView(UiKit.button(this, if (isFolder) "فتح" else "تشغيل", UiKit.DEEP).apply {
                        textSize = 12f
                        setOnClickListener {
                            if (isFolder) {
                                trail.add(entry.optString("id"))
                                trailTitles.add(entry.optString("title"))
                                showBrowse(target, share, entry.optString("id"), entry.optString("title"), true)
                            } else {
                                openPlayer(target, entry)
                            }
                        }
                    })
                    content.addView(row)
                }
            }
        }
    }

    // ------------------------------------------------------------------ player

    private fun openPlayer(item: ClientStore.Server, entry: JSONObject) {
        val direct = entry.optString("url")
        val path = if (direct.startsWith("/media/")) direct else entry.optString("download")
        val url = Api.mediaUrl(item.base, path, item.token)
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_URL, url)
            putExtra(PlayerActivity.EXTRA_TITLE, entry.optString("title"))
            putExtra(PlayerActivity.EXTRA_KIND, entry.optString("kind"))
            putExtra(PlayerActivity.EXTRA_MIME, entry.optString("mime"))
        }
        startActivity(intent)
    }
}
