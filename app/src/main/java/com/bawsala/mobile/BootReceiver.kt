package com.bawsala.mobile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** بعد ما الموبايل يفتح: لو الإشعارات شغالة، الخدمة ترجع تشتغل لوحدها. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val p = Prefs(context)
            if (p.paired && p.notify) NotifyService.start(context)
        }
    }
}
