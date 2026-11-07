package uk.daviduk.swop.core

/**
 * A network found by a scan or listed for a country, which the user can add to the
 * operator list. Pure data so the list logic can be unit tested on the JVM.
 *
 * @property numeric MCC+MNC, 5 or 6 digits.
 * @property name Label to save if the user adds it.
 * @property state For scan results: "CURRENT", "AVAILABLE", "FORBIDDEN" or "UNKNOWN".
 *   Null for country presets.
 */
data class FoundNetwork(
    val numeric: String,
    val name: String,
    val state: String? = null,
)

object Discovery {

    private val LEADING_CODE = Regex("^\\s*([0-9]{5,6})")

    /**
     * The 5 or 6 digit network code at the start of [raw], or null. Some modems add a
     * radio suffix to the code in scan results, for example "23410+" or "23410 7"
     * (seen in AOSP and Qualcomm code; not yet seen on the test phone).
     */
    fun cleanNumeric(raw: String?): String? = raw?.let { LEADING_CODE.find(it)?.groupValues?.get(1) }

    private fun stateRank(state: String?): Int = when (state) {
        "CURRENT" -> 0
        "AVAILABLE" -> 1
        "UNKNOWN", null -> 2
        else -> 3 // FORBIDDEN
    }

    /**
     * Tidies raw scan rows: drops rows without a valid code, merges rows for the same
     * code (a scan usually lists each network once per radio type) keeping the best
     * state and the first non-blank name, and sorts the current network first, then
     * available ones, then forbidden ones, then by name.
     *
     * @param rows (numeric, long name, short name, state) as the modem reported them.
     */
    fun cleanScan(rows: List<ScanRow>): List<FoundNetwork> {
        val merged = LinkedHashMap<String, FoundNetwork>()
        for (row in rows) {
            val code = cleanNumeric(row.numeric) ?: continue
            val name = listOf(row.longName, row.shortName).firstOrNull { !it.isNullOrBlank() }?.trim() ?: code
            val state = row.state?.uppercase()
            val existing = merged[code]
            merged[code] = when {
                existing == null -> FoundNetwork(code, name, state)
                else -> existing.copy(
                    name = if (existing.name == code) name else existing.name,
                    state = if (stateRank(state) < stateRank(existing.state)) state else existing.state,
                )
            }
        }
        return merged.values.sortedWith(compareBy<FoundNetwork>({ stateRank(it.state) }, { it.name.lowercase() }))
    }

    /**
     * Gives a name to networks the modem reported without one (it then shows the code,
     * for example "23431"), using [nameOf], such as the country data.
     */
    fun fillNames(list: List<FoundNetwork>, nameOf: (String) -> String?): List<FoundNetwork> =
        list.map { n -> if (n.name == n.numeric) nameOf(n.numeric)?.let { n.copy(name = it) } ?: n else n }

    /**
     * Adds the [picked] networks that are not already in [list] as ticked custom
     * operators, keeping the list order and adding new ones at the end.
     * Returns the new list and how many were added.
     */
    fun addAll(list: List<Operator>, picked: List<FoundNetwork>): Pair<List<Operator>, Int> {
        var out = list
        var added = 0
        for (n in picked) {
            Operators.add(out, n.numeric, n.name).onSuccess {
                out = it
                added++
            }
        }
        return out to added
    }
}

/** One row of a raw scan result, before cleaning. */
data class ScanRow(
    val numeric: String?,
    val longName: String?,
    val shortName: String?,
    val state: String?,
)
