package com.bawsala.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.util.concurrent.Executors

/** شاشة ربط الموبايل ببوصلة اللي على الكمبيوتر: امسح الكود أو اكتب العنوان والكود بإيدك. */
class SetupActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var hostEt: android.widget.EditText
    private lateinit var portEt: android.widget.EditText
    private lateinit var codeEt: android.widget.EditText
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var scanBtn: android.widget.Button
    private lateinit var pairBtn: android.widget.Button
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var altHost = ""

    private val scanner = registerForActivityResult(ScanContract()) { res ->
        val txt = res.contents
        if (txt != null) onScanned(txt)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val sc = ScrollView(this)
        sc.setBackgroundColor(Ui.BG)
        sc.isFillViewport = true
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val p = Ui.dp(this, 20)
        col.setPadding(p, Ui.dp(this, 28), p, p)
        sc.addView(col)

        col.addView(Ui.text(this, "🧭 بوصلة", 30f, Ui.ACCENT, bold = true, center = true), Ui.full(this, 0))
        col.addView(Ui.text(this, "اربط الموبايل ببوصلة اللي شغال على الكمبيوتر", 16f, Ui.TEXT, bold = true,
            center = true), Ui.full(this, 6))

        val steps = LinearLayout(this)
        steps.orientation = LinearLayout.VERTICAL
        steps.background = Ui.bg(this, Ui.PANEL, Ui.BORDER, 14)
        steps.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        steps.addView(Ui.text(this,
            "١. سطّب Tailscale على الكمبيوتر والموبايل وسجّل فيهم بنفس الإيميل، وخليه شغال.\n" +
            "٢. في بوصلة على الكمبيوتر دوس «📱 الموبايل» فوق ← «اربط موبايل جديد».\n" +
            "٣. امسح المربع اللي هيظهر بالكاميرا — أو اكتب العنوان والكود بإيدك تحت.",
            14.5f, Ui.TEXT))
        col.addView(steps, Ui.full(this, 18))

        scanBtn = Ui.button(this, "📷  امسح الكود من شاشة الكمبيوتر", primary = true)
        scanBtn.setOnClickListener { scan() }
        col.addView(scanBtn, Ui.full(this, 16))

        col.addView(Ui.text(this, "أو اكتب بإيدك:", 14f, Ui.MUTED), Ui.full(this, 20))
        col.addView(Ui.text(this, "عنوان الكمبيوتر على Tailscale (بيبان في بوصلة):", 13.5f, Ui.MUTED), Ui.full(this, 8))
        hostEt = Ui.input(this, "100.x.y.z", prefs.host)
        col.addView(hostEt, Ui.full(this, 4))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val c1 = LinearLayout(this)
        c1.orientation = LinearLayout.VERTICAL
        c1.addView(Ui.text(this, "كود الربط (6 أرقام):", 13.5f, Ui.MUTED))
        codeEt = Ui.input(this, "000000", "", numeric = true)
        c1.addView(codeEt, Ui.full(this, 4))
        val c2 = LinearLayout(this)
        c2.orientation = LinearLayout.VERTICAL
        c2.addView(Ui.text(this, "البورت:", 13.5f, Ui.MUTED))
        portEt = Ui.input(this, "8765", prefs.port.toString(), numeric = true)
        c2.addView(portEt, Ui.full(this, 4))
        val lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)
        val lp2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp2.marginStart = Ui.dp(this, 10)
        row.addView(c1, lp1)
        row.addView(c2, lp2)
        col.addView(row, Ui.full(this, 8))

        pairBtn = Ui.button(this, "اربط")
        pairBtn.setOnClickListener {
            altHost = ""
            pair(listOf(hostEt.text.toString().trim()))
        }
        col.addView(pairBtn, Ui.full(this, 14))

        progress = ProgressBar(this)
        progress.visibility = View.GONE
        val lpP = Ui.full(this, 12)
        lpP.gravity = Gravity.CENTER_HORIZONTAL
        col.addView(progress, lpP)
        status = Ui.text(this, "", 14.5f, Ui.SELL, bold = true, center = true)
        col.addView(status, Ui.full(this, 8))

        val ts = Ui.button(this, "افتح Tailscale")
        ts.setOnClickListener { Ui.openTailscale(this) }
        col.addView(ts, Ui.full(this, 22))
        col.addView(Ui.text(this, "الكمبيوتر لازم يفضل صاحي وبوصلة مفتوح عليه، و«الاتصال بالموبايل» شغال في بوصلة.",
            12.5f, Ui.MUTED, center = true), Ui.full(this, 14))

        setContentView(sc)
        intent?.data?.let { onScanned(it.toString()) }
    }

    private fun scan() {
        val o = ScanOptions()
        o.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        o.setPrompt("وجّه الكاميرا على المربع اللي في بوصلة على الكمبيوتر")
        o.setBeepEnabled(false)
        o.setOrientationLocked(false)
        scanner.launch(o)
    }

    private fun onScanned(txt: String) {
        val u = try { Uri.parse(txt.trim()) } catch (e: Exception) { null }
        if (u == null || u.scheme != "bawsala") {
            showStatus("ده مش كود بوصلة — امسح المربع اللي ظاهر في «اربط موبايل» على الكمبيوتر")
            return
        }
        val h = u.getQueryParameter("h") ?: ""
        val port = u.getQueryParameter("p") ?: "8765"
        val code = u.getQueryParameter("c") ?: ""
        altHost = u.getQueryParameter("l") ?: ""
        prefs.pcName = u.getQueryParameter("n") ?: ""
        hostEt.setText(h)
        portEt.setText(port)
        codeEt.setText(code)
        pair(listOf(h, altHost).filter { it.isNotEmpty() })
    }

    private fun showStatus(s: String, ok: Boolean = false) {
        status.text = s
        status.setTextColor(if (ok) Ui.BUY else Ui.SELL)
    }

    private fun busy(on: Boolean) {
        progress.visibility = if (on) View.VISIBLE else View.GONE
        pairBtn.isEnabled = !on
        scanBtn.isEnabled = !on
    }

    private fun pair(hosts: List<String>) {
        val port = portEt.text.toString().trim().toIntOrNull() ?: 8765
        val code = codeEt.text.toString().filter { it.isDigit() }
        if (hosts.isEmpty() || hosts[0].isEmpty()) { showStatus("اكتب عنوان الكمبيوتر"); return }
        if (code.length != 6) { showStatus("الكود 6 أرقام — بيظهر في بوصلة على الكمبيوتر"); return }
        busy(true)
        showStatus("بيتصل بالكمبيوتر…", ok = true)
        val dev = prefs.device
        io.execute {
            var msg = ""
            for (h in hosts) {
                val r = Net.pair(h, port, code, dev)
                if (r.ok) {
                    val tok = r.json().optString("token", "")
                    if (tok.isNotEmpty()) {
                        prefs.host = h
                        prefs.altHost = hosts.firstOrNull { it != h } ?: ""
                        prefs.port = port
                        prefs.token = tok
                        prefs.lastSeq = -1L
                        val pc = r.json().optString("pc", "")
                        if (pc.isNotEmpty()) prefs.pcName = pc
                        main.post { done() }
                        return@execute
                    }
                }
                msg = when {
                    !r.reachable -> "مش قادر أوصل للكمبيوتر على $h — اتأكد إن Tailscale شغال على الموبايل والكمبيوتر، " +
                                    "وإن «الاتصال بالموبايل» شغال في بوصلة"
                    r.code == 403 && r.msg.isNotEmpty() -> r.msg
                    else -> r.msg.ifEmpty { "حصلت مشكلة (${r.code})" }
                }
                if (r.reachable) break
            }
            main.post {
                busy(false)
                showStatus(msg)
            }
        }
    }

    private fun done() {
        busy(false)
        showStatus("✔ اتربط", ok = true)
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdownNow()
    }
}
