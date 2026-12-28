package com.mas.client

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.VideoView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Plays what the server serves, straight from the network. Nothing is written to
 * this phone: video and audio stream, images are held in memory only.
 */
class PlayerActivity : Activity() {

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_KIND = "kind"
        const val EXTRA_MIME = "mime"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "mas-player").apply { isDaemon = true } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val kind = intent.getStringExtra(EXTRA_KIND).orEmpty()
        val mime = intent.getStringExtra(EXTRA_MIME).orEmpty()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(UiKit.BG))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiKit.dp(this@PlayerActivity, 14), UiKit.dp(this@PlayerActivity, 12), UiKit.dp(this@PlayerActivity, 14), UiKit.dp(this@PlayerActivity, 8))
        }
        header.addView(UiKit.title(this, title).apply { textSize = 15f; maxLines = 2 }, UiKit.weight())
        header.addView(UiKit.button(this, "رجوع", UiKit.SLATE).apply {
            textSize = 12f
            setOnClickListener { finish() }
        })
        root.addView(header)

        when {
            kind == "image" -> root.addView(buildImage(url), LinearLayout.LayoutParams(-1, 0, 1f))
            kind == "video" || kind == "audio" -> root.addView(buildVideo(url, kind), LinearLayout.LayoutParams(-1, 0, 1f))
            else -> root.addView(buildFallback(url, mime), LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)
    }

    private fun buildVideo(url: String, kind: String): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(UiKit.dp(this@PlayerActivity, 10), UiKit.dp(this@PlayerActivity, 10), UiKit.dp(this@PlayerActivity, 10), UiKit.dp(this@PlayerActivity, 20))
        }
        val view = VideoView(this)
        val controller = MediaController(this)
        controller.setAnchorView(view)
        view.setMediaController(controller)
        view.setVideoURI(Uri.parse(url))
        view.setOnPreparedListener { player ->
            player.isLooping = false
            view.start()
        }
        view.setOnErrorListener { _, _, _ ->
            toast("مش قادر أشغّل الملف ده")
            true
        }
        val height = if (kind == "audio") UiKit.dp(this, 90) else UiKit.dp(this, 260)
        wrap.addView(view, LinearLayout.LayoutParams(-1, height))
        wrap.addView(UiKit.label(this, "بيتشغّل من الخادم مباشرة، مفيش تنزيل على الموبايل.", 11f).apply {
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(this@PlayerActivity, 10), 0, 0)
        })
        return wrap
    }

    private fun buildImage(url: String): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val view = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor(UiKit.CARD))
        }
        wrap.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        io.execute {
            var loaded: android.graphics.Bitmap? = null
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 20000
                val stream = connection.inputStream
                loaded = BitmapFactory.decodeStream(stream)
                runCatching { stream.close() }
            } catch (e: Exception) {
                loaded = null
            }
            val bitmap = loaded
            handler.post {
                if (bitmap == null) {
                    wrap.removeAllViews()
                    wrap.addView(UiKit.label(this, "مش قادر أجيب الصورة.", 13f))
                } else {
                    view.setImageBitmap(bitmap)
                }
            }
        }
        return wrap
    }

    private fun buildFallback(url: String, mime: String): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(UiKit.dp(this@PlayerActivity, 18), UiKit.dp(this@PlayerActivity, 18), UiKit.dp(this@PlayerActivity, 18), UiKit.dp(this@PlayerActivity, 18))
        }
        wrap.addView(UiKit.label(this, "النوع ده ( " + mime + " ) بيتفتح في المتصفح، ومن غير ما يتنزّل على الموبايل.", 12.5f).apply {
            gravity = Gravity.CENTER
        })
        wrap.addView(UiKit.button(this, "افتح في المتصفح", UiKit.DEEP).apply {
            setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
        })
        return wrap
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }
}
