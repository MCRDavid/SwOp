package uk.daviduk.swop

import android.app.Application
import uk.daviduk.swop.widget.HopWidget
import org.lsposed.hiddenapibypass.HiddenApiBypass
import uk.daviduk.swop.core.CrashLog

class SwOpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Keeps the last crash for the "Report a problem" diagnostics. Stays on the phone.
        CrashLog.install(this)
        // ITelephony and OperatorInfo are hidden framework classes. Without this,
        // Android's hidden API policy can block the app from using them.
        HiddenApiBypass.addHiddenApiExemptions("L")
        // Keep the home screen widget in step with hops started anywhere in the app.
        HopWidget.install(this)
    }
}
