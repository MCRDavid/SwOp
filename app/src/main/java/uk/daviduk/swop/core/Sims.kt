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
 * On the test phone (One UI, dual SIM) slot 2 was subId 10, so mixing them up would
 * target the wrong SIM or none. SubIds change when a SIM or eSIM is replaced.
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

    /**
     * The SIM to suggest: one whose display or carrier name contains "Flexi" (a known
     * multi-network SIM), otherwise the phone's mobile data SIM, so other providers
     * get a sensible default too. Null if neither is in [list].
     */
    fun suggested(list: List<SubscriptionInfo>): SubscriptionInfo? {
        list.firstOrNull { "${it.displayName} ${it.carrierName}".contains("flexi", ignoreCase = true) }
            ?.let { return it }
        val dataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
        return list.firstOrNull { it.subscriptionId == dataSubId }
    }

    /**
     * The saved choice if still active, otherwise the suggested SIM, otherwise the
     * first. A saved subId that is no longer active (for example after moving to a
     * new eSIM, which gets a new subId) is ignored, so the detected SIM is used.
     */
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
