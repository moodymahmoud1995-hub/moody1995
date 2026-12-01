package com.bawsala.mobile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** بعد ما الموبايل يفتح: لو الإشعارات أو الصفقات لايف أو المربع شغالين، الخدمة ترجع تشتغل لوحدها. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            if (NotifyService.wanted(context)) NotifyService.start(context)
        }
    }
}
