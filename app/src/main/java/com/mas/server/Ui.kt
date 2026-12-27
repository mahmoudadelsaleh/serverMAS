package com.mas.server

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Small view factory plus a diffing list helper, so refreshes update rows in place. */
object Ui {

    const val BG = "#070B14"
    const val CARD = "#0D1628"
    const val CARD_ALT = "#12203A"
    const val STROKE = "#223659"
    const val STROKE_ALT = "#2A436E"
    const val ACCENT = "#38BDF8"
    const val MUTED = "#93A7C7"
    const val TEXT = "#FFFFFF"
    const val GREEN = "#15803D"
    const val BLUE = "#0284C7"
    const val RED = "#991B1B"
    const val SLATE = "#334155"

    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 12) }
        background = GradientDrawable().apply {
            setColor(Color.parseColor(CARD))
            cornerRadius = dp(context, 14).toFloat()
            setStroke(dp(context, 1), Color.parseColor(STROKE))
        }
    }

    fun rowBox(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(context, 8) }
        background = GradientDrawable().apply {
            setColor(Color.parseColor(CARD_ALT))
            cornerRadius = dp(context, 12).toFloat()
            setStroke(dp(context, 1), Color.parseColor(STROKE_ALT))
        }
    }

    fun sectionTitle(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor(ACCENT))
        setPadding(0, 0, 0, dp(context, 10))
    }

    fun label(context: Context, text: String, size: Float = 13f, color: String = MUTED): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(Color.parseColor(color))
    }

    fun button(context: Context, text: String, color: String): Button = Button(context).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 13f
        isAllCaps = false
        background = GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(context, 10).toFloat()
        }
    }

    fun field(context: Context, hintText: String, inputTypeFlag: Int): EditText = EditText(context).apply {
        hint = hintText
        inputType = inputTypeFlag
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#7C8FA9"))
        textSize = 14f
        setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#08101E"))
            cornerRadius = dp(context, 10).toFloat()
            setStroke(dp(context, 1), Color.parseColor(STROKE_ALT))
        }
    }

    fun spacer(context: Context, heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp))
    }

    fun gap(context: Context, widthDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(context, widthDp), 1)
    }

    fun weight(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(0, -2, 1f)

    /** Keeps a list of rows in sync with data without rebuilding the whole list. */
    class Rows<T>(
        private val container: LinearLayout,
        private val keyOf: (T) -> String,
        private val create: (T) -> View,
        private val bind: (View, T) -> Unit
    ) {
        private val views = LinkedHashMap<String, View>()

        fun set(items: List<T>) {
            val wanted = HashSet<String>()
            items.forEach { wanted.add(keyOf(it)) }
            val iterator = views.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (!wanted.contains(entry.key)) {
                    container.removeView(entry.value)
                    iterator.remove()
                }
            }
            items.forEachIndexed { index, item ->
                val key = keyOf(item)
                var view = views[key]
                if (view == null) {
                    view = create(item)
                    views[key] = view
                    container.addView(view)
                }
                bind(view, item)
                val current = container.indexOfChild(view)
                if (current != index) {
                    container.removeView(view)
                    container.addView(view, index.coerceIn(0, container.childCount))
                }
            }
        }
    }
}
