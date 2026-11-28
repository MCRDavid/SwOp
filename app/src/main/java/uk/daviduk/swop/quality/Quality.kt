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
    /** A second try was needed (the first failed or was slow to start). The better try is kept. */
    val retried: Boolean = false,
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

    /** Signal part of the score, 0 to 1: RSRP from -125 dBm (0) to -80 dBm (1), or bars. */
    fun signalScore(s: SignalReading?): Double? {
        if (s == null) return null
        val dbm = s.dbm
        if (dbm != null && (s.radio == "4G" || s.radio == "5G")) {
            return ((dbm + 125).toDouble() / 45.0).coerceIn(0.0, 1.0)
        }
        return if (s.level in 0..4) s.level / 4.0 else null
    }

    /** Ping part, 0 to 1: 30 ms or less is 1, 500 ms or more is 0. Failed connects count against it. */
    fun pingScore(l: LatencyResult?): Double? {
        if (l == null) return null
        val ms = l.medianMs ?: return 0.0
        val s = (1.0 - (ms - 30).toDouble() / 470.0).coerceIn(0.0, 1.0)
        val tries = l.samplesMs.size + l.failures
        val reliability = if (tries == 0) 1.0 else l.samplesMs.size.toDouble() / tries
        return s * reliability
    }

    /**
     * Speed part, 0 to 1: linear up to [FULL_SPEED_MBPS], so a 30% faster download
     * gets a visibly higher score. A failed download is 0.
     */
    fun speedScore(sp: SpeedResult?): Double? {
        if (sp == null) return null
        if (sp.failed) return 0.0
        return (sp.estimateMbps / FULL_SPEED_MBPS).coerceIn(0.0, 1.0)
    }

    /** Speeds at or above this score full marks. A guess for UK 4G and 5G; tune from real results. */
    const val FULL_SPEED_MBPS = 50.0

    /**
     * Final score from 0 to 1: a weighted average of the parts that were measured, with
     * weights from [mode]. Null when nothing was measured or the hop failed.
     */
    fun total(r: QualityResult, mode: RankMode): Double? {
        if (r.hopFailed) return null
        var sum = 0.0
        var weight = 0.0
        signalScore(r.signal)?.let { sum += it * mode.signal; weight += mode.signal }
        pingScore(r.latency)?.let { sum += it * mode.ping; weight += mode.ping }
        speedScore(r.speed)?.let { sum += it * mode.speed; weight += mode.speed }
        return if (weight == 0.0) null else sum / weight
    }

    data class Pick(
        val best: QualityResult,
        val bestScore: Double,
        val runnerUp: QualityResult?,
        val runnerUpScore: Double?,
    )

    /** The network with the highest [total] for [mode]. Ties keep list order. */
    fun pick(results: List<QualityResult>, mode: RankMode): Pick? {
        val ranked = results.mapNotNull { r -> total(r, mode)?.let { r to it } }.sortedByDescending { it.second }
        val first = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)
        return Pick(first.first, first.second, second?.first, second?.second)
    }

    fun best(results: List<QualityResult>, mode: RankMode = RankMode.DEFAULT): QualityResult? = pick(results, mode)?.best

    /** 0 to 100 for display. */
    fun percent(score: Double): Int = Math.round(score * 100).toInt()
}

/**
 * How to weigh the parts of the score when picking the best network. The user picks
 * one in Settings and sees each part's score on the main screen.
 */
enum class RankMode(val signal: Double, val ping: Double, val speed: Double) {
    SPEED_FIRST(signal = 1.0, ping = 1.0, speed = 4.0),
    BALANCED(signal = 1.0, ping = 1.0, speed = 1.0),
    SIGNAL_FIRST(signal = 4.0, ping = 1.0, speed = 1.0);

    companion object {
        val DEFAULT = SPEED_FIRST
        fun fromName(name: String?): RankMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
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
