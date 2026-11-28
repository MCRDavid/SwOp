package uk.daviduk.swop.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import rikka.shizuku.Shizuku
import uk.daviduk.swop.core.AppLog as Log

/**
 * Keeps a short, on-phone record of when Shizuku was seen running and when it
 * stopped, so the main screen can say "last seen running at 14:32" and the
 * diagnostics report can show how often it drops out.
 *
 * SwOp cannot watch Shizuku all the time without a permanent background service,
 * which would cost battery. Instead it notes the state whenever SwOp's process is
 * alive and looks (main screen, tile, widget, diagnostics), plus Shizuku's own
 * "binder dead" callback while the process happens to be running. So a stop is
 * either seen as it happens ([Kind.STOPPED], exact time) or found later
 * ([Kind.FOUND_STOPPED], it stopped some time between the last sighting and then).
 */
object ShizukuWatch {

    enum class Kind { STARTED, STOPPED, FOUND_STOPPED }

    data class Event(
        val kind: Kind,
        val atMillis: Long,
        /** When Shizuku was last seen running before this event, or 0 if unknown. */
        val lastRunningMillis: Long,
    )

    const val MAX_EVENTS = 20
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    private const val TAG = "SwOpShizukuWatch"
    private const val FILE = "swop_shizuku_watch"
    private const val KEY_RUNNING = "running"
    private const val KEY_LAST_RUNNING = "last_running_at"
    private const val KEY_EVENTS = "events"

    /**
     * Shizuku hands its binder to a new process a moment after it starts. Until
     * then it looks stopped, so a "not running" seen this soon after the process
     * started is not trusted.
     */
    private const val COLD_START_GRACE_MS = 3_000L

    private val lock = Any()
    private var installed = false

    /** Call once from Application.onCreate. */
    fun install(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            if (installed) return
            installed = true
        }
        val main = Handler(Looper.getMainLooper())
        Shizuku.addBinderReceivedListenerSticky({ note(app, ShizukuState.current()) }, main)
        Shizuku.addBinderDeadListener({ stoppedNow(app) }, main)
    }

    /** Records what [state] says about Shizuku. Cheap; safe to call on every refresh. */
    fun note(context: Context, state: ShizukuState) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val prefs = prefs(context)
            val wasRunning = prefs.getBoolean(KEY_RUNNING, false)
            val last = prefs.getLong(KEY_LAST_RUNNING, 0L)
            if (state != ShizukuState.NOT_RUNNING) {
                val edit = prefs.edit().putBoolean(KEY_RUNNING, true).putLong(KEY_LAST_RUNNING, now)
                if (!wasRunning) {
                    edit.putString(KEY_EVENTS, encode(add(events(context), Event(Kind.STARTED, now, last))))
                    Log.i(TAG, "Shizuku seen running")
                }
                edit.apply()
            } else if (wasRunning && !inColdStart()) {
                prefs.edit()
                    .putBoolean(KEY_RUNNING, false)
                    .putString(KEY_EVENTS, encode(add(events(context), Event(Kind.FOUND_STOPPED, now, last))))
                    .apply()
                Log.i(TAG, "Shizuku found stopped, last seen running at $last")
            }
        }
    }

    private fun stoppedNow(context: Context) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val prefs = prefs(context)
            if (!prefs.getBoolean(KEY_RUNNING, false)) return
            val last = prefs.getLong(KEY_LAST_RUNNING, 0L)
            prefs.edit()
                .putBoolean(KEY_RUNNING, false)
                .putLong(KEY_LAST_RUNNING, now)
                .putString(KEY_EVENTS, encode(add(events(context), Event(Kind.STOPPED, now, last))))
                .apply()
        }
        Log.w(TAG, "Shizuku stopped while SwOp was running")
    }

    /** When Shizuku was last seen running, or 0 if never. */
    fun lastRunningMillis(context: Context): Long = prefs(context).getLong(KEY_LAST_RUNNING, 0L)

    /** Oldest first. */
    fun events(context: Context): List<Event> =
        decode(prefs(context).getString(KEY_EVENTS, null).orEmpty())

    /** How many stops were recorded in the last [windowMillis]. */
    fun stopsSince(context: Context, windowMillis: Long): Int {
        val from = System.currentTimeMillis() - windowMillis
        return events(context).count { it.kind != Kind.STARTED && it.atMillis >= from }
    }

    /**
     * Whether Shizuku is exempt from battery optimisation. One UI shows this as
     * "Unrestricted" under the app's Battery setting (assumed from AOSP behaviour,
     * not confirmed in Samsung's documentation). Null if Shizuku is not installed or
     * the check fails.
     */
    fun shizukuBatteryUnrestricted(context: Context): Boolean? = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(SHIZUKU_PACKAGE)
    } catch (e: Exception) {
        null
    }

    private fun inColdStart(): Boolean =
        SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() < COLD_START_GRACE_MS

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // Storage: one event per line, "KIND,atMillis,lastRunningMillis". Plain text keeps
    // it readable and unit testable without Android's JSON classes.

    internal fun add(list: List<Event>, event: Event): List<Event> = (list + event).takeLast(MAX_EVENTS)

    internal fun encode(list: List<Event>): String =
        list.joinToString("\n") { "${it.kind.name},${it.atMillis},${it.lastRunningMillis}" }

    internal fun decode(text: String): List<Event> = text.lineSequence().mapNotNull { line ->
        val parts = line.split(',')
        if (parts.size != 3) return@mapNotNull null
        val kind = Kind.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
        val at = parts[1].toLongOrNull() ?: return@mapNotNull null
        val last = parts[2].toLongOrNull() ?: return@mapNotNull null
        Event(kind, at, last)
    }.toList()
}
