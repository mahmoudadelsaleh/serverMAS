package com.mas.client

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** The same dark Arabic look as the server app, so the two feel like one product. */
object UiKit {

    const val BG = "#05070D"
    const val CARD = "#0B1220"
    const val CARD_ALT = "#0E1728"
    const val STROKE = "#1E2A3F"
    const val TEXT = "#EEF4FF"
    const val MUTED = "#8EA6C8"
    const val BLUE = "#0EA5E9"
    const val DEEP = "#2563EB"
    const val GREEN = "#0F766E"
    const val RED = "#B91C1C"
    const val SLATE = "#1E293B"

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor(CARD))
            cornerRadius = dp(context, 16).toFloat()
            setStroke(dp(context, 1), Color.parseColor(STROKE))
        }
        setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(context, 10) }
    }

    fun title(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
    }

    fun label(context: Context, text: String, size: Float = 12.5f, color: String = MUTED): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(Color.parseColor(color))
            textSize = size
            setLineSpacing(dp(context, 3).toFloat(), 1f)
        }

    fun button(context: Context, text: String, color: String): Button = Button(context).apply {
        this.text = text
        textSize = 13f
        isAllCaps = false
        setTextColor(Color.WHITE)
        stateListAnimator = null
        background = GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(context, 11).toFloat()
        }
        minHeight = dp(context, 42)
        minWidth = 0
        setPadding(dp(context, 10), 0, dp(context, 10), 0)
    }

    fun field(context: Context, hintText: String, inputTypeFlag: Int = InputType.TYPE_CLASS_TEXT): EditText =
        EditText(context).apply {
            hint = hintText
            inputType = inputTypeFlag
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7C8FA9"))
            textSize = 14f
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#08101E"))
                cornerRadius = dp(context, 10).toFloat()
                setStroke(dp(context, 1), Color.parseColor(STROKE))
            }
        }

    fun rowBox(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor(CARD_ALT))
            cornerRadius = dp(context, 12).toFloat()
            setStroke(dp(context, 1), Color.parseColor(STROKE))
        }
        setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(context, 8) }
    }

    fun weight(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(0, -2, 1f)

    fun gap(context: Context, widthDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(context, widthDp), 1)
    }

    fun spacer(context: Context, heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp))
    }
}
