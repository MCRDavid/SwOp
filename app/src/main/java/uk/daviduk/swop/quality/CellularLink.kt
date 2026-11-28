package uk.daviduk.swop.quality

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TelephonyNetworkSpecifier
import uk.daviduk.swop.core.AppLog as Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A mobile data network on one SIM, so test traffic skips Wi-Fi and the other SIM.
 *
 * Uses ConnectivityManager.requestNetwork with TRANSPORT_CELLULAR and a
 * TelephonyNetworkSpecifier for the subscription (API 30). Sockets are then opened
 * through [network]. Close the link when done so Android can drop the request.
 *
 * Unverified on One UI: whether the request is met while Wi-Fi is connected (AOSP
 * keeps mobile data up for such requests when mobile data is on).
 */
class CellularLink private constructor(
    private val cm: ConnectivityManager,
    private val callback: ConnectivityManager.NetworkCallback,
    val network: Network,
) : AutoCloseable {

    /** The modem's downstream estimate in kbit/s, or null. Often a coarse value per radio type. */
    fun downstreamKbps(): Int? = try {
        cm.getNetworkCapabilities(network)?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }
    } catch (e: SecurityException) {
        null
    }

    override fun close() {
        try {
            cm.unregisterNetworkCallback(callback)
        } catch (e: IllegalArgumentException) {
            // Already released.
        }
    }

    companion object {
        private const val TAG = "SwOpLink"

        /**
         * True when Wi-Fi is the phone's main connection. Tests still go over mobile
         * data, because every probe socket is bound to the [CellularLink] network.
         */
        fun wifiIsMain(context: Context): Boolean = try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } catch (e: SecurityException) {
            false
        }

        /** Blocks for up to [timeoutMs]. Returns null when no mobile data network came up. */
        fun open(context: Context, subId: Int, timeoutMs: Long): CellularLink? {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(TelephonyNetworkSpecifier.Builder().setSubscriptionId(subId).build())
                .build()
            val latch = CountDownLatch(1)
            var found: Network? = null
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    found = network
                    latch.countDown()
                }

                override fun onUnavailable() {
                    latch.countDown()
                }
            }
            try {
                cm.requestNetwork(request, callback, timeoutMs.toInt())
            } catch (e: RuntimeException) {
                // SecurityException without CHANGE_NETWORK_STATE, or too many requests.
                Log.w(TAG, "requestNetwork refused", e)
                return null
            }
            latch.await(timeoutMs + 1_000, TimeUnit.MILLISECONDS)
            val network = found
            if (network == null) {
                Log.i(TAG, "No mobile data network for subId $subId within $timeoutMs ms")
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (e: IllegalArgumentException) {
                    // Released by the timeout.
                }
                return null
            }
            val caps = try { cm.getNetworkCapabilities(network) } catch (e: SecurityException) { null }
            Log.i(TAG, "Mobile data network $network for subId $subId, cellular ${caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)}, Wi-Fi is main ${wifiIsMain(context)}")
            return CellularLink(cm, callback, network)
        }
    }
}
