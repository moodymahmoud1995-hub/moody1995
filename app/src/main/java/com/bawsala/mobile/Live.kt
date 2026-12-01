package com.bawsala.mobile

import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * L10: ملخص الحسابات اللي جاي من بوصلة على الكمبيوتر (/api/live) —
 * للإشعار الثابت على شاشة القفل وللمربع اللي على الشاشة الرئيسية.
 */
object Live {
    data class Pos(val sym: String, val dir: Int, val vol: Double, val pl: Double, val mine: Boolean)

    data class Acc(
        val id: String, val name: String, val cur: String, val con: Boolean,
        val bal: Double?, val eq: Double?, val fl: Double?, val day: Double?, val dayPct: Double?,
        val auto: Boolean, val n: Int, val pos: List<Pos>, val hit: Boolean, val lossHit: Boolean
    )

    data class Snap(val accs: List<Acc>, val pc: String, val demo: Boolean) {
        val nPos: Int get() = accs.sumOf { it.n }
        val oneCur: String? get() = accs.filter { it.con }.map { it.cur }.distinct().singleOrNull()
        val day: Double get() = accs.sumOf { it.day ?: 0.0 }
        val fl: Double get() = accs.sumOf { it.fl ?: 0.0 }
        val anyCon: Boolean get() = accs.any { it.con }
    }

    val GREEN = Color.parseColor("#22C55E")
    val RED = Color.parseColor("#EF4444")
    val GOLD = Color.parseColor("#D4A72C")
    val MUTED = Color.parseColor("#8B98A9")

    fun parse(j: JSONObject?): Snap? {
        if (j == null || !j.optBoolean("ok", false)) return null
        val arr = j.optJSONArray("accounts") ?: return null
        val out = ArrayList<Acc>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val ps = ArrayList<Pos>()
            val pa = a.optJSONArray("pos")
            if (pa != null) {
                for (k in 0 until pa.length()) {
                    val p = pa.optJSONObject(k) ?: continue
                    ps.add(Pos(p.optString("s"), p.optInt("d", 1), p.optDouble("v", 0.0), p.optDouble("p", 0.0),
                               p.optInt("b", 0) == 1))
                }
            }
            out.add(Acc(a.optString("id"), a.optString("name"), a.optString("cur"), a.optBoolean("con", false),
                        num(a, "bal"), num(a, "eq"), num(a, "fl"), num(a, "day"), num(a, "day_pct"),
                        a.optBoolean("auto", false), a.optInt("n", ps.size), ps,
                        a.optBoolean("hit", false), a.optBoolean("loss_hit", false)))
        }
        return Snap(out, j.optString("pc"), j.optBoolean("demo", false))
    }

    fun parse(s: String): Snap? = try { if (s.isEmpty()) null else parse(JSONObject(s)) } catch (e: Exception) { null }

    private fun num(o: JSONObject, k: String): Double? {
        if (!o.has(k) || o.isNull(k)) return null
        val v = o.optDouble(k)
        return if (v.isNaN()) null else v
    }

    private val df = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val lf = DecimalFormat("0.00", DecimalFormatSymbols(Locale.US))

    /** رقم معزول (من الشمال لليمين) جوه نص عربي. */
    fun iso(s: String): String = "⁦" + s + "⁩"

    fun money(x: Double, cur: String = "", sign: Boolean = true): String =
        iso((if (sign && x > 0) "+" else "") + df.format(x) + (if (cur.isNotEmpty()) " $cur" else ""))

    fun lot(v: Double): String = iso(lf.format(v))

    fun color(x: Double): Int = if (x > 0) GREEN else if (x < 0) RED else MUTED

    /** سطر صفقة ملوّن: ▲ XAUUSD 0.10  +12.30 */
    fun posLine(p: Pos, cur: String = ""): CharSequence {
        val b = SpannableStringBuilder()
        val arrow = if (p.dir > 0) "▲ " else "▼ "
        b.append(arrow, ForegroundColorSpan(if (p.dir > 0) GREEN else RED), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.append(p.sym + " " + lot(p.vol) + "   ")
        val st = b.length
        b.append(money(p.pl, cur))
        b.setSpan(ForegroundColorSpan(color(p.pl)), st, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.setSpan(StyleSpan(Typeface.BOLD), st, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return b
    }

    /** «اليوم +45.20 USD • العائم +12.30» لحساب واحد أو مجموع الحسابات. */
    fun headline(s: Snap): String {
        val one = s.accs.singleOrNull()
        if (one != null) {
            if (!one.con) return "بوصلة مش متصل بالميتاتريدر"
            return "اليوم " + money(one.day ?: 0.0, one.cur) + " • العائم " + money(one.fl ?: 0.0)
        }
        val cur = s.oneCur
        if (cur != null) return "اليوم " + money(s.day, cur) + " • العائم " + money(s.fl) + " • " + iso(s.accs.size.toString()) + " حسابات"
        return s.accs.joinToString(" • ") { it.name + " " + money(it.day ?: 0.0, it.cur) }
    }

    fun accLine(a: Acc): CharSequence {
        val b = SpannableStringBuilder()
        b.append(a.name + ": ", StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (!a.con) {
            b.append("مش متصل")
            return b
        }
        b.append("اليوم ")
        val st = b.length
        b.append(money(a.day ?: 0.0, a.cur))
        b.setSpan(ForegroundColorSpan(color(a.day ?: 0.0)), st, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.append(" • العائم ")
        val s2 = b.length
        b.append(money(a.fl ?: 0.0))
        b.setSpan(ForegroundColorSpan(color(a.fl ?: 0.0)), s2, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (a.auto) b.append(" • 🤖")
        return b
    }
}
