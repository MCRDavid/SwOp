package uk.daviduk.swop.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import uk.daviduk.swop.core.Sims

/** Intents into the phone's own network settings. */
object SettingsLinks {

    /**
     * Samsung's Mobile networks screen, confirmed to open on the test phone (One UI,
     * Android 17). Not present on other makes.
     */
    private val SAMSUNG_MOBILE_NETWORKS = ComponentName(
        "com.samsung.android.app.telephonyui",
        "com.samsung.android.app.telephonyui.netsettings.ui.NetSettingsActivity",
    )

    /**
     * Mobile networks for the chosen SIM: Samsung's screen if it is there and exported,
     * otherwise Android's network operator settings, otherwise wireless settings.
     */
    fun mobileNetworks(context: Context): Intent {
        val pm = context.packageManager
        val samsung = Intent().setComponent(SAMSUNG_MOBILE_NETWORKS)
        val samsungInfo = try {
            pm.getActivityInfo(SAMSUNG_MOBILE_NETWORKS, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        val candidates = buildList {
            if (samsungInfo?.exported == true) add(samsung)
            add(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).withSubId(context))
            add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
        val chosen = candidates.firstOrNull { it.resolveActivity(pm) != null } ?: candidates.last()
        return chosen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun pendingActivity(context: Context, intent: Intent): PendingIntent =
        PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun Intent.withSubId(context: Context): Intent {
        val sub = Sims.chosen(context) ?: return this
        return putExtra(Settings.EXTRA_SUB_ID, sub.subscriptionId)
    }
}
