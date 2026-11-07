package uk.daviduk.swop.core

import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.telephony.AccessNetworkConstants.AccessNetworkType
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityTdscdma
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.NetworkScanRequest
import android.telephony.RadioAccessSpecifier

/**
 * An incremental network scan through Shizuku (ITelephony.requestNetworkScan), the same
 * kind Android's own "Choose network" screen runs. Networks arrive every few seconds,
 * so the screen can show how many have been found so far.
 *
 * Unverified on One UI: if Samsung refuses it, or the modem reports an error before
 * finding anything, the caller falls back to the blocking [NetworkScanner.scan].
 * Unlike the blocking scan, this one cannot tell which networks are forbidden.
 *
 * Callbacks run on the main thread. [start] and [stop] make binder calls, so call
 * them off the main thread.
 */
class LiveNetworkScan(
    private val subId: Int,
    private val variant: Variant,
    private val listener: Listener,
) {

    /**
     * One set of scan settings. The test phone (One UI, Android 17) rejected the first
     * set, which matches AOSP Settings, as invalid (error 2) within 64 ms, so SwOp tries
     * a few others before falling back to the one step scan. Which one works, if any,
     * is not yet known.
     */
    data class Variant(val label: String, val radios: List<Int>, val maxSearchSeconds: Int)

    interface Listener {
        fun onUpdate(networks: List<FoundNetwork>)

        /** [error] is the modem's error code, or null when the scan completed normally. */
        fun onFinished(networks: List<FoundNetwork>, error: Int?)
    }

    private val rows = mutableListOf<ScanRow>()
    private val token = Binder()
    private var finished = false

    @Volatile
    var scanId = -1
        private set

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (finished) return
            when (msg.what) {
                CALLBACK_SCAN_RESULTS, CALLBACK_RESTRICTED_SCAN_RESULTS -> {
                    val bundle = msg.data ?: return
                    bundle.classLoader = CellInfo::class.java.classLoader
                    @Suppress("DEPRECATION")
                    val cells = bundle.getParcelableArray(SCAN_RESULT_KEY).orEmpty()
                    cells.filterIsInstance<CellInfo>().mapNotNullTo(rows) { rowOf(it) }
                    listener.onUpdate(current())
                }
                CALLBACK_SCAN_ERROR -> finish(msg.arg1)
                CALLBACK_SCAN_COMPLETE -> finish(null)
            }
        }
    }

    fun current(): List<FoundNetwork> = Discovery.cleanScan(rows)

    /** Returns true if the phone accepted the scan. Throws if the call itself fails. */
    fun start(): Boolean {
        val request = NetworkScanRequest(
            NetworkScanRequest.SCAN_TYPE_ONE_SHOT,
            variant.radios.map { RadioAccessSpecifier(it, null, null) }.toTypedArray(),
            5, // search periodicity: unused for a one shot scan, but must be 5 to 300
            variant.maxSearchSeconds,
            true, // incremental results
            3, // send results every 3 seconds
            null,
        )
        scanId = PhoneService.startLiveScan(subId, request, Messenger(handler), token)
        return scanId >= 0
    }

    /** Stops the scan if it is still running. Safe to call more than once. */
    fun stop() {
        val id = scanId
        if (id >= 0) runCatching { PhoneService.stopLiveScan(subId, id) }
    }

    /** Ends the scan from the main thread and reports what was found. */
    fun finishNow() = finish(null)

    private fun finish(error: Int?) {
        if (finished) return
        finished = true
        listener.onFinished(current(), error)
    }

    private fun rowOf(cell: CellInfo): ScanRow? {
        val id = cell.cellIdentity
        val (mcc, mnc) = when (id) {
            is CellIdentityGsm -> id.mccString to id.mncString
            is CellIdentityWcdma -> id.mccString to id.mncString
            is CellIdentityLte -> id.mccString to id.mncString
            is CellIdentityTdscdma -> id.mccString to id.mncString
            is CellIdentityNr -> id.mccString to id.mncString
            else -> null to null
        }
        if (mcc == null || mnc == null) return null
        return ScanRow(
            numeric = mcc + mnc,
            longName = id.operatorAlphaLong?.toString(),
            shortName = id.operatorAlphaShort?.toString(),
            state = if (cell.isRegistered) "CURRENT" else "AVAILABLE",
        )
    }

    companion object {
        /** The screen gives up and shows what it has after this long. */
        const val GIVE_UP_SECONDS = 180

        /** Tried in order until one is accepted. */
        val VARIANTS = listOf(
            // The test phone (One UI, Android 17) rejected every set with a 300 s limit and
            // accepted "4G only, 120 s" (30 s scan, first results within 5 s). 300 s is the
            // AOSP Settings value, kept last for other phones.
            Variant("2G, 3G and 4G, 120 s", listOf(AccessNetworkType.GERAN, AccessNetworkType.UTRAN, AccessNetworkType.EUTRAN), 120),
            Variant("4G only, 120 s", listOf(AccessNetworkType.EUTRAN), 120),
            Variant("4G and 5G, 120 s", listOf(AccessNetworkType.EUTRAN, AccessNetworkType.NGRAN), 120),
            Variant("2G, 3G and 4G, 300 s", listOf(AccessNetworkType.GERAN, AccessNetworkType.UTRAN, AccessNetworkType.EUTRAN), 300),
        )

        /** [VARIANTS] in the order to try, starting with the one that last worked. */
        fun ordered(lastWorked: String?): List<Variant> =
            VARIANTS.sortedBy { if (it.label == lastWorked) 0 else 1 }

        /** Modem errors that mean "try other settings" rather than "the scan broke". */
        fun isSettingsError(error: Int): Boolean = error == ERROR_INVALID_SCAN || error == ERROR_UNSUPPORTED

        private const val ERROR_INVALID_SCAN = 2
        private const val ERROR_UNSUPPORTED = 4

        // TelephonyScanManager constants (public values, hidden names).
        private const val SCAN_RESULT_KEY = "scanResult"
        private const val CALLBACK_SCAN_RESULTS = 1
        private const val CALLBACK_SCAN_ERROR = 2
        private const val CALLBACK_SCAN_COMPLETE = 3
        private const val CALLBACK_RESTRICTED_SCAN_RESULTS = 4
    }
}
