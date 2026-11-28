package uk.daviduk.swop.core

import android.app.IActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import uk.daviduk.swop.core.AppLog as Log

/**
 * Opens Android's own "Choose network" list (the one under Network operators) for
 * the chosen SIM. Used by a long press on the Quick Settings tile and by the main
 * screen menu.
 *
 * The screen is com.android.settings/.Settings$NetworkSelectActivity. It is guarded
 * by a permission that ordinary apps cannot hold (SATELLITE_COMMUNICATION in AOSP
 * main), so a normal startActivity gives a permission error on the test phone. The
 * shell user can open it, so SwOp asks the activity manager through Shizuku, the
 * same way `am start` does. The SIM goes in the int extra android.provider.extra.SUB_ID,
 * which AOSP's NetworkSelectSettings reads; on the test phone Settings crashed when
 * the screen was opened without it.
 *
 * Best first:
 * 1. Choose network through Shizuku (needs Shizuku ready and a SIM).
 * 2. [MobileNetworks.open]: Samsung's Mobile networks, then
 *    Settings.ACTION_NETWORK_OPERATOR_SETTINGS, then wireless settings.
 */
object NetworkPicker {

    private const val TAG = "SwOpNetworkPicker"

    val CHOOSE_NETWORK = ComponentName(
        "com.android.settings",
        "com.android.settings.Settings\$NetworkSelectActivity",
    )

    /** What [open] ended up doing. */
    sealed class Result {
        /** The Choose network list opened for the SIM. */
        object Picker : Result()

        /** A fallback screen opened. [screen] is a short name for the log; [why] says why the picker was skipped. */
        data class Fallback(val screen: String, val why: String) : Result()

        /** Nothing could be opened. */
        data class Failed(val why: String) : Result()
    }

    /**
     * Tries the picker, then the fallbacks. Call from a visible activity (or a context
     * allowed to start activities). The Shizuku call is one short binder transaction.
     */
    fun open(context: Context): Result {
        val why = tryPicker(context) ?: return Result.Picker
        Log.i(TAG, "Choose network not opened: $why. Trying Mobile networks.")
        logCandidates(context)
        val screen = MobileNetworks.open(context)
        return if (screen != null) Result.Fallback(screen, why) else Result.Failed(why)
    }

    /** Returns null when the picker opened, otherwise a short reason it did not. */
    private fun tryPicker(context: Context): String? {
        if (ShizukuState.current() != ShizukuState.READY) return "Shizuku is not ready"
        val sim = Sims.chosen(context) ?: return "no SIM chosen"
        val intent = Intent()
            .setComponent(CHOOSE_NETWORK)
            .putExtra(Settings.EXTRA_SUB_ID, sim.subscriptionId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            val code = startAsShell(intent)
            Log.i(TAG, "startActivityAsUser(Choose network, subId ${sim.subscriptionId}) returned $code")
            // ActivityManager.START_SUCCESS and the other "started" codes are 0 or more;
            // errors such as START_CLASS_NOT_FOUND and START_PERMISSION_DENIED are negative.
            if (code >= 0) null else "the activity manager returned $code"
        } catch (e: Throwable) {
            Log.w(TAG, "Could not open Choose network through Shizuku", e)
            "${e.javaClass.simpleName}: ${e.message}"
        }
    }

    /** Starts [intent] as the shell user, like `am start`. Returns the ActivityManager start code. */
    private fun startAsShell(intent: Intent): Int {
        val binder = SystemServiceHelper.getSystemService("activity")
            ?: error("The \"activity\" system service was not found")
        val am = IActivityManager.Stub.asInterface(ShizukuBinderWrapper(binder))
        // The calling package must belong to the calling uid, which is shell's.
        return am.startActivityAsUser(
            null, PhoneService.SHELL_PACKAGE, intent, null, null, null,
            0, 0, null, null, currentUserId(),
        )
    }

    /**
     * Logs screens other apps may open in Settings and Samsung's telephony app, so a
     * different route to the network list can be found from a problem report. The
     * phone test on 28 November 2026 showed Settings$NetworkSelectActivity is not
     * exported on One UI 9, so not even shell can open it. Only exported screens are
     * listed (others are out of reach): every one in Samsung's telephony app, and those
     * in Settings whose name suggests networks or SIMs. "(perm X)" marks a screen
     * guarded by permission X, which shell may or may not hold.
     */
    private fun logCandidates(context: Context) {
        for ((pkg, filter) in listOf(
            CHOOSE_NETWORK.packageName to SETTINGS_KEYWORDS,
            "com.samsung.android.app.telephonyui" to null,
        )) {
            try {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(
                    pkg, android.content.pm.PackageManager.GET_ACTIVITIES or android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS,
                )
                val all = info.activities.orEmpty()
                val shown = all.filter { a ->
                    a.exported && (filter == null || filter.any { a.name.contains(it, ignoreCase = true) })
                }.map { a ->
                    val short = a.name.removePrefix(pkg)
                    if (a.permission != null) "$short (perm ${a.permission.substringAfterLast('.')})" else short
                }
                Log.i(TAG, "$pkg: ${all.size} screens, ${all.count { it.exported }} exported, ${shown.size} listed")
                shown.chunked(6).forEach { Log.i(TAG, "$pkg: ${it.joinToString(", ")}") }
            } catch (e: Exception) {
                Log.i(TAG, "$pkg: cannot list screens (${e.javaClass.simpleName})")
            }
        }
    }

    private val SETTINGS_KEYWORDS = listOf("Network", "Operator", "Mobile", "Sim", "Plmn", "Carrier", "Telephony")

    /** Android user id of this process (UserHandle.myUserId is hidden). */
    private fun currentUserId(): Int = Process.myUid() / 100_000
}
