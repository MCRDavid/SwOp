package uk.daviduk.swop.core

/**
 * Removes anything that looks like a phone number or a SIM or handset identifier
 * (IMEI, IMSI, ICCID) from text before it goes into a diagnostics report.
 *
 * Rule: any run of digits, spaces, hyphens and brackets (optionally starting with "+")
 * that holds 9 or more digits is replaced. Network codes (5 or 6 digits), subIds,
 * dates (8 digits), build numbers with dots, times and durations are kept. Dates
 * in reports must not be followed by a space and a number (use an ISO "T"), or the
 * date and hour together would count as 10 digits. Pure Kotlin so it can be unit tested.
 */
object Redact {

    const val REPLACEMENT = "[number removed]"

    private val CANDIDATE = Regex("""\+?\d[\d \t\-()]*\d""")
    private val EMAIL = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private const val MIN_DIGITS = 9

    fun text(input: String): String {
        val noEmails = EMAIL.replace(input, "[email removed]")
        return CANDIDATE.replace(noEmails) { match ->
            if (match.value.count { it.isDigit() } >= MIN_DIGITS) REPLACEMENT else match.value
        }
    }
}
