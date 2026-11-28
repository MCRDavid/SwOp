package uk.daviduk.swop

import android.app.Application
import com.google.android.material.color.DynamicColors
import uk.daviduk.swop.widget.HopWidget
import org.lsposed.hiddenapibypass.HiddenApiBypass
import uk.daviduk.swop.core.CrashLog
import uk.daviduk.swop.core.ShizukuWatch

class SwOpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Keeps the last crash for the "Report a problem" diagnostics. Stays on the phone.
        CrashLog.install(this)
        // Material You: use the wallpaper colours on Android 12 and later.
        DynamicColors.applyToActivitiesIfAvailable(this)
        // ITelephony and OperatorInfo are hidden framework classes. Without this,
        // Android's hidden API policy can block the app from using them.
        HiddenApiBypass.addHiddenApiExemptions("L")
        // Keep the home screen widget in step with hops started anywhere in the app.
        HopWidget.install(this)
        // Note when Shizuku starts and stops, for the main screen and diagnostics.
        ShizukuWatch.install(this)
    }
}
