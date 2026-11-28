package uk.daviduk.swop.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog

/**
 * Receives the result of a Shizuku install session. On success Android replaces SwOp
 * and restarts nothing, so this mostly reports failures. Not exported: only the
 * PendingIntent SwOp hands to the installer can reach it.
 */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Not expected for shell installs, but if Android asks, show its prompt.
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { context.startActivity(confirm) } catch (_: Exception) {}
                }
            }
            PackageInstaller.STATUS_SUCCESS -> AppLog.i(TAG, "Update installed")
            else -> {
                AppLog.w(TAG, "Update install failed: status $status ${message.orEmpty()}")
                UpdateManager.installFailed(context.getString(R.string.update_install_failed, message ?: status.toString()))
                Toast.makeText(
                    context,
                    context.getString(R.string.update_install_failed, message ?: status.toString()),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    companion object {
        private const val TAG = "SwOpUpdate"

        fun intentSender(context: Context): IntentSender {
            val intent = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
            // Mutable: the installer adds the status extras.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            return PendingIntent.getBroadcast(context, 0, intent, flags).intentSender
        }
    }
}
