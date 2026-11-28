package uk.daviduk.swop.quality

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Settings and the monthly data total (shown, not limited) for network tests. Separate file from [uk.daviduk.swop.core.Prefs]. */
class QualityPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var level: TestLevel
        get() = TestLevel.fromName(prefs.getString(KEY_LEVEL, null))
        set(value) = prefs.edit().putString(KEY_LEVEL, value.name).apply()

    /** The user's own test server link. Empty means none: SwOp ships with no default server. */
    var serverUrl: String
        get() = prefs.getString(KEY_SERVER, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SERVER, value.trim()).apply()

    /** How to weigh signal, ping and speed when picking the best network. */
    var rankMode: RankMode
        get() = RankMode.fromName(prefs.getString(KEY_RANK, null))
        set(value) = prefs.edit().putString(KEY_RANK, value.name).apply()

    /** After comparing, hop to the best network (true) or back to the starting one (false). */
    var switchToBest: Boolean
        get() = prefs.getBoolean(KEY_SWITCH_BEST, true)
        set(value) = prefs.edit().putBoolean(KEY_SWITCH_BEST, value).apply()

    fun usage(): DataUsage =
        DataUsage(prefs.getString(KEY_USAGE_MONTH, "").orEmpty(), prefs.getLong(KEY_USAGE_BYTES, 0)).forMonth(thisMonth())

    @Synchronized
    fun addUsage(bytes: Long) {
        if (bytes <= 0) return
        val u = usage().plus(thisMonth(), bytes)
        prefs.edit().putString(KEY_USAGE_MONTH, u.month).putLong(KEY_USAGE_BYTES, u.bytes).apply()
    }

    private fun thisMonth(): String = SimpleDateFormat("yyyy-MM", Locale.UK).format(Date())

    companion object {
        const val FILE = "swop_quality"
        private const val KEY_LEVEL = "level"
        private const val KEY_SERVER = "server_url"
        private const val KEY_SWITCH_BEST = "switch_to_best"
        private const val KEY_RANK = "rank_mode"
        private const val KEY_USAGE_MONTH = "usage_month"
        private const val KEY_USAGE_BYTES = "usage_bytes"
    }
}
