package uk.daviduk.swop.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import uk.daviduk.swop.R
import uk.daviduk.swop.core.ShizukuWatch

/**
 * Help for keeping Shizuku running: the guide dialog, Developer options (where
 * wireless debugging lives) and Shizuku's own app settings (for its battery setting).
 * Every screen is opened from a button tap with a public Settings intent.
 */
object ShizukuHelp {

    const val GUIDE_URL = "https://github.com/MCRDavid/SwOp/blob/main/docs/SHIZUKU.md"

    /**
     * Settings highlights the row whose key matches this extra, if it supports it.
     * "toggle_adb_wireless" is the wireless debugging row's key in AOSP Settings; One UI
     * may ignore it, in which case Developer options simply opens at the top.
     */
    private const val EXTRA_HIGHLIGHT = ":settings:fragment_args_key"
    private const val WIRELESS_DEBUGGING_KEY = "toggle_adb_wireless"

    fun showGuide(activity: Activity, onLog: (String) -> Unit) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.shizuku_help_title)
            .setMessage(R.string.shizuku_help_body)
            .setPositiveButton(R.string.shizuku_help_close, null)
            .setNeutralButton(R.string.shizuku_help_guide) { _, _ ->
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GUIDE_URL)))
                } catch (e: Exception) {
                    onLog("Could not open the guide: ${e.javaClass.simpleName}")
                }
            }
            .show()
        onLog("Showed the Shizuku guide")
    }

    fun openWirelessDebugging(activity: Activity, onLog: (String) -> Unit) {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(EXTRA_HIGHLIGHT, WIRELESS_DEBUGGING_KEY)
        try {
            activity.startActivity(intent)
            onLog("Opened Developer options")
        } catch (e: Exception) {
            Toast.makeText(activity, R.string.shizuku_dev_options_failed, Toast.LENGTH_LONG).show()
            onLog("Could not open Developer options: ${e.javaClass.simpleName}")
        }
    }

    fun openShizukuAppInfo(activity: Activity, onLog: (String) -> Unit) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", ShizukuWatch.SHIZUKU_PACKAGE, null))
        try {
            activity.startActivity(intent)
            onLog("Opened Shizuku's app settings")
        } catch (e: Exception) {
            Toast.makeText(activity, R.string.shizuku_app_info_failed, Toast.LENGTH_LONG).show()
            onLog("Could not open Shizuku's app settings: ${e.javaClass.simpleName}")
        }
    }
}
