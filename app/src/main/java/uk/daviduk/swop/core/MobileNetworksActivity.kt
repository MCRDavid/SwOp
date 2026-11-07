package uk.daviduk.swop.core

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import uk.daviduk.swop.core.AppLog as Log
import android.widget.Toast
import uk.daviduk.swop.R

/**
 * Invisible step between a tile or widget tap and the phone's Mobile networks screen,
 * used when Shizuku is not running. It explains how to start Shizuku, then opens the
 * first screen that works:
 *
 * 1. Samsung's Mobile networks screen, if present and exported (confirmed to open on
 *    the maintainer's S23 Ultra, One UI, Android 17).
 * 2. Android's network operator settings for the chosen SIM.
 * 3. Android's wireless settings.
 *
 * Going through an activity means each launch can be tried and caught, which a
 * PendingIntent from a tile or widget cannot do. Open it with [intent].
 */
class MobileNetworksActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Toast.makeText(this, R.string.shizuku_off_opening_settings, Toast.LENGTH_LONG).show()

        val opened = candidates(this).any { candidate ->
            try {
                startActivity(candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: ActivityNotFoundException) {
                Log.i(TAG, "Not available: $candidate")
                false
            } catch (e: SecurityException) {
                Log.i(TAG, "Not allowed: $candidate", e)
                false
            }
        }
        if (!opened) Toast.makeText(this, R.string.mobile_networks_failed, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        private const val TAG = "SwOpSettings"

        private val SAMSUNG_MOBILE_NETWORKS = ComponentName(
            "com.samsung.android.app.telephonyui",
            "com.samsung.android.app.telephonyui.netsettings.ui.NetSettingsActivity",
        )

        /** Opens this activity. FLAG_ACTIVITY_NEW_TASK is already set. */
        fun intent(context: Context): Intent =
            Intent(context, MobileNetworksActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Screens to try, best first. Needs the manifest's queries block to see Samsung's. */
        fun candidates(context: Context): List<Intent> {
            val samsungExported = try {
                context.packageManager.getActivityInfo(SAMSUNG_MOBILE_NETWORKS, 0).exported
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
            val subId = Sims.chosen(context)?.subscriptionId
            return buildList {
                if (samsungExported) add(Intent().setComponent(SAMSUNG_MOBILE_NETWORKS))
                add(
                    Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
                        if (subId != null) putExtra(Settings.EXTRA_SUB_ID, subId)
                    },
                )
                add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            }
        }
    }
}
