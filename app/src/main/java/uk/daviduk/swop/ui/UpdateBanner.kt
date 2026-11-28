package uk.daviduk.swop.ui

import android.app.Activity
import android.view.View
import android.widget.Button
import android.widget.TextView
import com.google.android.material.progressindicator.LinearProgressIndicator
import uk.daviduk.swop.BuildConfig
import uk.daviduk.swop.R
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.update.UpdateManager

/**
 * A card at the top of the main screen that appears only when an update was found (or
 * one is downloading). "Install" opens the confirm dialog; "Not now" hides it until a
 * newer update appears. Settings live on the Settings screen.
 */
class UpdateBanner(private val activity: Activity, root: View, private val onLog: (String) -> Unit) {

    private val prefs = Prefs(activity)
    private val card: View = root.findViewById(R.id.updateBanner)
    private val text: TextView = root.findViewById(R.id.updateBannerText)
    private val progress: LinearProgressIndicator = root.findViewById(R.id.updateBannerProgress)
    private val install: Button = root.findViewById(R.id.updateBannerInstall)
    private val later: Button = root.findViewById(R.id.updateBannerLater)

    private val listener = UpdateManager.Listener { show(it) }

    init {
        install.setOnClickListener {
            UpdateManager.available()?.let { UpdatePrompt.confirmAndInstall(activity, it, onLog) }
        }
        later.setOnClickListener {
            UpdateManager.available()?.let { prefs.dismissedUpdate = UpdateManager.key(it) }
            card.visibility = View.GONE
        }
    }

    fun onResume() {
        if (!BuildConfig.UPDATER) return
        UpdateManager.addListener(listener)
        UpdateManager.checkIfDue(activity)
    }

    fun onPause() = UpdateManager.removeListener(listener)

    private fun show(state: UpdateManager.State) {
        when (state) {
            is UpdateManager.State.Downloading -> {
                visible(true, buttons = false)
                text.text = activity.getString(R.string.update_downloading, state.percent)
                progress.isIndeterminate = false
                progress.setProgressCompat(state.percent, true)
                progress.visibility = View.VISIBLE
            }
            UpdateManager.State.Installing -> {
                visible(true, buttons = false)
                text.text = activity.getString(R.string.update_installing)
                progress.isIndeterminate = true
                progress.visibility = View.VISIBLE
            }
            is UpdateManager.State.Stopped -> {
                visible(true, buttons = false)
                text.text = state.message
                progress.visibility = View.GONE
            }
            else -> {
                val update = UpdateManager.available()
                if (update == null || prefs.dismissedUpdate == UpdateManager.key(update)) {
                    card.visibility = View.GONE
                } else {
                    visible(true, buttons = true)
                    text.text = activity.getString(R.string.update_banner, UpdatePrompt.describe(activity, update))
                    progress.visibility = View.GONE
                }
            }
        }
    }

    private fun visible(show: Boolean, buttons: Boolean) {
        card.visibility = if (show) View.VISIBLE else View.GONE
        install.visibility = if (buttons) View.VISIBLE else View.GONE
        later.visibility = if (buttons) View.VISIBLE else View.GONE
    }
}
