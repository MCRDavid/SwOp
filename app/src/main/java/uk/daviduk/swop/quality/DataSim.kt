package uk.daviduk.swop.quality

import android.content.Context
import android.telephony.SubscriptionManager
import uk.daviduk.swop.core.Sims

/**
 * Which SIM carries mobile data. Android normally only brings up mobile data on the
 * default data SIM, so ping and speed can only be measured on that SIM. Nothing is
 * assumed about the provider: this works the same for any SIM.
 */
object DataSim {

    data class Status(
        /** Subscription ID of the default data SIM, or -1 if none. */
        val dataSubId: Int,
        /** True when the chosen SIM is the default data SIM. */
        val isDataSim: Boolean,
        /** Mobile data switched on for the chosen SIM. False if it cannot be read. */
        val dataOn: Boolean,
        /** Display name of the data SIM, for messages. */
        val dataSimName: String?,
    )

    fun status(context: Context, subId: Int): Status {
        val dataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
        val dataOn = try {
            Sims.telephony(context, subId).isDataEnabled
        } catch (e: SecurityException) {
            false
        }
        val name = Sims.active(context).firstOrNull { it.subscriptionId == dataSubId }?.displayName?.toString()
        return Status(dataSubId, dataSubId == subId && subId >= 0, dataOn, name)
    }
}
