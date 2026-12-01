package com.bawsala.mobile

import android.Manifest
import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * الشاشة الأساسية: واجهة بوصلة اللي جاية من الكمبيوتر (/m/) جوه WebView،
 * ولو الكمبيوتر مش بيرد بتظهر رسالة واضحة فيها إيه اللي ممكن يكون غلط.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var web: WebView
    private lateinit var errBox: ScrollView
    private lateinit var errText: TextView
    private lateinit var loading: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var loaded = false
    private var connecting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (!prefs.paired) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        buildUi()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!loaded || errBox.visibility == View.VISIBLE) {
                    moveTaskToBack(true)
                    return
                }
                web.evaluateJavascript("(window.bwBack && window.bwBack()) ? 1 : 0") { r ->
                    if (r != "1") moveTaskToBack(true)
                }
            }
        })
        connect()
        askNotifyPermission()
        if (NotifyService.wanted(this)) NotifyService.start(this)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildUi() {
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val root = FrameLayout(this)
        root.setBackgroundColor(Ui.BG)

        web = WebView(this)
        web.setBackgroundColor(Ui.BG)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.textZoom = 100
        s.setSupportZoom(false)
        s.builtInZoomControls = false
        s.displayZoomControls = false
        s.cacheMode = WebSettings.LOAD_NO_CACHE
        s.mediaPlaybackRequiresUserGesture = true
        web.isVerticalScrollBarEnabled = false
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.addJavascriptInterface(Bridge(), "BawsalaApp")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                loaded = true
                loading.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
                if (req.isForMainFrame) {
                    loaded = false
                    showError(unreachableText())
                }
            }

            override fun onReceivedHttpError(view: WebView, req: WebResourceRequest, resp: WebResourceResponse) {
                if (req.isForMainFrame && resp.statusCode == 403) {
                    loaded = false
                    showError(refusedText())
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (u.host == prefs.host || u.host == prefs.altHost) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { }
                return true
            }
        }
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                                                   FrameLayout.LayoutParams.MATCH_PARENT))

        // بيتصل…
        loading = LinearLayout(this)
        loading.orientation = LinearLayout.VERTICAL
        loading.gravity = Gravity.CENTER
        loading.setBackgroundColor(Ui.BG)
        loading.addView(Ui.text(this, "🧭", 54f, Ui.ACCENT, center = true))
        loading.addView(Ui.text(this, "بوصلة", 26f, Ui.ACCENT, bold = true, center = true))
        val pb = ProgressBar(this)
        val lpPb = LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36))
        lpPb.topMargin = Ui.dp(this, 18)
        loading.addView(pb, lpPb)
        loading.addView(Ui.text(this, "بيتصل بالكمبيوتر…", 14f, Ui.MUTED, center = true), Ui.full(this, 10))
        root.addView(loading, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                                                       FrameLayout.LayoutParams.MATCH_PARENT))

        // مش قادر أوصل
        errBox = ScrollView(this)
        errBox.setBackgroundColor(Ui.BG)
        errBox.isFillViewport = true
        errBox.visibility = View.GONE
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        val pad = Ui.dp(this, 22)
        col.setPadding(pad, pad, pad, pad)
        col.addView(Ui.text(this, "📡", 46f, Ui.MUTED, center = true))
        col.addView(Ui.text(this, "مش قادر أوصل للكمبيوتر", 20f, Ui.TEXT, bold = true, center = true), Ui.full(this, 8))
        errText = Ui.text(this, "", 14.5f, Ui.MUTED)
        col.addView(errText, Ui.full(this, 14))
        val retry = Ui.button(this, "حاول تاني", primary = true)
        retry.setOnClickListener { connect() }
        col.addView(retry, Ui.full(this, 22))
        val ts = Ui.button(this, "افتح Tailscale")
        ts.setOnClickListener { Ui.openTailscale(this) }
        col.addView(ts, Ui.full(this, 10))
        val setup = Ui.button(this, "إعدادات الاتصال / اربط تاني")
        setup.setOnClickListener { startActivity(Intent(this, SetupActivity::class.java)) }
        col.addView(setup, Ui.full(this, 10))
        errBox.addView(col)
        root.addView(errBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                                                      FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)
    }

    private fun unreachableText(): String {
        val pc = if (prefs.pcName.isNotEmpty()) " (${prefs.pcName})" else ""
        return "الكمبيوتر$pc على ${prefs.host}:${prefs.port} مش بيرد. اتأكد من:\n\n" +
               "• Tailscale شغال (Connected) على الموبايل والكمبيوتر بنفس الإيميل\n" +
               "• الكمبيوتر صاحي (مش نايم) وبوصلة مفتوح عليه\n" +
               "• «الاتصال بالموبايل» شغال في بوصلة (زرار 📱 الموبايل فوق)\n" +
               "• لو أول مرة: ويندوز ممكن يكون سأل «Allow access» لبوصلة — لازم توافق"
    }

    private fun refusedText(): String =
        "الكمبيوتر رد بس رفض الاتصال من الموبايل ده.\n\n" +
        "اتأكد إن Tailscale شغال (Connected) على الموبايل — بوصلة بيقبل بس الأجهزة اللي جوه Tailscale " +
        "(أو نفس الواي فاي لو فعّلت «اسمح بالاتصال من نفس الواي فاي» في نافذة 📱 الموبايل على الكمبيوتر)."

    private fun showError(msg: String) {
        errText.text = msg
        errBox.visibility = View.VISIBLE
        loading.visibility = View.GONE
    }

    private fun connect() {
        if (connecting) return
        connecting = true
        errBox.visibility = View.GONE
        loading.visibility = View.VISIBLE
        val hosts = listOf(prefs.host, prefs.altHost).filter { it.isNotEmpty() }
        io.execute {
            var good = ""
            var revoked = false
            var refused = false
            for (h in hosts) {
                val r = Net.ping(h, prefs.port, prefs.token)
                if (r.ok) {
                    if (!r.json().optBoolean("paired", true)) revoked = true
                    good = h
                    break
                }
                if (r.code == 403) refused = true             // الكمبيوتر رد بس رافض الجهاز ده (مش من Tailscale)
            }
            main.post {
                connecting = false
                when {
                    good.isEmpty() && refused -> showError(refusedText())
                    good.isEmpty() -> showError(unreachableText())
                    revoked -> {
                        prefs.clearPairing()
                        NotifyService.stop(this)
                        LiveWidget.updateAll(this, null, 0L, "الموبايل مش مربوط — افتح التطبيق")
                        showError("الموبايل ده اتشال من بوصلة على الكمبيوتر (أو الربط اتلغى).\n\nدوس «إعدادات الاتصال / اربط تاني» " +
                                  "واربطه من جديد.")
                    }
                    else -> {
                        if (good != prefs.host) {             // الواي فاي اشتغل والـ Tailscale لأ (أو العكس)
                            prefs.altHost = prefs.host
                            prefs.host = good
                        }
                        load()
                    }
                }
            }
        }
    }

    private fun load() {
        val url = prefs.base + "/m/#t=" + Uri.encode(prefs.token) + "&dev=" + Uri.encode(prefs.device)
        web.loadUrl(url)
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) {
            web.onResume()
            web.resumeTimers()
            if (loaded) web.evaluateJavascript("window.bwResume && window.bwResume()", null)
        }
    }

    // التطبيق في الخلفية: الواجهة بتقف خالص (بطارية ونت) — الإشعارات ليها خدمة لوحدها
    override fun onPause() {
        if (::web.isInitialized) {
            web.onPause()
            web.pauseTimers()
        }
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::web.isInitialized && !loaded && !connecting) connect()
    }

    // ---------------------------------------------------------------- الإشعارات
    private fun askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33 && (prefs.notify || prefs.live) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) {
            val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (!ok) {
                prefs.notify = false
                prefs.live = false
                if (NotifyService.wanted(this)) NotifyService.start(this) else NotifyService.stop(this)
            } else if (NotifyService.wanted(this)) {
                NotifyService.start(this, refresh = true)
            }
            pushNotifyState()
            pushLiveState()
        }
    }

    private fun setNotify(on: Boolean) {
        prefs.notify = on
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
                return
            }
            NotifyService.start(this)
        } else {
            if (NotifyService.wanted(this)) NotifyService.start(this) else NotifyService.stop(this)
        }
        pushNotifyState()
    }

    /** L10: الصفقات لايف على شاشة القفل. */
    private fun setLive(on: Boolean) {
        prefs.live = on
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
                return
            }
            NotifyService.start(this, refresh = true)
        } else {
            if (NotifyService.wanted(this)) NotifyService.start(this, refresh = true) else NotifyService.stop(this)
        }
        pushLiveState()
    }

    private fun pushLiveState() {
        if (::web.isInitialized) web.evaluateJavascript("window.bwLiveState && window.bwLiveState(${prefs.live})", null)
    }

    /** L10: يضيف مربع بوصلة على الشاشة الرئيسية (لو الشاشة الرئيسية بتسمح). */
    private fun pinWidget(): Boolean = try {
        val mgr = getSystemService(AppWidgetManager::class.java)
        if (mgr != null && mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, LiveWidget::class.java), null, null)
        } else false
    } catch (e: Exception) { false }

    private fun pushNotifyState() {
        if (::web.isInitialized) web.evaluateJavascript("window.bwNotifyState && window.bwNotifyState(${prefs.notify})", null)
    }

    private fun vibrate(ms: Int) {
        try {
            @Suppress("DEPRECATION")
            val v = getSystemService(VIBRATOR_SERVICE) as? Vibrator ?: return
            v.vibrate(VibrationEffect.createOneShot(ms.toLong().coerceIn(5, 300), VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { }
    }

    private fun forgetPc() {
        prefs.clearPairing()
        NotifyService.stop(this)
        LiveWidget.updateAll(this, null, 0L, "الموبايل مش مربوط — افتح التطبيق")
        startActivity(Intent(this, SetupActivity::class.java))
        finish()
    }

    /** اللي الواجهة (JavaScript) تقدر تطلبه من التطبيق. */
    inner class Bridge {
        @JavascriptInterface fun getToken(): String = prefs.token
        @JavascriptInterface fun deviceName(): String = prefs.device
        @JavascriptInterface fun appVersion(): String = BuildConfig.VERSION_NAME
        @JavascriptInterface fun isNotify(): Boolean = prefs.notify
        @JavascriptInterface fun setNotify(on: Boolean) { main.post { this@MainActivity.setNotify(on) } }
        @JavascriptInterface fun isLive(): Boolean = prefs.live
        @JavascriptInterface fun setLive(on: Boolean) { main.post { this@MainActivity.setLive(on) } }
        @JavascriptInterface fun pinWidget(): Boolean = this@MainActivity.pinWidget()
        @JavascriptInterface fun hasWidget(): Boolean = LiveWidget.ids(this@MainActivity).isNotEmpty()
        @JavascriptInterface fun vibrate(ms: Int) { main.post { this@MainActivity.vibrate(ms) } }
        @JavascriptInterface fun openTailscale() { main.post { Ui.openTailscale(this@MainActivity) } }
        @JavascriptInterface fun connection() {
            main.post { startActivity(Intent(this@MainActivity, SetupActivity::class.java)) }
        }
        @JavascriptInterface fun forget() { main.post { forgetPc() } }
        @JavascriptInterface fun unreachable() { main.post { if (!connecting) showError(unreachableText()) } }
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdownNow()
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
    }
}
