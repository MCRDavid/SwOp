package uk.daviduk.swop.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import uk.daviduk.swop.BuildConfig
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.update.ApkCheck
import uk.daviduk.swop.update.BuildInfo
import uk.daviduk.swop.update.Channels
import uk.daviduk.swop.update.CheckResult
import uk.daviduk.swop.update.GitHubClient
import uk.daviduk.swop.update.InstallResultReceiver
import uk.daviduk.swop.update.Release
import uk.daviduk.swop.update.ReleaseAsset
import uk.daviduk.swop.update.ShizukuInstaller
import uk.daviduk.swop.update.UpdateDecision
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * The Updates card on the main screen. Off until the user opts in (F-Droid requires
 * update checks to be opt-in and off by default). When on, it checks GitHub releases
 * when the screen opens (rate limited) or on "Check now", and installs only on
 * "Install update": through Shizuku when it is ready, otherwise by opening the APK
 * link in the browser.
 */
class UpdateController(
    private val activity: Activity,
    root: View,
    private val onLog: (String) -> Unit,
) {
    private val prefs = Prefs(activity)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val isRelease = BuildConfig.BUILD_TYPE == "release"
    private val build = BuildInfo(BuildConfig.VERSION_NAME, BuildConfig.BUILD_SHA, isRelease)

    private val card: View = root.findViewById(R.id.updateCard)
    private val enabled: MaterialSwitch = root.findViewById(R.id.updateEnabled)
    private val details: View = root.findViewById(R.id.updateDetails)
    private val channelLayout: TextInputLayout = root.findViewById(R.id.updateChannelLayout)
    private val channelPicker: MaterialAutoCompleteTextView = root.findViewById(R.id.updateChannel)
    private val thisBuild: TextView = root.findViewById(R.id.updateThisBuild)
    private val status: TextView = root.findViewById(R.id.updateStatus)
    private val progress: LinearProgressIndicator = root.findViewById(R.id.updateProgress)
    private val install: Button = root.findViewById(R.id.updateInstall)
    private val check: Button = root.findViewById(R.id.updateCheck)

    private var busy = false
    private var available: Pair<Release, ReleaseAsset>? = null
    /** Channels shown in the picker, in order. */
    private var channelIds: List<String> = emptyList()
    private var knownPrs: List<Int> = emptyList()

    private val channel: String
        get() = Channels.sanitise(prefs.updateChannel, isRelease, BuildConfig.BUILD_SOURCE)

    init {
        if (!BuildConfig.UPDATER) {
            card.visibility = View.GONE
        } else {
            thisBuild.text = describeThisBuild()
            enabled.isChecked = prefs.updatesEnabled
            enabled.setOnCheckedChangeListener { _, on -> if (on) askConsent() else turnOff() }
            channelLayout.visibility = if (isRelease) View.GONE else View.VISIBLE
            channelPicker.setOnItemClickListener { _, _, position, _ -> onChannelChosen(position) }
            check.setOnClickListener { checkNow(manual = true) }
            install.setOnClickListener { installAvailable() }
            refreshChannels()
            showDetails()
        }
    }

    /** Called from the screen's onResume: checks if enabled and the last check is old enough. */
    fun onResume() {
        if (!BuildConfig.UPDATER || !prefs.updatesEnabled || busy) return
        val interval = if (isRelease) STABLE_INTERVAL_MS else TEST_INTERVAL_MS
        if (System.currentTimeMillis() - prefs.lastUpdateCheck >= interval) checkNow(manual = false)
    }

    fun onDestroy() = io.shutdownNow()

    private fun askConsent() {
        if (prefs.updatesEnabled) return
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.update_consent_title)
            .setMessage(R.string.update_consent_body)
            .setPositiveButton(R.string.update_consent_yes) { _, _ ->
                prefs.updatesEnabled = true
                onLog("Update checks turned on")
                showDetails()
                checkNow(manual = true)
            }
            .setNegativeButton(R.string.update_consent_no) { _, _ -> enabled.isChecked = false }
            .setOnCancelListener { enabled.isChecked = false }
            .show()
    }

    private fun turnOff() {
        if (!prefs.updatesEnabled) return
        prefs.updatesEnabled = false
        available = null
        onLog("Update checks turned off")
        showDetails()
    }

    private fun showDetails() {
        details.visibility = if (prefs.updatesEnabled) View.VISIBLE else View.GONE
        install.visibility = if (available != null && !busy) View.VISIBLE else View.GONE
        check.isEnabled = !busy
        if (status.text.isNullOrEmpty() && prefs.lastUpdateCheck > 0) {
            status.text = activity.getString(R.string.update_last_checked, formatTime(prefs.lastUpdateCheck))
        }
    }

    private fun refreshChannels() {
        if (isRelease) return
        val ids = ArrayList<String>()
        ids += Channels.MAIN
        val prs = (knownPrs + listOfNotNull(Channels.prNumber(channel).takeIf { Channels.isPr(channel) }))
            .distinct().sortedDescending()
        prs.forEach { ids += Channels.forPr(it) }
        channelIds = ids
        val labels = ids.map { label(it) }
        channelPicker.setAdapter(ArrayAdapter(activity, R.layout.item_sim_dropdown, labels))
        channelPicker.setText(label(channel), false)
    }

    private fun label(id: String): String = when {
        id == Channels.STABLE -> activity.getString(R.string.update_channel_stable)
        Channels.isPr(id) -> activity.getString(R.string.update_channel_pr, Channels.prNumber(id))
        else -> activity.getString(R.string.update_channel_main)
    }

    private fun onChannelChosen(position: Int) {
        val id = channelIds.getOrNull(position) ?: return
        if (id == channel) return
        prefs.updateChannel = id
        available = null
        onLog("Update channel: ${label(id)}")
        checkNow(manual = true)
    }

    private fun checkNow(manual: Boolean) {
        if (busy) return
        setBusy(true)
        status.text = activity.getString(R.string.update_checking)
        val chosen = channel
        io.execute {
            val (result, prs) = try {
                val releases = GitHubClient.releases()
                UpdateDecision.decide(releases, chosen, build) to UpdateDecision.prChannels(releases)
            } catch (e: Exception) {
                CheckResult.Failed(e.message ?: e.javaClass.simpleName) to null
            }
            main.post {
                if (activity.isDestroyed) return@post
                prefs.lastUpdateCheck = System.currentTimeMillis()
                if (prs != null) knownPrs = prs
                setBusy(false)
                show(result, manual)
                refreshChannels()
            }
        }
    }

    private fun show(result: CheckResult, manual: Boolean) {
        available = null
        status.text = when (result) {
            is CheckResult.UpToDate ->
                activity.getString(if (result.release == null) R.string.update_up_to_date_none else R.string.update_up_to_date)
            is CheckResult.Available -> {
                available = result.release to result.asset
                val published = formatIso(result.release.publishedAt)
                if (result.release.prerelease) {
                    activity.getString(R.string.update_available_test, label(channel), result.release.commit.take(7), published)
                } else {
                    activity.getString(R.string.update_available_stable, result.release.tag.removePrefix("v"), published)
                }
            }
            is CheckResult.ChannelGone -> activity.getString(R.string.update_channel_gone, Channels.prNumber(result.channel) ?: 0)
            is CheckResult.Failed -> activity.getString(R.string.update_failed, result.message)
        }
        if (manual || result is CheckResult.Available) onLog("Update check: ${status.text}")
        showDetails()
    }

    private fun installAvailable() {
        val (release, asset) = available ?: return
        if (ShizukuState.current() != ShizukuState.READY) {
            openInBrowser(asset, activity.getString(R.string.update_browser))
            return
        }
        setBusy(true)
        progress.isIndeterminate = false
        progress.progress = 0
        progress.visibility = View.VISIBLE
        status.text = activity.getString(R.string.update_downloading, 0)
        onLog("Downloading ${asset.name} (${release.tag})")
        val file = File(activity.cacheDir, "updates/swop-update.apk")
        io.execute {
            // Exactly one of these ends the attempt: a message to show, or a reason to
            // fall back to the browser. Both null means the installer has it.
            var message: String? = null
            var browserReason: String? = null
            try {
                GitHubClient.download(asset, file) { percent ->
                    main.post {
                        progress.setProgressCompat(percent, true)
                        status.text = activity.getString(R.string.update_downloading, percent)
                    }
                }
                val checked = ApkCheck.check(activity, file)
                if (checked is ApkCheck.Result.Problem) {
                    file.delete()
                    message = activity.getString(R.string.update_problem, checked.message)
                } else {
                    main.post {
                        progress.isIndeterminate = true
                        status.text = activity.getString(R.string.update_installing)
                    }
                    try {
                        ShizukuInstaller.install(activity, file, InstallResultReceiver.intentSender(activity))
                    } catch (e: Throwable) {
                        AppLog.w(TAG, "Shizuku install failed", e)
                        browserReason = e.message ?: e.javaClass.simpleName
                    }
                }
            } catch (e: Exception) {
                file.delete()
                message = activity.getString(R.string.update_failed, e.message ?: e.javaClass.simpleName)
            }
            main.post {
                if (activity.isDestroyed) return@post
                val shown = message
                val reason = browserReason
                when {
                    shown != null -> finish(shown)
                    reason != null -> {
                        finish(null)
                        openInBrowser(asset, activity.getString(R.string.update_shizuku_failed, reason))
                    }
                    else -> {
                        onLog("Update handed to the installer")
                        finish(null)
                        status.text = activity.getString(R.string.update_installing)
                    }
                }
            }
        }
    }

    /** Ends a download or install. [message] replaces the status line when given. */
    private fun finish(message: String?) {
        setBusy(false)
        progress.visibility = View.GONE
        if (message != null) {
            status.text = message
            onLog(message)
        }
        showDetails()
    }

    private fun openInBrowser(asset: ReleaseAsset, message: String) {
        status.text = message
        onLog(message)
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(asset.url)))
        } catch (e: Exception) {
            status.text = activity.getString(R.string.update_browser_failed, asset.url)
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        check.isEnabled = !value
        channelPicker.isEnabled = !value
        install.visibility = if (available != null && !value) View.VISIBLE else View.GONE
    }

    private fun describeThisBuild(): String {
        if (isRelease) return activity.getString(R.string.update_this_build_release, BuildConfig.VERSION_NAME)
        val source = when {
            Channels.isPr(BuildConfig.BUILD_SOURCE) -> "pull request #${Channels.prNumber(BuildConfig.BUILD_SOURCE)}"
            else -> BuildConfig.BUILD_SOURCE
        }
        return if (BuildConfig.BUILD_SHA.isEmpty()) {
            activity.getString(R.string.update_this_build_test_unknown, BuildConfig.VERSION_NAME, source)
        } else {
            activity.getString(R.string.update_this_build_test, BuildConfig.VERSION_NAME, source, BuildConfig.BUILD_SHA.take(7))
        }
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("d MMM HH:mm", Locale.UK).format(Date(millis))

    private fun formatIso(iso: String): String = try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.UK).apply { timeZone = TimeZone.getTimeZone("UTC") }
        formatTime(parser.parse(iso)!!.time)
    } catch (e: Exception) {
        iso
    }

    companion object {
        private const val TAG = "SwOpUpdate"
        /** Automatic checks: stable releases twice a day, test builds every 15 minutes. */
        private const val STABLE_INTERVAL_MS = 12L * 60 * 60 * 1000
        private const val TEST_INTERVAL_MS = 15L * 60 * 1000
    }
}
