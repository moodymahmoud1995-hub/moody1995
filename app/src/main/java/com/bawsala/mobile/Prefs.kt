package com.bawsala.mobile

import android.content.Context
import android.os.Build

/** بيانات الربط بالكمبيوتر: العنوان والبورت ومفتاح الجهاز وإعداد الإشعارات. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("bawsala", Context.MODE_PRIVATE)

    var host: String
        get() = sp.getString("host", "") ?: ""
        set(v) = sp.edit().putString("host", v).apply()

    var altHost: String
        get() = sp.getString("alt_host", "") ?: ""
        set(v) = sp.edit().putString("alt_host", v).apply()

    var port: Int
        get() = sp.getInt("port", 8765)
        set(v) = sp.edit().putInt("port", v).apply()

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v).apply()

    var pcName: String
        get() = sp.getString("pc", "") ?: ""
        set(v) = sp.edit().putString("pc", v).apply()

    var notify: Boolean
        get() = sp.getBoolean("notify", true)
        set(v) = sp.edit().putBoolean("notify", v).apply()

    var lastSeq: Long
        get() = sp.getLong("seq", -1L)
        set(v) = sp.edit().putLong("seq", v).apply()

    var boot: String
        get() = sp.getString("boot", "") ?: ""
        set(v) = sp.edit().putString("boot", v).apply()

    val paired: Boolean
        get() = host.isNotEmpty() && token.isNotEmpty()

    val base: String
        get() = Net.base(host, port)

    val device: String
        get() {
            val m = Build.MANUFACTURER ?: ""
            val model = Build.MODEL ?: ""
            val name = if (model.startsWith(m, ignoreCase = true)) model else "$m $model"
            return name.trim().replaceFirstChar { it.uppercase() }.ifEmpty { "Android" }
        }

    fun clearPairing() {
        sp.edit().remove("token").putLong("seq", -1L).remove("boot").apply()
    }
}
