package uk.daviduk.swop.history

import uk.daviduk.swop.core.HopFailure
import uk.daviduk.swop.core.HopLog
import java.util.Locale

/**
 * Plain text for the saved hops shown in the main screen's log card. Kept free of
 * Android classes so it can be unit tested. Words come in through [Words] so the
 * screen can use string resources.
 */
object HopHistoryText {

    data class Words(
        val noNetwork: String,
        val unknownTarget: String,
        val success: String,
        /** Failure label for each [HopFailure] name; unknown names fall back to [failedOther]. */
        val failures: Map<String, String>,
        val failedOther: String,
        /** "%1$s, slot %2$d" */
        val simFormat: String,
        val unknownSim: String,
        /** "From %1$s to %2$s." */
        val routeFormat: String,
        val backToAutomatic: String,
        val leftManual: String,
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

    /**
     * The SIM as it is now if still active ([current]: name and slot), otherwise the
     * name and slot saved with the hop, otherwise the unknown SIM word. Subscription
     * IDs can change, for example when an eSIM is downloaded again.
     */
    fun sim(entry: HopLog.Entry, current: Pair<String, Int>?, words: Words): String {
        val (name, slot) = current ?: (entry.simName to entry.simSlot)
        return if (name.isNotBlank() && slot > 0) String.format(Locale.UK, words.simFormat, name, slot) else words.unknownSim
    }

    /** "4.2 s" with one decimal place, using a dot regardless of locale. */
    fun seconds(millis: Long): String = String.format(Locale.UK, "%.1f s", millis.coerceAtLeast(0) / 1000.0)

    /**
     * Two lines per hop:
     * "25 Nov 21:51  O2 (23410): OK, 7.6 s"
     * "FlexiFone3, slot 2. From 3 UK (23420) to O2 - UK (23410). Back to automatic."
     * A failed hop adds its message, which says why.
     */
    fun line(entry: HopLog.Entry, time: String, currentSim: Pair<String, Int>?, words: Words): String {
        val first = "$time  ${target(entry, words)}: ${outcome(entry, words)}, ${seconds(entry.durationMillis)}"
        val route = String.format(
            Locale.UK,
            words.routeFormat,
            network(entry.beforeName, entry.beforeNumeric, words),
            network(entry.afterName, entry.afterNumeric, words),
        )
        val second = buildList {
            add("${sim(entry, currentSim, words)}.")
            add(route)
            add(if (entry.returnedToAutomatic) words.backToAutomatic else words.leftManual)
            if (entry.failure != null && entry.message.isNotBlank()) add(entry.message)
        }.joinToString(" ")
        return "$first\n$second"
    }

    /** Newest first, which is how the screen lists them. */
    fun newestFirst(entries: List<HopLog.Entry>): List<HopLog.Entry> =
        entries.sortedByDescending { it.startedAtMillis }

    /** Every failure name, so tests can check the screen has a label for each. */
    val failureNames: List<String> = HopFailure.entries.map { it.name }
}
