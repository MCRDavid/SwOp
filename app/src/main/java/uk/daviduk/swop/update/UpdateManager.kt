package uk.daviduk.swop.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import uk.daviduk.swop.BuildConfig
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.core.ShizukuState
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Checks GitHub for a newer SwOp and installs one, shared by the main screen banner
 * and the Updates card in Settings.
 *
 * Rules (docs/UPDATES.md):
 * - Off until the user picks Wi-Fi only or Wi-Fi and mobile data. Automatic checks
 *   happen only when the main screen opens, at most every [STABLE_INTERVAL_MS]
 *   (stable) or [TEST_INTERVAL_MS] (test builds), and only on an allowed network.
 * - Nothing is downloaded or installed until the user confirms in a dialog that shows
 *   the size and warns about mobile data. Never silent.
 * - Installs go through Shizuku (as `adb install` would). If Shizuku is not running
 *   the APK link opens in the browser instead.
 */
object UpdateManager {

    sealed class State {
        object Idle : State()
        object Checking : State()
        data class Checked(val result: CheckResult) : State()
        data class Downloading(val percent: Int) : State()
        object Installing : State()
        /** A download or install that ended without SwOp being replaced. */
        data class Stopped(val message: String) : State()
    }

    fun interface Listener {
        fun onUpdateState(state: State)
    }

    private const val TAG = "SwOpUpdate"
    private const val STABLE_INTERVAL_MS = 12L * 60 * 60 * 1000
    private const val TEST_INTERVAL_MS = 15L * 60 * 1000

    val isRelease = BuildConfig.BUILD_TYPE == "release"
    val build = BuildInfo(BuildConfig.VERSION_NAME, BuildConfig.BUILD_SHA, isRelease)

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var state: State = State.Idle
        private set

    /** Pull request numbers that had test builds at the last check. */
    @Volatile
    var knownPrs: List<Int> = emptyList()
        private set

    fun addListener(listener: Listener) {
        listeners += listener
        listener.onUpdateState(state)
    }

    fun removeListener(listener: Listener) {
        listeners -= listener
    }

    private fun set(newState: State) {
        main.post {
            state = newState
            listeners.forEach { it.onUpdateState(newState) }
        }
    }

    val busy: Boolean
        get() = state is State.Checking || state is State.Downloading || state is State.Installing

    fun channel(context: Context): String =
        Channels.sanitise(Prefs(context).updateChannel, isRelease, BuildConfig.BUILD_SOURCE)

    /** The update found by the last check, if any. */
    fun available(): CheckResult.Available? = (state as? State.Checked)?.result as? CheckResult.Available

    /** A stable key for "Not now". */
    fun key(update: CheckResult.Available) = "${update.release.tag}@${update.release.commit}"

    /** True on Wi-Fi, Ethernet or any network Android does not treat as metered. */
    fun onUnmeteredNetwork(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun hasNetwork(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Automatic check from the main screen: only when switched on, due, and on an allowed network. */
    fun checkIfDue(context: Context) {
        if (!BuildConfig.UPDATER || busy) return
        val prefs = Prefs(context)
        val mode = prefs.updateMode
        if (mode == Prefs.UPDATE_OFF) return
        if (!hasNetwork(context)) return
        if (mode == Prefs.UPDATE_WIFI && !onUnmeteredNetwork(context)) return
        val interval = if (isRelease) STABLE_INTERVAL_MS else TEST_INTERVAL_MS
        if (System.currentTimeMillis() - prefs.lastUpdateCheck < interval) return
        check(context)
    }

    /**
     * Asks GitHub now. Used by "Check now" too, which the user taps on purpose, so it
     * runs on any network. One request of a few tens of kilobytes.
     */
    fun check(context: Context) {
        if (!BuildConfig.UPDATER || busy) return
        val app = context.applicationContext
        val chosen = channel(app)
        set(State.Checking)
        io.execute {
            val result = try {
                val releases = GitHubClient.releases()
                knownPrs = UpdateDecision.prChannels(releases)
                UpdateDecision.decide(releases, chosen, build)
            } catch (e: Exception) {
                AppLog.w(TAG, "Update check failed", e)
                CheckResult.Failed(e.message ?: e.javaClass.simpleName)
            }
            Prefs(app).lastUpdateCheck = System.currentTimeMillis()
            AppLog.i(TAG, "Update check on $chosen: ${result.javaClass.simpleName}")
            set(State.Checked(result))
        }
    }

    /** Clears the last result, for example after the channel changes. */
    fun reset() {
        if (!busy) set(State.Idle)
    }

    /**
     * Downloads and installs [update]. Call only after the user confirmed. Returns false
     * without doing anything when Shizuku is not ready (the caller offers the browser).
     */
    fun install(context: Context, update: CheckResult.Available): Boolean {
        if (busy) return true
        if (ShizukuState.current() != ShizukuState.READY) return false
        val app = context.applicationContext
        val file = File(app.cacheDir, "updates/swop-update.apk")
        set(State.Downloading(0))
        io.execute {
            try {
                GitHubClient.download(update.asset, file) { set(State.Downloading(it)) }
                val checked = ApkCheck.check(app, file)
                if (checked is ApkCheck.Result.Problem) {
                    file.delete()
                    set(State.Stopped(app.getString(R.string.update_problem, checked.message)))
                    return@execute
                }
                set(State.Installing)
                ShizukuInstaller.install(app, file, InstallResultReceiver.intentSender(app))
                AppLog.i(TAG, "Update ${key(update)} handed to the installer")
                // On success Android stops SwOp; on failure InstallResultReceiver reports it.
            } catch (e: Throwable) {
                AppLog.w(TAG, "Update install failed", e)
                file.delete()
                set(State.Stopped(app.getString(R.string.update_install_failed, e.message ?: e.javaClass.simpleName)))
            }
        }
        return true
    }

    /** Called by [InstallResultReceiver] when the installer refuses the update. */
    fun installFailed(message: String) = set(State.Stopped(message))

    /** Size in MB with one decimal, for the confirm dialog. */
    fun sizeText(bytes: Long): String = "%.1f MB".format(java.util.Locale.UK, bytes / 1_000_000.0)
}
