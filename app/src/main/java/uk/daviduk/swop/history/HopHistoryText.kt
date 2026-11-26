package uk.daviduk.swop.history

import uk.daviduk.swop.core.HopFailure
import uk.daviduk.swop.core.HopLog
import java.util.Locale

/**
 * Plain text for one hop history row. Kept free of Android classes so it can be
 * unit tested. Words come in through [Words] so the screen can use string resources.
 */
object HopHistoryText {

    data class Words(
        val noNetwork: String,
        val unknownTarget: String,
        val success: String,
        /** Failure label for each [HopFailure] name; unknown names fall back to [failedOther]. */
        val failures: Map<String, String>,
        val failedOther: String,
    )

    /** "O2 (23410)", "23410" if the name is blank, or the no network word. */
    fun network(name: String, numeric: String, words: Words): String {
        val n = name.trim()
        val code = numeric.trim()
        return when {
            n.isNotEmpty() && code.isNotEmpty() && n != code -> "$n ($code)"
            n.isNotEmpty() -> n
            code.isNotEmpty() -> code
            else -> words.noNetwork
        }
    }

    fun target(entry: HopLog.Entry, words: Words): String =
        if (entry.targetName.isBlank() && entry.targetNumeric.isBlank()) words.unknownTarget
        else network(entry.targetName, entry.targetNumeric, words)

    fun outcome(entry: HopLog.Entry, words: Words): String {
        val failure = entry.failure ?: return words.success
        return words.failures[failure] ?: words.failedOther
    }

    /** "4.2 s" with one decimal place, using a dot regardless of locale. */
    fun seconds(millis: Long): String = String.format(Locale.UK, "%.1f s", millis.coerceAtLeast(0) / 1000.0)

    /** Newest first, which is how the screen lists them. */
    fun newestFirst(entries: List<HopLog.Entry>): List<HopLog.Entry> =
        entries.sortedByDescending { it.startedAtMillis }

    /** Every failure name, so tests can check the screen has a label for each. */
    val failureNames: List<String> = HopFailure.entries.map { it.name }
}
