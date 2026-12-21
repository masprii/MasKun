package com.maskun.app

import android.app.Application
import android.os.Build
import android.webkit.WebView

class MasKunApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = Application.getProcessName()
            val match = Regex(":browser_profile_(\\d+)$").find(processName)
            if (match != null) {
                WebView.setDataDirectorySuffix("account_profile_${match.groupValues[1]}")
            }
        }
    }
}
