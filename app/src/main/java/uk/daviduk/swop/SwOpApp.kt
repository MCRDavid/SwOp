package uk.daviduk.swop

import android.app.Application
import uk.daviduk.swop.widget.HopWidget
import org.lsposed.hiddenapibypass.HiddenApiBypass

class SwOpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // ITelephony and OperatorInfo are hidden framework classes. Without this,
        // Android's hidden API policy can block the app from using them.
        HiddenApiBypass.addHiddenApiExemptions("L")
        // Keep the home screen widget in step with hops started anywhere in the app.
        HopWidget.install(this)
    }
}
