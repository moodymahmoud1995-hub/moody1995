package com.bawsala.mobile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * L10: مربع بوصلة على الشاشة الرئيسية — ربح النهارده والعائم والصفقات المفتوحة من غير ما تفتح التطبيق.
 * الأرقام بتيجي من خدمة الإشعارات (كل 15 ثانية والشاشة شغالة)، ودوسة على المربع بتفتح التطبيق
 * ودوسة على ↻ بتحدّث على طول.
 */
class LiveWidget : AppWidgetProvider() {
    companion object {
        @Volatile private var cacheAt = 0L
        @Volatile private var cacheHas = false

        fun ids(ctx: Context): IntArray = try {
            AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, LiveWidget::class.java))
        } catch (e: Exception) { IntArray(0) }

        /** فيه مربع على الشاشة؟ (بنفتكر الإجابة 30 ثانية عشان مانسألش الأندرويد كل شوية) */
        fun has(ctx: Context): Boolean {
            val now = SystemClock.elapsedRealtime()
            if (now - cacheAt > 30_000 || cacheAt == 0L) {
                cacheHas = ids(ctx).isNotEmpty()
                cacheAt = now
            }
            return cacheHas
        }

        fun forget() { cacheAt = 0L }

        fun updateAll(ctx: Context, s: Live.Snap?, at: Long, err: String) {
            val ids = ids(ctx)
            if (ids.isEmpty()) return
            try {
                AppWidgetManager.getInstance(ctx).updateAppWidget(ids, build(ctx, s, at, err))
            } catch (e: Exception) { }
        }

        fun build(ctx: Context, s: Live.Snap?, at: Long, err: String): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_live)
            val open = Intent(ctx, MainActivity::class.java)
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            rv.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 10, open,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            val ref = Intent(ctx, NotifyService::class.java).setAction(NotifyService.ACTION_REFRESH)
            rv.setOnClickPendingIntent(R.id.w_refresh, PendingIntent.getForegroundService(ctx, 11, ref,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            val tm = if (at > 0) SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(at)) else ""
            rv.setTextViewText(R.id.w_time, Live.iso(tm))
            if (s == null || s.accs.isEmpty()) {
                rv.setTextViewText(R.id.w_day, "—")
                rv.setTextColor(R.id.w_day, Live.MUTED)
                rv.setTextViewText(R.id.w_sub, if (err.isNotEmpty()) err else "افتح التطبيق مرة عشان يتصل بالكمبيوتر")
                rv.setViewVisibility(R.id.w_pos, View.GONE)
                return rv
            }
            val one = s.accs.singleOrNull()
            val cur = one?.cur ?: (s.oneCur ?: "")
            val day = if (one != null) (one.day ?: 0.0) else s.day
            rv.setTextViewText(R.id.w_day, if (one != null && !one.con) "مش متصل" else Live.money(day, cur))
            rv.setTextColor(R.id.w_day, if (err.isNotEmpty()) Live.MUTED else Live.color(day))
            val sub = StringBuilder("اليوم")
            if (one != null) {
                one.fl?.let { sub.append(" • العائم ").append(Live.money(it)) }
                one.eq?.let { sub.append(" • الإكويتي ").append(Live.money(it, "", false)) }
            } else {
                sub.append(" • العائم ").append(Live.money(s.fl)).append(" • ").append(Live.iso(s.accs.size.toString()))
                   .append(" حسابات")
            }
            if (err.isNotEmpty()) sub.append("\n⚠ ").append(err)
            rv.setTextViewText(R.id.w_sub, sub.toString())
            val b = SpannableStringBuilder()
            val all = s.accs.flatMap { a -> a.pos.map { Pair(a, it) } }.sortedByDescending { kotlin.math.abs(it.second.pl) }
            if (one == null) {
                for (a in s.accs) {
                    if (b.isNotEmpty()) b.append("\n")
                    b.append(Live.accLine(a))
                }
            }
            for ((a, p) in all.take(6)) {
                if (b.isNotEmpty()) b.append("\n")
                if (one == null) b.append(a.name.take(8) + " ")
                b.append(Live.posLine(p))
            }
            if (s.nPos > 6) b.append("\n…و").append(Live.iso((s.nPos - 6).toString())).append(" صفقة تانية")
            if (s.nPos == 0) b.append(if (b.isNotEmpty()) "\nمفيش صفقات مفتوحة" else "مفيش صفقات مفتوحة")
            rv.setTextViewText(R.id.w_pos, b)
            rv.setViewVisibility(R.id.w_pos, View.VISIBLE)
            return rv
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        forget()
        val p = Prefs(ctx)
        val s = Live.parse(p.liveSnap)
        val old = p.liveAt > 0 && System.currentTimeMillis() - p.liveAt > 3 * 60_000
        try {
            mgr.updateAppWidget(ids, build(ctx, if (p.paired) s else null, p.liveAt,
                                         if (!p.paired) "الموبايل مش مربوط — افتح التطبيق" else if (old) "آخر أرقام وصلت" else ""))
        } catch (e: Exception) { }
        if (p.paired) NotifyService.start(ctx, refresh = true)          // ممكن الأندرويد يرفض من الخلفية — مفيش مشكلة
    }

    override fun onEnabled(ctx: Context) {
        forget()
        if (Prefs(ctx).paired) NotifyService.start(ctx, refresh = true)
    }

    override fun onDeleted(ctx: Context, appWidgetIds: IntArray) { forget() }

    override fun onDisabled(ctx: Context) { forget() }
}
