package com.bawsala.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * خدمة شغالة في الخلفية:
 * • كل 10 ثواني بتسأل بوصلة على الكمبيوتر عن التنبيهات والصفقات الجديدة وبتطلّعها إشعارات.
 * • L10: الصفقات لايف — إشعار ثابت على شاشة القفل بيتحدّث كل 5 ثواني والشاشة شغالة (كل دقيقة وهي مطفية)،
 *   والمربع اللي على الشاشة الرئيسية بيتحدّث معاه.
 */
class NotifyService : Service() {
    companion object {
        const val CH_SERVICE = "bw_service"
        const val CH_TRADES = "bw_trades"
        const val CH_ALERTS = "bw_alerts"
        const val CH_LIVE = "bw_live"
        const val ID_FG = 1
        const val ID_AUTH = 2
        const val ACTION_REFRESH = "com.bawsala.mobile.REFRESH"

        /** الخدمة محتاجة تشتغل؟ (الإشعارات، أو الصفقات لايف، أو فيه مربع على الشاشة الرئيسية) */
        fun wanted(ctx: Context): Boolean {
            val p = Prefs(ctx)
            return p.paired && (p.notify || p.live || LiveWidget.has(ctx))
        }

        fun start(ctx: Context, refresh: Boolean = false) {
            try {
                val i = Intent(ctx, NotifyService::class.java)
                if (refresh) i.action = ACTION_REFRESH
                ContextCompat.startForegroundService(ctx, i)
            } catch (e: Exception) { }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, NotifyService::class.java)) } catch (e: Exception) { }
        }
    }

    private lateinit var prefs: Prefs
    private var exec: ScheduledExecutorService? = null
    private var fails = 0
    private var liveFails = 0
    private var lastEvents = 0L
    private var lastLive = 0L
    private var lastWanted = 0L
    private var fgLive = false
    @Volatile private var kick = false
    private var screenRx: BroadcastReceiver? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        channels()
        // الشاشة نورت / الموبايل اتفتح: نحدّث الصفقات على طول (مانستناش الدورة الجاية)
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { kick = true }
        }
        val f = IntentFilter()
        f.addAction(Intent.ACTION_SCREEN_ON)
        f.addAction(Intent.ACTION_USER_PRESENT)
        try {
            ContextCompat.registerReceiver(this, rx, f, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenRx = rx
        } catch (e: Exception) { }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        fgLive = prefs.live
        val snap = Live.parse(prefs.liveSnap)
        val n = if (fgLive) liveNotif(snap, stale = true) else fgNotif("متصل بالكمبيوتر — التنبيهات والصفقات هتوصلك هنا")
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(ID_FG, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(ID_FG, n)
            }
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!wanted(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_REFRESH) kick = true
        if (exec == null) {
            val ex = Executors.newSingleThreadScheduledExecutor()
            ex.scheduleWithFixedDelay({ loop() }, 300, 1500, TimeUnit.MILLISECONDS)
            exec = ex
        }
        return START_STICKY
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val s = NotificationChannel(CH_SERVICE, "اتصال بوصلة", NotificationManager.IMPORTANCE_MIN)
        s.description = "إشعار ثابت بيوضح إن التطبيق متصل بالكمبيوتر"
        s.setShowBadge(false)
        val t = NotificationChannel(CH_TRADES, "الصفقات", NotificationManager.IMPORTANCE_HIGH)
        t.description = "فتح وقفل الصفقات، الهدف اليومي، ووقف الخسارة"
        val a = NotificationChannel(CH_ALERTS, "تنبيهات السوق", NotificationManager.IMPORTANCE_DEFAULT)
        a.description = "انعكاس واستمرار الاتجاه وباقي تنبيهات بوصلة"
        // L10: من غير صوت ولا هزاز، بس بيبان على شاشة القفل بالأرقام
        val l = NotificationChannel(CH_LIVE, "الصفقات لايف (شاشة القفل)", NotificationManager.IMPORTANCE_DEFAULT)
        l.description = "ربح النهارده والصفقات المفتوحة — بيتحدّث كل كام ثانية"
        l.setSound(null, null)
        l.enableVibration(false)
        l.enableLights(false)
        l.setShowBadge(false)
        l.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        nm.createNotificationChannels(listOf(s, t, a, l))
    }

    private fun openApp(): PendingIntent {
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun fgNotif(text: String): Notification =
        NotificationCompat.Builder(this, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("بوصلة")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColor(Color.parseColor("#D4A72C"))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openApp())
            .build()

    /** L10: الإشعار الثابت اللي على شاشة القفل — ربح النهارده والعائم وكل صفقة مفتوحة. */
    private fun liveNotif(s: Live.Snap?, stale: Boolean, err: String = ""): Notification {
        val b = NotificationCompat.Builder(this, CH_LIVE)
            .setSmallIcon(R.drawable.ic_stat)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openApp())
            .setShowWhen(true)
        val at = prefs.liveAt
        b.setWhen(if (at > 0) at else System.currentTimeMillis())
        if (s == null || s.accs.isEmpty()) {
            return b.setContentTitle("بوصلة")
                .setContentText(if (err.isNotEmpty()) err else "بيجيب الصفقات من الكمبيوتر…")
                .setColor(Live.GOLD)
                .build()
        }
        val title = Live.headline(s)
        val one = s.accs.singleOrNull()
        val lines = ArrayList<CharSequence>()
        val allPos = s.accs.flatMap { a -> a.pos.map { Pair(a, it) } }
        if (one == null) for (a in s.accs) lines.add(Live.accLine(a))
        for ((a, p) in allPos.sortedByDescending { kotlin.math.abs(it.second.pl) }.take(7)) {
            lines.add(if (one == null) android.text.SpannableStringBuilder(a.name.take(10) + " ").append(Live.posLine(p))
                      else Live.posLine(p))
        }
        val text = when {
            !s.anyCon -> "بوصلة على الكمبيوتر مش متصل بالميتاتريدر"
            s.nPos == 0 -> "مفيش صفقات مفتوحة" + (one?.eq?.let { " • الإكويتي " + Live.money(it, one.cur, false) } ?: "")
            else -> Live.iso(s.nPos.toString()) + " صفقة مفتوحة: " +
                allPos.sortedByDescending { kotlin.math.abs(it.second.pl) }.take(2)
                    .joinToString(" • ") { Live.posLine(it.second).toString() }
        }
        val st = NotificationCompat.InboxStyle().setBigContentTitle(title)
        for (l in lines) st.addLine(l)
        if (s.nPos > 7) st.addLine("و" + Live.iso((s.nPos - 7).toString()) + " صفقة تانية")
        if (one?.eq != null && one.bal != null) st.addLine("الإكويتي " + Live.money(one.eq, one.cur, false) + " • الرصيد " +
                                                         Live.money(one.bal, one.cur, false))
        val sub = when {
            stale && err.isNotEmpty() -> err
            stale -> "آخر تحديث " + SimpleDateFormat("HH:mm", Locale.US).format(Date(if (at > 0) at else System.currentTimeMillis()))
            one != null -> one.name
            else -> s.pc
        }
        st.setSummaryText(sub)
        val ref = s.oneCur?.let { s.day } ?: (one?.day ?: 0.0)
        return b.setContentTitle(title)
            .setContentText(if (stale && err.isNotEmpty()) "$err — $text" else text)
            .setSubText(sub)
            .setStyle(st)
            .setColor(if (stale) Live.MUTED else Live.color(ref).let { if (ref == 0.0) Live.GOLD else it })
            .build()
    }

    private fun postFg(n: Notification) {
        try {
            NotificationManagerCompat.from(this).notify(ID_FG, n)
        } catch (e: SecurityException) { }
    }

    private fun updateFg(text: String) {
        if (fgLive) return                         // إشعار اللايف هو اللي بيوضح الاتصال
        postFg(fgNotif(text))
    }

    private fun interactive(): Boolean = try {
        getSystemService(PowerManager::class.java)?.isInteractive ?: true
    } catch (e: Exception) { true }

    /** كل ثانية ونص: بيقرر يسأل عن إيه (الإشعارات كل 10 ثواني، اللايف كل 5 ثواني والشاشة شغالة). */
    private fun loop() {
        try {
            if (!prefs.paired) {
                main.post { stopSelf() }
                return
            }
            val now = SystemClock.elapsedRealtime()
            if (now - lastWanted > 30_000) {
                lastWanted = now
                if (!wanted(this)) {
                    main.post { stopSelf() }
                    return
                }
            }
            if (prefs.live != fgLive) {                // اللايف اتقفل أو اتفتح من الإعدادات
                fgLive = prefs.live
                postFg(if (fgLive) liveNotif(Live.parse(prefs.liveSnap), stale = true)
                       else fgNotif("متصل بالكمبيوتر — التنبيهات والصفقات هتوصلك هنا"))
                kick = true
            }
            if (prefs.notify && now - lastEvents >= 10_000) {
                lastEvents = now
                pollEvents()
            }
            if (fgLive || LiveWidget.has(this)) {
                val every = if (!interactive()) 60_000L else if (fgLive) 5_000L else 15_000L
                if (kick || now - lastLive >= every) {
                    kick = false
                    lastLive = now
                    pollLive()
                }
            }
        } catch (e: Exception) { }
    }

    private fun pollLive() {
        val r = Net.req(prefs.base + "/api/live", token = prefs.token, timeoutMs = 6000)
        if (r.code == 401) {
            authLost()
            return
        }
        val j = if (r.ok) r.json() else null
        val s = Live.parse(j)
        if (s == null) {
            liveFails++
            if (liveFails >= 2) {
                val old = Live.parse(prefs.liveSnap)
                val err = if (r.reachable && r.ok) "بوصلة لسه بيجهّز" else "مش قادر يوصل للكمبيوتر"
                if (fgLive) postFg(liveNotif(old, stale = true, err = err))
                LiveWidget.updateAll(this, old, prefs.liveAt, err)
            }
            return
        }
        liveFails = 0
        prefs.liveSnap = r.body
        prefs.liveAt = System.currentTimeMillis()
        if (fgLive) postFg(liveNotif(s, stale = false))
        LiveWidget.updateAll(this, s, prefs.liveAt, "")
    }

    private fun pollEvents() {
        try {
            val r = Net.req(prefs.base + "/api/events?since=" + prefs.lastSeq, token = prefs.token, timeoutMs = 8000)
            if (r.code == 401) {
                authLost()
                return
            }
            if (!r.ok) {
                fails++
                if (fails == 3) updateFg("مش قادر يوصل للكمبيوتر دلوقتي — هيحاول تاني لوحده")
                return
            }
            if (fails >= 3) updateFg("متصل بالكمبيوتر — آخر تحديث " +
                SimpleDateFormat("HH:mm", Locale.US).format(Date()))
            fails = 0
            val j = r.json()
            val seq = j.optLong("seq", prefs.lastSeq)
            val boot = j.optString("boot", "")
            val first = prefs.lastSeq < 0 || boot != prefs.boot     // أول مرة أو بوصلة اتقفل واتفتح: مانعرضش القديم
            val evs = j.optJSONArray("events")
            if (!first && evs != null) {
                for (k in 0 until evs.length()) show(evs.getJSONObject(k))
                if (evs.length() > 0) kick = true             // صفقة اتفتحت/اتقفلت: اللايف يتحدّث على طول
            }
            prefs.boot = boot
            prefs.lastSeq = seq
        } catch (e: Exception) {
            fails++
        }
    }

    private fun show(ev: JSONObject) {
        val trade = ev.optString("kind") == "trade"
        val dir = ev.optInt("dir", 0)
        val title = ev.optString("ntitle", ev.optString("title", "بوصلة"))
        val body = ev.optString("nbody", ev.optString("detail", ""))
        val color = when {
            dir > 0 -> Color.parseColor("#22C55E")
            dir < 0 -> Color.parseColor("#EF4444")
            else -> Color.parseColor("#D4A72C")
        }
        val n = NotificationCompat.Builder(this, if (trade) CH_TRADES else CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setColor(color)
            .setAutoCancel(true)
            .setWhen(ev.optLong("t", System.currentTimeMillis() / 1000) * 1000)
            .setShowWhen(true)
            .setPriority(if (trade) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openApp())
            .build()
        try {
            NotificationManagerCompat.from(this).notify(1000 + (ev.optLong("seq", 0) % 50000).toInt(), n)
        } catch (e: SecurityException) { }
    }

    private fun authLost() {
        prefs.clearPairing()
        val n = NotificationCompat.Builder(this, CH_TRADES)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("بوصلة: الموبايل اتفصل عن الكمبيوتر")
            .setContentText("افتح التطبيق واربطه تاني من «اربط موبايل» في بوصلة")
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        try { NotificationManagerCompat.from(this).notify(ID_AUTH, n) } catch (e: SecurityException) { }
        LiveWidget.updateAll(this, null, 0L, "الموبايل اتفصل — افتح التطبيق واربطه تاني")
        main.post { stopSelf() }
    }

    override fun onDestroy() {
        exec?.shutdownNow()
        exec = null
        screenRx?.let { try { unregisterReceiver(it) } catch (e: Exception) { } }
        screenRx = null
        super.onDestroy()
    }
}
