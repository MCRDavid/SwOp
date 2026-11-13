package uk.daviduk.swop.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Opens the phone's Mobile networks screen, the manual workaround offered on the main
 * screen (most useful when Shizuku is not running). Best first:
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

    /**
     * Opens the best screen that works. A screen that looked fine to the package
     * manager can still refuse to start, so each one is tried in turn. Returns a short
     * name for the screen opened (for the log), or null if none could be opened.
     */
    fun open(context: Context): String? {
        val usable = candidates(context).filter { opens(context, it) }
        for (intent in usable + Intent(Settings.ACTION_SETTINGS)) {
            try {
                context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return intent.component?.shortClassName ?: intent.action
            } catch (e: Exception) {
                AppLog.w(TAG, "Could not open $intent", e)
            }
        }
        return null
    }

    private const val TAG = "SwOpMobileNetworks"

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
