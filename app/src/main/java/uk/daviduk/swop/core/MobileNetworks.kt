package uk.daviduk.swop.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Picks the phone's Mobile networks screen, used by the tile and widget when Shizuku
 * is not running. Best first:
 *
 * 1. Samsung's Mobile networks screen, if present and exported (confirmed to open on
 *    the maintainer's S23 Ultra, One UI, Android 17).
 * 2. Android's network operator settings for the chosen SIM.
 * 3. Android's wireless settings.
 *
 * The choice is made up front by asking the package manager, so callers can open the
 * result directly. This replaced an invisible trampoline activity, which looked like
 * a malware pattern to Play Protect (see docs/PLAY_PROTECT.md). Needs the manifest's
 * queries block to see these screens.
 */
object MobileNetworks {

    private val SAMSUNG_MOBILE_NETWORKS = ComponentName(
        "com.samsung.android.app.telephonyui",
        "com.samsung.android.app.telephonyui.netsettings.ui.NetSettingsActivity",
    )

    /** The best screen to open, with FLAG_ACTIVITY_NEW_TASK set. */
    fun intent(context: Context): Intent = candidates(context)
        .firstOrNull { opens(context, it) }
        .let { it ?: Intent(Settings.ACTION_WIRELESS_SETTINGS) }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Screens to try, best first. */
    fun candidates(context: Context): List<Intent> {
        val subId = Sims.chosen(context)?.subscriptionId
        return listOf(
            Intent().setComponent(SAMSUNG_MOBILE_NETWORKS),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
                if (subId != null) putExtra(Settings.EXTRA_SUB_ID, subId)
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
    }

    /** True if [intent] resolves to an exported activity we may start. */
    private fun opens(context: Context, intent: Intent): Boolean {
        val info = context.packageManager
            .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?: return intent.component?.let { exportedComponent(context, it) } ?: false
        return info.exported && info.permission == null
    }

    private fun exportedComponent(context: Context, component: ComponentName): Boolean = try {
        val info = context.packageManager.getActivityInfo(component, 0)
        info.exported && info.permission == null
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}
