package uk.daviduk.swop.core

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

    const val SHELL_PACKAGE = "com.android.shell"

    /** 0 unknown, 1 automatic, 2 manual (TelephonyManager.NETWORK_SELECTION_MODE_*). */
    fun selectionMode(subId: Int): Int = telephony().getNetworkSelectionMode(subId)
}
