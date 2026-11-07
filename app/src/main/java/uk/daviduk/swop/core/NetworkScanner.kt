package uk.daviduk.swop.core

import com.android.internal.telephony.CellNetworkScanResult

/** Result of a "Discover networks" scan. */
sealed class ScanOutcome {
    data class Found(val networks: List<FoundNetwork>, val millis: Long) : ScanOutcome()

    /** [reason] is a short British English message for the user; [detail] is for the log. */
    data class Failed(val reason: ScanFailure, val detail: String? = null) : ScanOutcome()
}

enum class ScanFailure {
    LOCATION_OFF,
    RADIO_NOT_AVAILABLE,
    RADIO_ERROR,
    REFUSED,
    NOT_SUPPORTED,
    ERROR,
}

/**
 * Runs the blocking network scan through Shizuku. Call off the main thread.
 *
 * Uses ITelephony.getCellNetworkScanResults, the same query Android's own "Choose
 * network" screen falls back to. Unverified on One UI: Samsung could block it, return
 * nothing, or briefly drop data on the scanned SIM while the modem searches.
 */
object NetworkScanner {

    fun scan(subId: Int): ScanOutcome {
        val started = System.currentTimeMillis()
        val result = try {
            PhoneService.scanNetworks(subId)
        } catch (e: SecurityException) {
            return ScanOutcome.Failed(ScanFailure.REFUSED, e.toString())
        } catch (e: NoSuchMethodError) {
            return ScanOutcome.Failed(ScanFailure.NOT_SUPPORTED, e.toString())
        } catch (e: AbstractMethodError) {
            return ScanOutcome.Failed(ScanFailure.NOT_SUPPORTED, e.toString())
        } catch (e: Throwable) {
            return ScanOutcome.Failed(ScanFailure.ERROR, e.toString())
        } ?: return ScanOutcome.Failed(ScanFailure.LOCATION_OFF, "getCellNetworkScanResults returned null")

        return when (result.status) {
            CellNetworkScanResult.STATUS_SUCCESS -> {
                val rows = result.operators.orEmpty().map {
                    ScanRow(it.operatorNumeric, it.operatorAlphaLong, it.operatorAlphaShort, it.state?.name)
                }
                ScanOutcome.Found(Discovery.cleanScan(rows), System.currentTimeMillis() - started)
            }
            CellNetworkScanResult.STATUS_RADIO_NOT_AVAILABLE ->
                ScanOutcome.Failed(ScanFailure.RADIO_NOT_AVAILABLE, "status ${result.status}")
            CellNetworkScanResult.STATUS_RADIO_GENERIC_FAILURE ->
                ScanOutcome.Failed(ScanFailure.RADIO_ERROR, "status ${result.status}")
            else -> ScanOutcome.Failed(ScanFailure.ERROR, "status ${result.status}")
        }
    }
}
