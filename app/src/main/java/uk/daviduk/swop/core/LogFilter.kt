package uk.daviduk.swop.core

/**
 * Picks the useful lines out of SwOp's own logcat for a diagnostics report. Pure
 * Kotlin so it can be unit tested.
 *
 * Kept: every line from a SwOp tag (SwOpHop, SwOpTile and so on), crashes
 * (AndroidRuntime), and other warnings and errors. Dropped: Android's routine
 * screen and keyboard messages at debug or info level, which made up most of the
 * first report from the test phone.
 *
 * Two warnings repeat on every Shizuku call on the test phone (Android 17) and are
 * counted instead of listed. Hops still worked with them, but what causes them is
 * not confirmed, so the count stays in the report.
 */
object LogFilter {

    /** logcat "-v time" format: "11-07 12:07:02.640 I/SwOpHop (17394): message". */
    private val LINE = Regex("""^\S+ \S+ ([VDIWEF])/([^(]+?)\s*\(\s*\d+\):""")

    private val ALWAYS_KEEP_TAGS = setOf("AndroidRuntime", "System.err", "DEBUG")

    private val BINDER_NOISE = listOf("is not a Binder object", "Native binder in markForBinder is null")
    private val OTHER_NOISE = listOf("Access denied finding property")

    fun filter(lines: List<String>, maxLines: Int): List<String> {
        var binderNoise = 0
        val kept = lines.filter { line ->
            if (line.startsWith("---------")) return@filter false
            if (BINDER_NOISE.any { it in line }) {
                binderNoise++
                return@filter false
            }
            if (OTHER_NOISE.any { it in line }) return@filter false
            val match = LINE.find(line) ?: return@filter false
            val (level, tag) = match.destructured
            tag.startsWith("SwOp") || tag in ALWAYS_KEEP_TAGS || level in setOf("W", "E", "F")
        }.takeLast(maxLines)
        return if (binderNoise > 0) {
            kept + "($binderNoise Shizuku binder warnings left out: \"is not a Binder object\" or \"markForBinder is null\")"
        } else {
            kept
        }
    }
}
