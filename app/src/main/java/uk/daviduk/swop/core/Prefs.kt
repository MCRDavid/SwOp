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

    /**
     * When SwOp may check GitHub for updates: "off" (default, never contacts GitHub on
     * its own), "wifi" (only on unmetered networks) or "any" (Wi-Fi and mobile data).
     * Opt-in, as F-Droid requires (docs/UPDATES.md).
     */
    var updateMode: String
        get() = prefs.getString(KEY_UPDATE_MODE, UPDATE_OFF) ?: UPDATE_OFF
        set(value) = prefs.edit().putString(KEY_UPDATE_MODE, value).apply()

    /** The update the user said "Not now" to (tag plus commit), so the banner stays hidden for it. */
    var dismissedUpdate: String?
        get() = prefs.getString(KEY_UPDATE_DISMISSED, null)
        set(value) = prefs.edit().putString(KEY_UPDATE_DISMISSED, value).apply()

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
        private const val KEY_UPDATE_MODE = "update_mode"
        private const val KEY_UPDATE_DISMISSED = "update_dismissed"
        const val UPDATE_OFF = "off"
        const val UPDATE_WIFI = "wifi"
        const val UPDATE_ANY = "any"
        private const val KEY_UPDATE_CHANNEL = "update_channel"
        private const val KEY_UPDATE_LAST_CHECK = "update_last_check"
        const val DEFAULT_TIMEOUT_SECONDS = 30
        const val MIN_TIMEOUT_SECONDS = 5
        const val MAX_TIMEOUT_SECONDS = 120
    }
}
