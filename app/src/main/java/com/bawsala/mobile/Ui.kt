package com.bawsala.mobile

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** ألوان وأدوات بسيطة للشاشات اللي مكتوبة بالكود (الربط ورسالة "مش قادر أوصل"). */
object Ui {
    val BG = Color.parseColor("#0D1117")
    val PANEL = Color.parseColor("#151B23")
    val PANEL2 = Color.parseColor("#1C2430")
    val BORDER = Color.parseColor("#2A3444")
    val TEXT = Color.parseColor("#E6EDF3")
    val MUTED = Color.parseColor("#8B98A9")
    val ACCENT = Color.parseColor("#D4A72C")
    val SELL = Color.parseColor("#EF4444")
    val BUY = Color.parseColor("#22C55E")

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun text(ctx: Context, s: String, size: Float = 15f, color: Int = TEXT, bold: Boolean = false,
             center: Boolean = false): TextView {
        val t = TextView(ctx)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        t.setLineSpacing(0f, 1.15f)
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        t.gravity = if (center) Gravity.CENTER else Gravity.START
        t.textDirection = View.TEXT_DIRECTION_RTL
        return t
    }

    fun bg(ctx: Context, color: Int, stroke: Int = 0, radius: Int = 12): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(ctx, radius).toFloat()
        if (stroke != 0) d.setStroke(dp(ctx, 1), stroke)
        return d
    }

    fun button(ctx: Context, s: String, primary: Boolean = false, danger: Boolean = false): Button {
        val b = Button(ctx)
        b.text = s
        b.isAllCaps = false
        b.textSize = 15f
        b.setTypeface(b.typeface, Typeface.BOLD)
        b.minHeight = dp(ctx, 48)
        b.stateListAnimator = null
        when {
            primary -> {
                b.setTextColor(Color.parseColor("#111111"))
                b.background = bg(ctx, ACCENT)
            }
            danger -> {
                b.setTextColor(SELL)
                b.background = bg(ctx, PANEL2, SELL)
            }
            else -> {
                b.setTextColor(TEXT)
                b.background = bg(ctx, PANEL2, BORDER)
            }
        }
        b.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8))
        return b
    }

    fun input(ctx: Context, hint: String, value: String = "", numeric: Boolean = false): EditText {
        val e = EditText(ctx)
        e.hint = hint
        e.setText(value)
        e.setTextColor(TEXT)
        e.setHintTextColor(MUTED)
        e.textSize = 17f
        e.isSingleLine = true
        e.textDirection = View.TEXT_DIRECTION_LTR
        e.gravity = Gravity.CENTER
        e.inputType = if (numeric) InputType.TYPE_CLASS_NUMBER
                      else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        e.background = bg(ctx, PANEL2, BORDER, 10)
        e.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
        return e
    }

    fun gap(ctx: Context, h: Int): View {
        val v = View(ctx)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(ctx, h))
        return v
    }

    fun full(ctx: Context, top: Int = 8): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                                           LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(ctx, top)
        return lp
    }

    /** يفتح تطبيق Tailscale، ولو مش متسطّب يفتح صفحته على جوجل بلاي. */
    fun openTailscale(ctx: Context) {
        val pm = ctx.packageManager
        val i = pm.getLaunchIntentForPackage("com.tailscale.ipn")
        try {
            if (i != null) {
                ctx.startActivity(i)
            } else {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.tailscale.ipn")))
            }
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=com.tailscale.ipn")))
            } catch (e2: Exception) { }
        }
    }
}
