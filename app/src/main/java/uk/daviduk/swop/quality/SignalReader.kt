package uk.daviduk.swop.quality

import android.telephony.CellInfo
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.TelephonyManager

/** Reads the SIM's signal from the modem. Uses no data. */
object SignalReader {

    fun read(tm: TelephonyManager): SignalReading? {
        val ss = tm.signalStrength ?: return null
        val cells = ss.cellSignalStrengths
        val nr = cells.filterIsInstance<CellSignalStrengthNr>().firstOrNull { valid(it.ssRsrp) }
        if (nr != null) {
            return SignalReading(ss.level, "5G", nr.ssRsrp, nr.ssRsrq.orNull(), nr.ssSinr.orNull())
        }
        val lte = cells.filterIsInstance<CellSignalStrengthLte>().firstOrNull { valid(it.rsrp) }
        if (lte != null) {
            return SignalReading(ss.level, "4G", lte.rsrp, lte.rsrq.orNull(), lte.rssnr.orNull())
        }
        val wcdma = cells.filterIsInstance<CellSignalStrengthWcdma>().firstOrNull { valid(it.dbm) }
        if (wcdma != null) return SignalReading(ss.level, "3G", wcdma.dbm)
        val gsm = cells.filterIsInstance<CellSignalStrengthGsm>().firstOrNull { valid(it.dbm) }
        if (gsm != null) return SignalReading(ss.level, "2G", gsm.dbm)
        return SignalReading(ss.level, "")
    }

    private fun valid(v: Int) = v != CellInfo.UNAVAILABLE

    private fun Int.orNull(): Int? = if (valid(this)) this else null
}
