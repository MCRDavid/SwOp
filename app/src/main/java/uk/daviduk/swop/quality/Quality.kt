package uk.daviduk.swop.quality

import java.net.URI
import kotlin.math.log10
import kotlin.math.roundToLong

/**
 * Network quality model and maths. Pure Kotlin with no Android classes, so it can be
 * unit tested on the JVM. Thresholds are educated guesses for UK 4G and 5G, not
 * measured; tune them once there are real results from the phone.
 */

/** How much a test may measure, and so how much data it may use per network. */
enum class TestLevel(
    /** Number of TCP connects timed for latency, 0 for none. */
    val pings: Int,
    /** Download byte cap, 0 for no download. */
    val downloadCapBytes: Long,
    /** Download time cap. Whichever cap is hit first ends the transfer. */
    val downloadCapMillis: Long,
) {
    SIGNAL(pings = 0, downloadCapBytes = 0, downloadCapMillis = 0),
    PING(pings = 5, downloadCapBytes = 0, downloadCapMillis = 0),
    LIGHT(pings = 5, downloadCapBytes = 500_000, downloadCapMillis = 3_000),
    STANDARD(pings = 5, downloadCapBytes = 2_000_000, downloadCapMillis = 5_000);

    val usesData: Boolean get() = pings > 0 || downloadCapBytes > 0
    val needsServer: Boolean get() = usesData

    companion object {
        val DEFAULT = SIGNAL
        fun fromName(name: String?): TestLevel = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** A zero data reading of the SIM's signal. Null fields mean the phone did not report them. */
data class SignalReading(
    /** Android's 0 to 4 bars, or -1 if unknown. */
    val level: Int,
    /** "5G", "4G", "3G", "2G" or "" if unknown. */
    val radio: String,
    /** RSRP in dBm for 4G and 5G, RSCP or RSSI style dBm for 3G and 2G. */
    val dbm: Int? = null,
    val rsrqDb: Int? = null,
    val sinrDb: Int? = null,
    /** The modem's own downstream estimate from NetworkCapabilities. Often coarse. */
    val estimateDownKbps: Int? = null,
)

data class LatencyResult(val samplesMs: List<Long>, val failures: Int) {
    val medianMs: Long? get() = QualityMath.median(samplesMs)
}

data class SpeedResult(
    /** Body bytes actually read from the socket. */
    val bytes: Long,
    val millis: Long,
    val estimateMbps: Double,
    val timeToFirstByteMs: Long?,
    /** The download did not finish (timeout or error). Counts as 0 Mbit/s when ranking. */
    val failed: Boolean = false,
) {
    companion object {
        fun failed(millis: Long) = SpeedResult(0, millis, 0.0, null, failed = true)
    }
}

/** Result of testing one network. */
data class QualityResult(
    val numeric: String,
    val name: String,
    val signal: SignalReading? = null,
    val latency: LatencyResult? = null,
    val speed: SpeedResult? = null,
    /** Bytes counted or estimated for this network's probes. */
    val dataBytes: Long = 0,
    /** Plain English note, for example why only signal was measured. */
    val note: String? = null,
    /** True when SwOp could not get onto this network, so nothing was measured. */
    val hopFailed: Boolean = false,
    /** Wi-Fi was the phone's main connection, and the probes went over mobile data anyway. */
    val wifiBypassed: Boolean = false,
    val measuredAtMillis: Long = System.currentTimeMillis(),
)

enum class Rating { GOOD, FAIR, POOR, UNKNOWN }

object Assess {

    /** 4G and 5G RSRP, the most common figure. -95 and -110 dBm are common rule of thumb limits. */
    fun signal(s: SignalReading?): Rating {
        if (s == null) return Rating.UNKNOWN
        val dbm = s.dbm
        if (dbm != null && (s.radio == "4G" || s.radio == "5G")) {
            return when {
                dbm >= -95 -> Rating.GOOD
                dbm >= -110 -> Rating.FAIR
                else -> Rating.POOR
            }
        }
        return when (s.level) {
            3, 4 -> Rating.GOOD
            2 -> Rating.FAIR
            0, 1 -> Rating.POOR
            else -> Rating.UNKNOWN
        }
    }

    /** TCP connect time, which is about one round trip. */
    fun latency(l: LatencyResult?): Rating {
        val ms = l?.medianMs ?: return if (l != null && l.failures > 0) Rating.POOR else Rating.UNKNOWN
        return when {
            ms < 80 -> Rating.GOOD
            ms < 200 -> Rating.FAIR
            else -> Rating.POOR
        }
    }

    fun speed(s: SpeedResult?): Rating {
        if (s == null) return Rating.UNKNOWN
        if (s.failed) return Rating.POOR
        val mbps = s.estimateMbps
        return when {
            mbps >= 10.0 -> Rating.GOOD
            mbps >= 2.0 -> Rating.FAIR
            else -> Rating.POOR
        }
    }

    /** The worst rating that was measured, so one bad number is not hidden by good ones. */
    fun overall(r: QualityResult): Rating {
        if (r.hopFailed) return Rating.POOR
        val known = listOf(signal(r.signal), latency(r.latency), speed(r.speed)).filter { it != Rating.UNKNOWN }
        if (known.isEmpty()) return Rating.UNKNOWN
        return known.maxBy { it.ordinal }
    }

    /**
     * Score from 0 to 1 for ranking networks against each other. A weighted average
     * of whatever was measured: speed counts twice, latency and signal once each.
     * Returns null when nothing was measured.
     */
    fun score(r: QualityResult): Double? {
        if (r.hopFailed) return null
        var total = 0.0
        var weight = 0.0
        signalScore(r.signal)?.let { total += it; weight += 1.0 }
        r.latency?.let { l ->
            val ms = l.medianMs
            val s = if (ms == null) 0.0 else (1.0 - (ms - 30).toDouble() / 470.0).coerceIn(0.0, 1.0)
            // Connects that failed count against the network, not just the slow ones.
            val tries = l.samplesMs.size + l.failures
            val reliability = if (tries == 0) 1.0 else l.samplesMs.size.toDouble() / tries
            total += s * reliability; weight += 1.0
        }
        r.speed?.let { sp ->
            val s = if (sp.failed) 0.0 else (log10(sp.estimateMbps + 1.0) / log10(101.0)).coerceIn(0.0, 1.0)
            total += 2 * s; weight += 2.0
        }
        return if (weight == 0.0) null else total / weight
    }

    private fun signalScore(s: SignalReading?): Double? {
        if (s == null) return null
        val dbm = s.dbm
        if (dbm != null && (s.radio == "4G" || s.radio == "5G")) {
            return ((dbm + 125).toDouble() / 45.0).coerceIn(0.0, 1.0)
        }
        return if (s.level in 0..4) s.level / 4.0 else null
    }

    /** Why [pick] chose its network. */
    enum class Reason {
        /** Clearly the fastest download. */
        FASTEST,
        /** Downloads within [TIE_FRACTION] of each other; ping and signal decided. */
        SIMILAR_SPEED,
        /** No speed measured; lowest ping won. */
        LOWEST_PING,
        /** Only signal was measured. */
        STRONGEST_SIGNAL,
        /** Nothing else could be measured. */
        ONLY_ONE,
    }

    data class Pick(
        val best: QualityResult,
        val reason: Reason,
        /** The next best network, if any. */
        val runnerUp: QualityResult?,
        /** How much slower the runner-up was, in percent, for [Reason.FASTEST]. */
        val slowerPercent: Int = 0,
    )

    /** Downloads within 15% of the fastest count as a tie, since one 2 MB sample varies a lot. */
    const val TIE_FRACTION = 0.85

    /** 4G and 5G RSRP below this is likely to drop, so such a network only wins if nothing else works. */
    const val WEAK_SIGNAL_DBM = -115

    private fun mbps(r: QualityResult): Double? = r.speed?.let { if (it.failed) 0.0 else it.estimateMbps }

    private fun veryWeak(r: QualityResult): Boolean {
        val s = r.signal ?: return false
        val dbm = s.dbm ?: return false
        return (s.radio == "4G" || s.radio == "5G") && dbm < WEAK_SIGNAL_DBM
    }

    /**
     * Picks the best network, speed first:
     * 1. Leave out networks SwOp could not switch to, and those with very weak signal
     *    (unless that leaves none).
     * 2. If speed was measured, the fastest wins. Anything within [TIE_FRACTION] of it
     *    is a tie, broken by the blended [score] (ping and signal).
     * 3. Otherwise the lowest ping wins, with ties (within 15%) broken by [score].
     * 4. Otherwise the strongest signal wins.
     */
    fun pick(results: List<QualityResult>): Pick? {
        val usable = results.filter { !it.hopFailed && score(it) != null }
        if (usable.isEmpty()) return null
        val pool = usable.filterNot { veryWeak(it) }.ifEmpty { usable }
        if (pool.size == 1) return Pick(pool[0], Reason.ONLY_ONE, null)

        val withSpeed = pool.filter { mbps(it) != null }
        if (withSpeed.isNotEmpty()) {
            val ranked = withSpeed.sortedByDescending { mbps(it)!! }
            val top = mbps(ranked[0])!!
            val tied = ranked.filter { mbps(it)!! >= top * TIE_FRACTION }
            return if (tied.size > 1) {
                val ordered = tied.sortedByDescending { score(it) ?: 0.0 }
                Pick(ordered[0], Reason.SIMILAR_SPEED, ordered[1])
            } else {
                val second = ranked.getOrNull(1)
                val slower = second?.let { if (top <= 0.0) 0 else ((1.0 - mbps(it)!! / top) * 100).toInt() } ?: 0
                Pick(ranked[0], Reason.FASTEST, second, slower)
            }
        }
        val withPing = pool.filter { it.latency?.medianMs != null }
        if (withPing.isNotEmpty()) {
            val ranked = withPing.sortedBy { it.latency!!.medianMs!! }
            val low = ranked[0].latency!!.medianMs!!
            val tied = ranked.filter { it.latency!!.medianMs!! <= low / TIE_FRACTION }
            val ordered = if (tied.size > 1) tied.sortedByDescending { score(it) ?: 0.0 } else ranked
            return Pick(ordered[0], Reason.LOWEST_PING, ordered.getOrNull(1) ?: ranked.getOrNull(1))
        }
        val ranked = pool.sortedByDescending { score(it) ?: 0.0 }
        return Pick(ranked[0], Reason.STRONGEST_SIGNAL, ranked.getOrNull(1))
    }

    /** Best result by [pick], or null if none could be measured. */
    fun best(results: List<QualityResult>): QualityResult? = pick(results)?.best
}

object QualityMath {

    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
    }

    /**
     * Download speed in megabits per second from (milliseconds since the first byte,
     * total bytes so far) samples. A TCP connection starts slowly, so when there is
     * enough data the speed is worked out from the second half of the transfer only.
     */
    fun estimateMbps(samples: List<Pair<Long, Long>>): Double {
        if (samples.isEmpty()) return 0.0
        val (endMs, total) = samples.last()
        if (total <= 0) return 0.0
        val half = samples.firstOrNull { it.second >= total / 2 }
        if (half != null) {
            val ms = endMs - half.first
            val bytes = total - half.second
            if (ms >= MIN_HALF_MS && bytes >= MIN_HALF_BYTES) return bitsPerMs(bytes, ms)
        }
        return if (endMs <= 0) 0.0 else bitsPerMs(total, endMs)
    }

    private fun bitsPerMs(bytes: Long, ms: Long): Double = bytes * 8.0 / ms / 1000.0

    private const val MIN_HALF_MS = 100L
    private const val MIN_HALF_BYTES = 32_000L

    fun roundMbps(mbps: Double): String =
        if (mbps >= 10) mbps.roundToLong().toString() else String.format(java.util.Locale.UK, "%.1f", mbps)
}

/** Checks a user-entered test server link. */
object ServerUrl {

    sealed interface Parsed {
        data class Ok(val url: String, val host: String, val port: Int, val https: Boolean) : Parsed
        data class Bad(val reason: Reason) : Parsed
    }

    enum class Reason { EMPTY, NOT_A_LINK, NOT_HTTP }

    fun parse(text: String): Parsed {
        val t = text.trim()
        if (t.isEmpty()) return Parsed.Bad(Reason.EMPTY)
        val uri = try {
            URI(t)
        } catch (e: Exception) {
            return Parsed.Bad(Reason.NOT_A_LINK)
        }
        val scheme = uri.scheme?.lowercase() ?: return Parsed.Bad(Reason.NOT_A_LINK)
        if (scheme != "https" && scheme != "http") return Parsed.Bad(Reason.NOT_HTTP)
        val host = uri.host
        if (host.isNullOrEmpty()) return Parsed.Bad(Reason.NOT_A_LINK)
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        return Parsed.Ok(t, host, port, scheme == "https")
    }
}

/** Monthly data total for tests. The month key is "yyyy-MM". */
data class DataUsage(val month: String, val bytes: Long) {
    fun forMonth(now: String): DataUsage = if (now == month) this else DataUsage(now, 0)
    fun plus(now: String, more: Long): DataUsage = forMonth(now).let { it.copy(bytes = it.bytes + more) }
}
