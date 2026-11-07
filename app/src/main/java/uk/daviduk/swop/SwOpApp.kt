package uk.daviduk.swop

import android.app.Application
import org.lsposed.hiddenapibypass.HiddenApiBypass

class SwOpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // ITelephony and OperatorInfo are hidden framework classes. Without this,
        // Android's hidden API policy can block the app from using them.
        HiddenApiBypass.addHiddenApiExemptions("L")
    }
}
