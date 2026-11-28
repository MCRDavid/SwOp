package uk.daviduk.swop.quality

import android.net.Network
import android.os.SystemClock
import uk.daviduk.swop.core.AppLog as Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Small network probes bound to one [Network]. All block, so call them off the main thread.
 */
object Probes {

    private const val TAG = "SwOpProbe"
    private const val CONNECT_TIMEOUT_MS = 3_000

    /**
     * Rough data cost of one TCP connect and close: SYN, SYN-ACK, ACK, FIN and their
     * acks are about 7 packets of 40 to 80 bytes each. An estimate, not counted.
     */
    const val CONNECT_COST_BYTES = 500L

    /** Rough cost of the TLS handshake and HTTP headers for one download. An estimate. */
    const val REQUEST_OVERHEAD_BYTES = 8_000L

    /**
     * Times [count] TCP connects to the server's host and port. A connect takes about
     * one round trip, so this works like a ping without needing raw ICMP, which
     * ordinary apps cannot send. DNS is looked up once first and not timed.
     */
    fun latency(network: Network, host: String, port: Int, count: Int, cancel: AtomicBoolean): LatencyResult {
        val address = try {
            network.getAllByName(host).first()
        } catch (e: IOException) {
            Log.w(TAG, "DNS lookup failed for $host", e)
            return LatencyResult(emptyList(), count)
        }
        val samples = mutableListOf<Long>()
        var failures = 0
        repeat(count) {
            if (cancel.get()) return LatencyResult(samples, failures)
            try {
                network.socketFactory.createSocket().use { socket ->
                    val t0 = SystemClock.elapsedRealtimeNanos()
                    socket.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
                    samples += (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000
                    // Shows which link the probe used: mobile data addresses differ from home Wi-Fi ones.
                    if (samples.size == 1) Log.i(TAG, "Probe socket ${socket.localAddress?.hostAddress} to ${address.hostAddress}")
                }
            } catch (e: IOException) {
                failures++
                Log.w(TAG, "Connect to $host:$port failed", e)
            }
        }
        Log.i(TAG, "Connect times to $host:$port: $samples ms, $failures failed")
        return LatencyResult(samples, failures)
    }

    class DownloadError(message: String) : Exception(message)

    /** Longest wait for the server to start sending, and for any later read. */
    const val FIRST_BYTE_TIMEOUT_MS = 10_000

    /** A first byte slower than this suggests a connection still settling after a hop, so the download is tried again. */
    const val SLOW_START_MS = 2_000L

    /**
     * Downloads from [url] until [capBytes] or [capMillis] is reached, whichever is
     * first, and works out the speed. Bytes are counted as they are read. Asks the
     * server for no more than the cap with a Range header, which most file servers
     * honour; those that do not are cut off by the cap anyway.
     */
    fun download(network: Network, url: String, capBytes: Long, capMillis: Long, cancel: AtomicBoolean): SpeedResult {
        val conn = network.openConnection(URL(url)) as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        // Waiting for the first byte gets its own allowance, so a slow start (common just
        // after a hop) does not eat into the measuring time.
        conn.readTimeout = FIRST_BYTE_TIMEOUT_MS
        conn.useCaches = false
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept-Encoding", "identity")
        conn.setRequestProperty("Cache-Control", "no-cache")
        conn.setRequestProperty("Range", "bytes=0-${capBytes - 1}")
        val samples = ArrayList<Pair<Long, Long>>()
        var total = 0L
        var ttfb: Long? = null
        val start = SystemClock.elapsedRealtime()
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw DownloadError("The server answered $code")
            conn.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var firstByteAt = 0L
                while (total < capBytes && !cancel.get()) {
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), capBytes - total).toInt())
                    if (n < 0) break
                    val now = SystemClock.elapsedRealtime()
                    if (ttfb == null) {
                        ttfb = now - start
                        firstByteAt = now
                    }
                    total += n
                    samples += (now - firstByteAt) to total
                    // The time cap runs from the first byte, so every network gets the same
                    // measuring window however long its connection took to open.
                    if (now - firstByteAt >= capMillis) break
                }
            }
        } finally {
            conn.disconnect()
        }
        val millis = SystemClock.elapsedRealtime() - start
        val mbps = QualityMath.estimateMbps(samples)
        Log.i(TAG, "Downloaded $total bytes in $millis ms, first byte after $ttfb ms, about $mbps Mbit/s")
        return SpeedResult(total, millis, mbps, ttfb)
    }
}
