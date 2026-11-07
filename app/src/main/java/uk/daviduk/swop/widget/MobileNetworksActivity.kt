package uk.daviduk.swop.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import uk.daviduk.swop.R
import uk.daviduk.swop.core.Sims

/**
 * Invisible step between a widget tap and the phone's Mobile networks screen, used when
 * Shizuku is not running (feature 5). It explains how to start Shizuku, then tries:
 *
 * 1. Samsung's Mobile networks screen (confirmed to open on the maintainer's S23 Ultra).
 * 2. Android's network operator settings for the chosen SIM.
 * 3. Android's wireless settings.
 *
 * Going through an activity means each launch can be tried and caught, which a widget
 * PendingIntent cannot do. A copy of this logic may also exist for the tile; merge them
 * into the shared core if so.
 */
class MobileNetworksActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Toast.makeText(this, R.string.widget_start_shizuku, Toast.LENGTH_LONG).show()

        val subId = Sims.chosen(this)?.subscriptionId
        val candidates = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.samsung.android.app.telephonyui",
                    "com.samsung.android.app.telephonyui.netsettings.ui.NetSettingsActivity",
                ),
            ),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
                if (subId != null) putExtra(Settings.EXTRA_SUB_ID, subId)
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
        val opened = candidates.any { intent ->
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: ActivityNotFoundException) {
                Log.i(TAG, "Not available: $intent")
                false
            } catch (e: SecurityException) {
                Log.i(TAG, "Not allowed: $intent", e)
                false
            }
        }
        if (!opened) Toast.makeText(this, R.string.widget_no_settings, Toast.LENGTH_LONG).show()
        finish()
    }

    private companion object {
        const val TAG = "SwOpWidget"
    }
}
