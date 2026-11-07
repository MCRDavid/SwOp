package uk.daviduk.swop.core

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Drop-in for android.util.Log in SwOp's own code: writes to logcat as before and
 * also keeps the last [MAX_LINES] lines in memory for the diagnostics report.
 *
 * This replaces running the logcat command, because starting shell commands from
 * an app is a likely trigger for Play Protect warnings. The buffer lives only in
 * this process, so it is lost when the app is closed. Use it with
 * `import uk.daviduk.swop.core.AppLog as Log`.
 */
object AppLog {

    const val MAX_LINES = 200
    private val lines = ArrayDeque<String>(MAX_LINES)

    fun v(tag: String, message: String, error: Throwable? = null): Int = log('V', tag, message, error) { android.util.Log.v(tag, message, error) }
    fun d(tag: String, message: String, error: Throwable? = null): Int = log('D', tag, message, error) { android.util.Log.d(tag, message, error) }
    fun i(tag: String, message: String, error: Throwable? = null): Int = log('I', tag, message, error) { android.util.Log.i(tag, message, error) }
    fun w(tag: String, message: String, error: Throwable? = null): Int = log('W', tag, message, error) { android.util.Log.w(tag, message, error) }
    fun e(tag: String, message: String, error: Throwable? = null): Int = log('E', tag, message, error) { android.util.Log.e(tag, message, error) }

    /** Oldest first. */
    fun recent(): List<String> = synchronized(lines) { lines.toList() }

    private inline fun log(level: Char, tag: String, message: String, error: Throwable?, write: () -> Int): Int {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.UK).format(Date())
        val line = buildString {
            append(time).append(' ').append(level).append('/').append(tag).append(": ").append(message)
            if (error != null) append(" (").append(error.javaClass.name).append(": ").append(error.message).append(')')
        }
        synchronized(lines) {
            if (lines.size == MAX_LINES) lines.removeFirst()
            lines.addLast(line)
        }
        return try {
            write()
        } catch (e: RuntimeException) {
            // android.util.Log is a stub in JVM unit tests.
            0
        }
    }
}
