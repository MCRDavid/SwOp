package uk.daviduk.swop.core

import android.os.Build
import android.os.IBinder
import android.os.Messenger
import android.telephony.NetworkScanRequest
import com.android.internal.telephony.CellNetworkScanResult
import com.android.internal.telephony.ITelephony
import com.android.internal.telephony.OperatorInfo
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

/**
 * Calls the hidden ITelephony interface through Shizuku, so each call runs as the
 * shell user, which holds MODIFY_PHONE_STATE.
 *
 * All methods block on a binder call to the phone process and can take several
 * seconds, so call them off the main thread.
 */
object PhoneService {

    private fun telephony(): ITelephony {
        val binder = SystemServiceHelper.getSystemService("phone")
            ?: error("The \"phone\" system service was not found")
        return ITelephony.Stub.asInterface(ShizukuBinderWrapper(binder))
    }

    /**
     * Asks the modem to register on [numeric] (MCC+MNC, for example "23410").
     * persistSelection = false means the choice is not saved as the SIM's
     * permanent manual network.
     */
    fun selectManual(subId: Int, numeric: String, name: String): Boolean {
        // "available" maps to OperatorInfo.State.AVAILABLE. The phone process only
        // uses the numeric code when selecting, but the names show up in logs.
        val info = OperatorInfo(name, name, numeric, "available")
        return telephony().setNetworkSelectionModeManual(subId, info, false)
    }

    fun selectAutomatic(subId: Int) {
        telephony().setNetworkSelectionModeAutomatic(subId)
    }

    /**
     * Asks the modem for every network it can see on [subId]. Blocks until the scan
     * ends, which can take a minute or two. The phone process checks the location
     * permission of the calling package, so pass the package that owns the Shizuku
     * uid: "com.android.shell" holds ACCESS_FINE_LOCATION.
     *
     * Returns null when the phone refuses softly, which in AOSP means Location is
     * switched off. Throws SecurityException on a hard refusal.
     */
    fun scanNetworks(subId: Int): CellNetworkScanResult? =
        telephony().getCellNetworkScanResults(subId, SHELL_PACKAGE, null)

    /**
     * Starts an incremental scan. Results arrive on [messenger] as Messages:
     * what 1 or 4 = results (Bundle key "scanResult", CellInfo[]), 2 = error (arg1),
     * 3 = complete (TelephonyScanManager.CALLBACK_*). [token] lets the phone process
     * stop the scan if SwOp dies. Returns the scan id, or -1 when refused softly.
     * The signature changed in Android 13.
     */
    fun startLiveScan(subId: Int, request: NetworkScanRequest, messenger: Messenger, token: IBinder): Int =
        if (Build.VERSION.SDK_INT >= 33) {
            telephony().requestNetworkScan(subId, false, request, messenger, token, SHELL_PACKAGE, null)
        } else {
            telephony().requestNetworkScan(subId, request, messenger, token, SHELL_PACKAGE, null)
        }

    fun stopLiveScan(subId: Int, scanId: Int) = telephony().stopNetworkScan(subId, scanId)

    const val SHELL_PACKAGE = "com.android.shell"

    /** 0 unknown, 1 automatic, 2 manual (TelephonyManager.NETWORK_SELECTION_MODE_*). */
    fun selectionMode(subId: Int): Int = telephony().getNetworkSelectionMode(subId)
}
