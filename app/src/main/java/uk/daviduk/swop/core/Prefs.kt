package uk.daviduk.swop.core

import android.content.Context

/** User settings. One SharedPreferences file shared by the app, the tile and the engine. */
class Prefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Chosen subscription ID, or -1 to use the suggested SIM. */
    var subId: Int
        get() = prefs.getInt(KEY_SUB_ID, -1)
        set(value) = prefs.edit().putInt(KEY_SUB_ID, value).apply()

    /** How long to wait for registration on the target network. */
    var registrationTimeoutSeconds: Int
        get() = prefs.getInt(KEY_TIMEOUT, DEFAULT_TIMEOUT_SECONDS).coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS)
        set(value) = prefs.edit().putInt(KEY_TIMEOUT, value.coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS)).apply()

    /** Return to automatic selection after a successful hop. Always done after a failed one. */
    var returnToAutomatic: Boolean
        get() = prefs.getBoolean(KEY_RETURN_AUTO, true)
        set(value) = prefs.edit().putBoolean(KEY_RETURN_AUTO, value).apply()

    /** Opt-in: SwOp never contacts GitHub until the user turns this on (docs/UPDATES.md). */
    var updatesEnabled: Boolean
        get() = prefs.getBoolean(KEY_UPDATES_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_UPDATES_ENABLED, value).apply()

    /** Saved update channel ("stable", "main" or "pr-N"), or null for the build's default. */
    var updateChannel: String?
        get() = prefs.getString(KEY_UPDATE_CHANNEL, null)
        set(value) = prefs.edit().putString(KEY_UPDATE_CHANNEL, value).apply()

    /** When the last automatic or manual check finished (epoch milliseconds). */
    var lastUpdateCheck: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_UPDATE_LAST_CHECK, value).apply()

    companion object {
        const val FILE = "swop"
        // "sub_id" matches the key used by the Milestone 1 test screen, so the choice carries over.
        private const val KEY_SUB_ID = "sub_id"
        private const val KEY_TIMEOUT = "registration_timeout_s"
        private const val KEY_RETURN_AUTO = "return_to_automatic"
        private const val KEY_UPDATES_ENABLED = "updates_enabled"
        private const val KEY_UPDATE_CHANNEL = "update_channel"
        private const val KEY_UPDATE_LAST_CHECK = "update_last_check"
        const val DEFAULT_TIMEOUT_SECONDS = 30
        const val MIN_TIMEOUT_SECONDS = 5
        const val MAX_TIMEOUT_SECONDS = 120
    }
}
