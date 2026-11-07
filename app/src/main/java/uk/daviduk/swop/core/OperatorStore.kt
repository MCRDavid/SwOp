package uk.daviduk.swop.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Saves the operator list (order, ticks, custom codes) in SharedPreferences as JSON. */
class OperatorStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)

    fun load(): List<Operator> {
        val json = prefs.getString(KEY, null) ?: return Operators.DEFAULTS
        return try {
            val array = JSONArray(json)
            val list = (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Operator(
                    numeric = o.getString("numeric"),
                    name = o.getString("name"),
                    enabled = o.optBoolean("enabled", true),
                    builtIn = o.optBoolean("builtIn", false),
                )
            }
            Operators.normalise(list)
        } catch (e: Exception) {
            Operators.DEFAULTS
        }
    }

    fun save(list: List<Operator>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("numeric", it.numeric)
                    .put("name", it.name)
                    .put("enabled", it.enabled)
                    .put("builtIn", it.builtIn)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun update(change: (List<Operator>) -> List<Operator>): List<Operator> {
        val updated = change(load())
        save(updated)
        return updated
    }

    private companion object {
        const val KEY = "operators"
    }
}
