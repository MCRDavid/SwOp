package uk.daviduk.swop.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import uk.daviduk.swop.R
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.update.CheckResult
import uk.daviduk.swop.update.UpdateManager

/** The confirm step before any update download. Shared by the main screen banner and Settings. */
object UpdatePrompt {

    /** One line saying what the update is. */
    fun describe(activity: Activity, update: CheckResult.Available): String =
        if (update.release.prerelease) {
            activity.getString(R.string.update_what_test, update.release.commit.take(7), formatIso(update.release.publishedAt))
        } else {
            activity.getString(R.string.update_what_stable, update.release.tag.removePrefix("v"))
        }

    fun confirmAndInstall(activity: Activity, update: CheckResult.Available, onLog: (String) -> Unit) {
        val size = UpdateManager.sizeText(update.asset.size)
        if (ShizukuState.current() != ShizukuState.READY) {
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.update_confirm_title)
                .setMessage(activity.getString(R.string.update_no_shizuku, describe(activity, update), size))
                .setPositiveButton(R.string.update_open_browser) { _, _ -> openInBrowser(activity, update, onLog) }
                .setNegativeButton(R.string.update_not_now, null)
                .show()
            return
        }
        val body = StringBuilder(activity.getString(R.string.update_confirm_body, describe(activity, update), size))
        if (!UpdateManager.onUnmeteredNetwork(activity)) {
            body.append("\n\n").append(activity.getString(R.string.update_confirm_mobile, size))
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.update_confirm_title)
            .setMessage(body)
            .setPositiveButton(R.string.update_confirm_yes) { _, _ ->
                onLog("Update confirmed: ${UpdateManager.key(update)}")
                if (!UpdateManager.install(activity, update)) {
                    // Shizuku stopped between the dialog opening and the tap.
                    openInBrowser(activity, update, onLog)
                }
            }
            .setNegativeButton(R.string.update_not_now, null)
            .show()
    }

    fun openInBrowser(activity: Activity, update: CheckResult.Available, onLog: (String) -> Unit) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.asset.url)))
            onLog("Opened the update download in the browser")
        } catch (e: Exception) {
            Toast.makeText(activity, activity.getString(R.string.update_browser_failed, update.asset.url), Toast.LENGTH_LONG).show()
        }
    }

    fun formatIso(iso: String): String = try {
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.UK)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.UK).format(parser.parse(iso)!!)
    } catch (e: Exception) {
        iso
    }
}
