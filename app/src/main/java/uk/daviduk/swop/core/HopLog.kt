package uk.daviduk.swop.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The most recent hops, kept on the phone only, for the diagnostics report and a
 * future hop history screen. Stored as JSON in its own SharedPreferences file.
 */
object HopLog {

    data class Entry(
        val startedAtMillis: Long,
        val subId: Int,
        val targetNumeric: String,
        val targetName: String,
        val beforeNumeric: String,
        val beforeName: String,
        val afterNumeric: String,
        val afterName: String,
        val durationMillis: Long,
        val returnedToAutomatic: Boolean,
        /** Null on success, otherwise a [HopFailure] name. */
        val failure: String?,
        val message: String,
        val detail: String?,
        /** SIM name and 1-based slot when the hop ran; blank and 0 for hops saved before these were kept. */
        val simName: String = "",
        val simSlot: Int = 0,
    )

    const val MAX_ENTRIES = 20
    private const val FILE = "swop_hop_log"
    private const val KEY = "entries"
    private val lock = Any()

    fun record(context: Context, result: HopResult) {
        // Keep the SIM's name with the hop: subscription IDs can change (an eSIM
        // re-download gives a new one), and then the old ID matches no SIM.
        val sim = try {
            Sims.active(context).firstOrNull { it.subscriptionId == result.subId }
        } catch (e: Exception) {
            null
        }
        val entry = Entry(
            startedAtMillis = result.startedAtMillis,
            subId = result.subId,
            targetNumeric = result.target?.numeric.orEmpty(),
            targetName = result.target?.name.orEmpty(),
            beforeNumeric = result.beforeNumeric,
            beforeName = result.beforeName,
            afterNumeric = result.afterNumeric,
            afterName = result.afterName,
            durationMillis = result.durationMillis,
            returnedToAutomatic = result.returnedToAutomatic,
            failure = result.failure?.name,
            message = result.message,
            detail = result.detail,
            simName = sim?.displayName?.toString().orEmpty(),
            simSlot = sim?.let { Sims.slotLabel(it) } ?: 0,
        )
        synchronized(lock) {
            val updated = (recent(context) + entry).takeLast(MAX_ENTRIES)
            prefs(context).edit().putString(KEY, toJson(updated)).apply()
        }
    }

    /** Oldest first. */
    fun recent(context: Context): List<Entry> = try {
        fromJson(prefs(context).getString(KEY, null) ?: "[]")
    } catch (e: Exception) {
        emptyList()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun toJson(list: List<Entry>): String {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("t", it.startedAtMillis)
                    .put("subId", it.subId)
                    .put("targetNumeric", it.targetNumeric)
                    .put("targetName", it.targetName)
                    .put("beforeNumeric", it.beforeNumeric)
                    .put("beforeName", it.beforeName)
                    .put("afterNumeric", it.afterNumeric)
                    .put("afterName", it.afterName)
                    .put("ms", it.durationMillis)
                    .put("auto", it.returnedToAutomatic)
                    .put("failure", it.failure ?: JSONObject.NULL)
                    .put("message", it.message)
                    .put("detail", it.detail ?: JSONObject.NULL)
                    .put("simName", it.simName)
                    .put("simSlot", it.simSlot)
            )
        }
        return array.toString()
    }

    private fun fromJson(json: String): List<Entry> {
        val array = JSONArray(json)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Entry(
                startedAtMillis = o.getLong("t"),
                subId = o.getInt("subId"),
                targetNumeric = o.optString("targetNumeric"),
                targetName = o.optString("targetName"),
                beforeNumeric = o.optString("beforeNumeric"),
                beforeName = o.optString("beforeName"),
                afterNumeric = o.optString("afterNumeric"),
                afterName = o.optString("afterName"),
                durationMillis = o.optLong("ms"),
                returnedToAutomatic = o.optBoolean("auto"),
                failure = if (o.isNull("failure")) null else o.optString("failure"),
                message = o.optString("message"),
                detail = if (o.isNull("detail")) null else o.optString("detail"),
                simName = o.optString("simName"),
                simSlot = o.optInt("simSlot"),
            )
        }
    }
}
