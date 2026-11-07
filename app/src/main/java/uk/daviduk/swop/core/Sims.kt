package uk.daviduk.swop.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/**
 * Active SIMs and the chosen one.
 *
 * Always pass [SubscriptionInfo.getSubscriptionId] to ITelephony, never the slot index.
 * On the test phone (One UI, dual SIM) slot 2 is subId 10, so mixing them up would
 * target the wrong SIM or none.
 */
object Sims {

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    /** Active SIMs sorted by slot. Empty if the phone permission is missing. */
    fun active(context: Context): List<SubscriptionInfo> {
        if (!hasPermission(context)) return emptyList()
        return try {
            context.getSystemService(SubscriptionManager::class.java)
                .activeSubscriptionInfoList.orEmpty()
                .sortedBy { it.simSlotIndex }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** A SIM whose display or carrier name contains "Flexi", if any. */
    fun suggested(list: List<SubscriptionInfo>): SubscriptionInfo? =
        list.firstOrNull { "${it.displayName} ${it.carrierName}".contains("flexi", ignoreCase = true) }

    /** The saved choice if still active, otherwise the suggested SIM, otherwise the first. */
    fun chosen(context: Context): SubscriptionInfo? {
        val list = active(context)
        val saved = Prefs(context).subId
        return list.firstOrNull { it.subscriptionId == saved } ?: suggested(list) ?: list.firstOrNull()
    }

    fun telephony(context: Context, subId: Int): TelephonyManager =
        context.getSystemService(TelephonyManager::class.java).createForSubscriptionId(subId)

    /** 1-based slot number for display. */
    fun slotLabel(sub: SubscriptionInfo): Int = sub.simSlotIndex + 1

    fun describe(sub: SubscriptionInfo): String =
        "${sub.displayName} (slot ${slotLabel(sub)}, subId ${sub.subscriptionId}, carrier ${sub.carrierName})"
}
