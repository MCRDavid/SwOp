package uk.daviduk.swop.ui

import android.app.Activity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import uk.daviduk.swop.BuildConfig
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.update.Channels
import uk.daviduk.swop.update.CheckResult
import uk.daviduk.swop.update.UpdateManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Updates card on the Settings screen: when to check (never, Wi-Fi only, or Wi-Fi
 * and mobile data), where updates come from (test builds only), and Check now /
 * Install. Turning checks on asks for consent first, as F-Droid requires.
 */
class UpdateSettings(private val activity: Activity, root: View) {

    private val prefs = Prefs(activity)
    private val card: View = root.findViewById(R.id.updateCard)
    private val modeGroup: RadioGroup = root.findViewById(R.id.updateModeGroup)
    private val details: View = root.findViewById(R.id.updateDetails)
    private val channelLayout: TextInputLayout = root.findViewById(R.id.updateChannelLayout)
    private val channelPicker: MaterialAutoCompleteTextView = root.findViewById(R.id.updateChannel)
    private val thisBuild: TextView = root.findViewById(R.id.updateThisBuild)
    private val status: TextView = root.findViewById(R.id.updateStatus)
    private val progress: LinearProgressIndicator = root.findViewById(R.id.updateProgress)
    private val install: Button = root.findViewById(R.id.updateInstall)
    private val check: Button = root.findViewById(R.id.updateCheck)

    private var channelIds: List<String> = emptyList()
    private var settingMode = false
    private val listener = UpdateManager.Listener { show(it) }

    init {
        if (!BuildConfig.UPDATER) {
            card.visibility = View.GONE
        } else {
            thisBuild.text = describeThisBuild()
            checkMode(prefs.updateMode)
            modeGroup.setOnCheckedChangeListener { _, id -> if (!settingMode) onModeChosen(modeFor(id)) }
            channelLayout.visibility = if (UpdateManager.isRelease) View.GONE else View.VISIBLE
            channelPicker.setOnItemClickListener { _, _, position, _ -> onChannelChosen(position) }
            check.setOnClickListener { UpdateManager.check(activity) }
            install.setOnClickListener {
                UpdateManager.available()?.let { UpdatePrompt.confirmAndInstall(activity, it, ::log) }
            }
            refreshChannels()
            details.visibility = if (prefs.updateMode == Prefs.UPDATE_OFF) View.GONE else View.VISIBLE
        }
    }

    fun onResume() {
        if (BuildConfig.UPDATER) UpdateManager.addListener(listener)
    }

    fun onPause() = UpdateManager.removeListener(listener)

    private fun modeFor(id: Int) = when (id) {
        R.id.updateWifi -> Prefs.UPDATE_WIFI
        R.id.updateAny -> Prefs.UPDATE_ANY
        else -> Prefs.UPDATE_OFF
    }

    private fun checkMode(mode: String) {
        settingMode = true
        modeGroup.check(
            when (mode) {
                Prefs.UPDATE_WIFI -> R.id.updateWifi
                Prefs.UPDATE_ANY -> R.id.updateAny
                else -> R.id.updateOff
            },
        )
        settingMode = false
    }

    private fun onModeChosen(mode: String) {
        val was = prefs.updateMode
        if (mode == was) return
        if (was == Prefs.UPDATE_OFF && mode != Prefs.UPDATE_OFF) {
            // Opt-in: explain what turning this on means before anything is sent.
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.update_consent_title)
                .setMessage(R.string.update_consent_body)
                .setPositiveButton(R.string.update_consent_yes) { _, _ -> apply(mode, checkNow = true) }
                .setNegativeButton(R.string.update_consent_no) { _, _ -> checkMode(was) }
                .setOnCancelListener { checkMode(was) }
                .show()
        } else {
            apply(mode, checkNow = false)
        }
    }

    private fun apply(mode: String, checkNow: Boolean) {
        prefs.updateMode = mode
        log("Update checks: $mode")
        details.visibility = if (mode == Prefs.UPDATE_OFF) View.GONE else View.VISIBLE
        if (mode == Prefs.UPDATE_OFF) UpdateManager.reset()
        if (checkNow) UpdateManager.check(activity)
    }

    private fun refreshChannels() {
        if (UpdateManager.isRelease) return
        val current = UpdateManager.channel(activity)
        val prs = (UpdateManager.knownPrs + listOfNotNull(Channels.prNumber(current).takeIf { Channels.isPr(current) }))
            .distinct().sortedDescending()
        channelIds = listOf(Channels.MAIN) + prs.map { Channels.forPr(it) }
        channelPicker.setAdapter(ArrayAdapter(activity, R.layout.item_sim_dropdown, channelIds.map { label(it) }))
        channelPicker.setText(label(current), false)
    }

    private fun label(id: String): String = when {
        id == Channels.STABLE -> activity.getString(R.string.update_channel_stable)
        Channels.isPr(id) -> activity.getString(R.string.update_channel_pr, Channels.prNumber(id))
        else -> activity.getString(R.string.update_channel_main)
    }

    private fun onChannelChosen(position: Int) {
        val id = channelIds.getOrNull(position) ?: return
        if (id == UpdateManager.channel(activity)) return
        prefs.updateChannel = id
        log("Update channel: ${label(id)}")
        UpdateManager.check(activity)
    }

    private fun show(state: UpdateManager.State) {
        val busy = UpdateManager.busy
        check.isEnabled = !busy
        channelPicker.isEnabled = !busy
        install.visibility = if (!busy && UpdateManager.available() != null) View.VISIBLE else View.GONE
        progress.visibility = View.GONE
        status.text = when (state) {
            UpdateManager.State.Idle -> lastChecked()
            UpdateManager.State.Checking -> activity.getString(R.string.update_checking)
            is UpdateManager.State.Checked -> {
                refreshChannels()
                describe(state.result)
            }
            is UpdateManager.State.Downloading -> {
                progress.visibility = View.VISIBLE
                progress.isIndeterminate = false
                progress.setProgressCompat(state.percent, true)
                activity.getString(R.string.update_downloading, state.percent)
            }
            UpdateManager.State.Installing -> {
                progress.visibility = View.VISIBLE
                progress.isIndeterminate = true
                activity.getString(R.string.update_installing)
            }
            is UpdateManager.State.Stopped -> state.message
        }
    }

    private fun describe(result: CheckResult): String = when (result) {
        is CheckResult.UpToDate ->
            activity.getString(if (result.release == null) R.string.update_up_to_date_none else R.string.update_up_to_date)
        is CheckResult.Available -> activity.getString(R.string.update_found, UpdatePrompt.describe(activity, result))
        is CheckResult.ChannelGone -> activity.getString(R.string.update_channel_gone, Channels.prNumber(result.channel) ?: 0)
        is CheckResult.Failed -> activity.getString(R.string.update_failed, result.message)
    }

    private fun lastChecked(): String =
        if (prefs.lastUpdateCheck > 0) {
            activity.getString(
                R.string.update_last_checked,
                SimpleDateFormat("d MMM HH:mm", Locale.UK).format(Date(prefs.lastUpdateCheck)),
            )
        } else {
            ""
        }

    private fun describeThisBuild(): String {
        if (UpdateManager.isRelease) return activity.getString(R.string.update_this_build_release, BuildConfig.VERSION_NAME)
        val source = if (Channels.isPr(BuildConfig.BUILD_SOURCE)) {
            activity.getString(R.string.update_source_pr, Channels.prNumber(BuildConfig.BUILD_SOURCE))
        } else {
            BuildConfig.BUILD_SOURCE
        }
        return if (BuildConfig.BUILD_SHA.isEmpty()) {
            activity.getString(R.string.update_this_build_test_unknown, BuildConfig.VERSION_NAME, source)
        } else {
            activity.getString(R.string.update_this_build_test, BuildConfig.VERSION_NAME, source, BuildConfig.BUILD_SHA.take(7))
        }
    }

    private fun log(message: String) = AppLog.i("SwOpUpdate", message)
}
