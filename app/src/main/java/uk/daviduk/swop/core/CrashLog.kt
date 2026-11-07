package uk.daviduk.swop.core

import android.content.Context
import android.util.Log

/**
 * Keeps the stack trace of the last crash on the phone, so it can go into a
 * diagnostics report after the app restarts. Nothing is sent anywhere.
 */
object CrashLog {

    private const val FILE = "swop_crash"
    private const val KEY_TIME = "time"
    private const val KEY_TRACE = "trace"
    private const val MAX_CHARS = 6000

    /** Installs a handler that records the crash, then hands over to the system handler. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                    .putLong(KEY_TIME, System.currentTimeMillis())
                    .putString(KEY_TRACE, "Thread ${thread.name}: ${Log.getStackTraceString(error)}".take(MAX_CHARS))
                    .commit() // commit, not apply: the process is about to die.
            } catch (ignored: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Time and stack trace of the last crash, or null if none has been recorded. */
    fun last(context: Context): Pair<Long, String>? {
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val trace = prefs.getString(KEY_TRACE, null) ?: return null
        return prefs.getLong(KEY_TIME, 0L) to trace
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
