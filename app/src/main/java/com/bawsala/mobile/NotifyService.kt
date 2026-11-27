package com.bawsala.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
 * خدمة شغالة في الخلفية: كل 10 ثواني بتسأل بوصلة على الكمبيوتر عن التنبيهات والصفقات الجديدة
 * وبتطلّعها إشعارات على الموبايل. بتتقفل وتتفتح من إعدادات التطبيق.
 */
class NotifyService : Service() {
    companion object {
        const val CH_SERVICE = "bw_service"
        const val CH_TRADES = "bw_trades"
        const val CH_ALERTS = "bw_alerts"
        const val ID_FG = 1
        const val ID_AUTH = 2

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, NotifyService::class.java))
            } catch (e: Exception) { }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, NotifyService::class.java)) } catch (e: Exception) { }
        }
    }

    private lateinit var prefs: Prefs
    private var exec: ScheduledExecutorService? = null
    private var fails = 0
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        channels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = fgNotif("متصل بالكمبيوتر — التنبيهات والصفقات هتوصلك هنا")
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
        if (!prefs.paired || !prefs.notify) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (exec == null) {
            val ex = Executors.newSingleThreadScheduledExecutor()
            ex.scheduleWithFixedDelay({ poll() }, 1, 10, TimeUnit.SECONDS)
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
        nm.createNotificationChannels(listOf(s, t, a))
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

    private fun updateFg(text: String) {
        try {
            NotificationManagerCompat.from(this).notify(ID_FG, fgNotif(text))
        } catch (e: SecurityException) { }
    }

    private fun poll() {
        if (!prefs.paired) {
            main.post { stopSelf() }
            return
        }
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
        main.post { stopSelf() }
    }

    override fun onDestroy() {
        exec?.shutdownNow()
        exec = null
        super.onDestroy()
    }
}
