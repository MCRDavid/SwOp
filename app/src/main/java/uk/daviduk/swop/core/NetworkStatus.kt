package uk.daviduk.swop.core

import android.content.Context

/** Snapshot of the chosen SIM's network, shared by the main screen, the tile and the widget. */
data class NetworkStatus(
    val subId: Int,
    val simName: String,
    /** MCC+MNC, empty when not registered. */
    val numeric: String,
    /** Our name for the network if it is in the operator list, else what the phone reports. */
    val label: String,
    /** 0 to 4, or -1 if unknown. */
    val signalLevel: Int,
) {
    companion object {
        /** Null if there is no usable SIM (or the phone permission is missing). */
        fun current(context: Context): NetworkStatus? {
            val sub = Sims.chosen(context) ?: return null
            val tm = Sims.telephony(context, sub.subscriptionId)
            val numeric = tm.networkOperator.orEmpty()
            val label = Operators.nameFor(OperatorStore(context).load(), numeric)
                ?: tm.networkOperatorName.orEmpty().ifEmpty { "No network" }
            return NetworkStatus(
                subId = sub.subscriptionId,
                simName = sub.displayName?.toString().orEmpty(),
                numeric = numeric,
                label = label,
                signalLevel = tm.signalStrength?.level ?: -1,
            )
        }
    }
}
