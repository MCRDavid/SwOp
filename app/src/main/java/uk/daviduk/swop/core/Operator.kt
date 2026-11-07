package uk.daviduk.swop.core

/**
 * A mobile network the SIM can hop to.
 *
 * @property numeric MCC+MNC, 5 or 6 digits, for example "23410" for O2 UK.
 * @property name Label shown in the app and the tile.
 * @property enabled Ticked operators are included when the tile hops to the next network.
 * @property builtIn Built-in operators can be unticked and reordered but not deleted.
 */
data class Operator(
    val numeric: String,
    val name: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
)

/** Pure list logic, kept free of Android classes so it can be unit tested on the JVM. */
object Operators {

    /** UK defaults. Codes checked: EE 23430, O2 23410, Three 23420, Vodafone 23415. */
    val DEFAULTS = listOf(
        Operator("23430", "EE", enabled = true, builtIn = true),
        Operator("23410", "O2", enabled = true, builtIn = true),
        Operator("23420", "Three", enabled = true, builtIn = true),
        Operator("23415", "Vodafone", enabled = false, builtIn = true),
    )

    private val NUMERIC = Regex("^[0-9]{5,6}$")

    fun isValidNumeric(code: String): Boolean = NUMERIC.matches(code)

    /**
     * The operator to hop to from [currentNumeric]: the next ticked operator after the
     * current one in list order, wrapping round. If the current network is not in the
     * list (or unknown), the first ticked operator. Never returns the current network.
     * Returns null when no other ticked operator exists.
     */
    fun next(list: List<Operator>, currentNumeric: String?): Operator? {
        val ticked = list.filter { it.enabled }
        if (ticked.isEmpty()) return null
        val index = list.indexOfFirst { it.numeric == currentNumeric }
        if (index < 0) return ticked.first()
        for (step in 1 until list.size) {
            val candidate = list[(index + step) % list.size]
            if (candidate.enabled && candidate.numeric != currentNumeric) return candidate
        }
        return null
    }

    /** Adds a custom operator, or returns an error message in British English. */
    fun add(list: List<Operator>, numeric: String, name: String): Result<List<Operator>> {
        val code = numeric.trim()
        val label = name.trim()
        return when {
            !isValidNumeric(code) -> Result.failure(IllegalArgumentException("The network code must be 5 or 6 digits (MCC then MNC)."))
            label.isEmpty() -> Result.failure(IllegalArgumentException("Please give the network a name."))
            list.any { it.numeric == code } -> Result.failure(IllegalArgumentException("$code is already in the list."))
            else -> Result.success(list + Operator(code, label, enabled = true, builtIn = false))
        }
    }

    /** Removes a custom operator. Built-in operators are left in place. */
    fun remove(list: List<Operator>, numeric: String): List<Operator> =
        list.filterNot { it.numeric == numeric && !it.builtIn }

    fun setEnabled(list: List<Operator>, numeric: String, enabled: Boolean): List<Operator> =
        list.map { if (it.numeric == numeric) it.copy(enabled = enabled) else it }

    fun move(list: List<Operator>, from: Int, to: Int): List<Operator> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val out = list.toMutableList()
        out.add(to, out.removeAt(from))
        return out
    }

    /**
     * Repairs a stored list: drops invalid or duplicate codes and adds back any
     * built-in operator that is missing (for example after an app update adds one).
     */
    fun normalise(list: List<Operator>): List<Operator> {
        val seen = HashSet<String>()
        val kept = list.filter { isValidNumeric(it.numeric) && it.name.isNotBlank() && seen.add(it.numeric) }
        val missing = DEFAULTS.filter { d -> kept.none { it.numeric == d.numeric } }
        return kept.map { op -> if (DEFAULTS.any { it.numeric == op.numeric }) op.copy(builtIn = true) else op } + missing
    }

    /** Name for a network code, if it is in the list. */
    fun nameFor(list: List<Operator>, numeric: String?): String? =
        list.firstOrNull { it.numeric == numeric }?.name
}
