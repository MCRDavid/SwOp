package uk.daviduk.swop.core

import android.content.Context
import android.os.Build
import android.telephony.SubscriptionInfo
import rikka.shizuku.Shizuku
import uk.daviduk.swop.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds a plain text report for a GitHub issue. Built only when the user asks, shown
 * to them before anything leaves the phone, and never sent automatically.
 *
 * Included: app version and build type, install source, device model, Android and
 * One UI build, Shizuku state, each active SIM's slot, subId, display and carrier
 * names, network codes, signal and selection mode, SwOp settings, recent hops, the
 * last crash and SwOp's own recent log lines (from [AppLog], not the logcat command).
 *
 * Never included: phone numbers, IMEI, IMSI, ICCID, serial numbers or accounts. SwOp
 * does not read them, and [Redact] runs over the whole report as a second line of
 * defence in case one turns up in an exception message.
 *
 * Calls ITelephony through Shizuku, so call it off the main thread.
 */
object Diagnostics {

    private const val LOG_LINES = 150

    fun build(context: Context): String {
        val app = context.applicationContext
        val out = StringBuilder()
        fun line(text: String) = out.append(text).append('\n')
        fun section(title: String) {
            out.append('\n')
            line("## $title")
        }
        fun safely(what: String, block: () -> Unit) = try {
            block()
        } catch (e: Throwable) {
            line("$what: error ${e.javaClass.simpleName}: ${e.message}")
        }

        line("SwOp diagnostics, ${time(System.currentTimeMillis())}")

        section("App")
        line("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${BuildConfig.BUILD_TYPE}")
        if (BuildConfig.BUILD_SHA.isNotEmpty()) line("Built from: ${BuildConfig.BUILD_SOURCE} at ${BuildConfig.BUILD_SHA.take(7)}")
        line("Update checks: ${uk.daviduk.swop.core.Prefs(context).updateMode}, channel ${uk.daviduk.swop.update.UpdateManager.channel(context)}")
        safely("Installed by") { line("Installed by: ${installer(app)}") }

        section("Device")
        line("Model: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        line("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), security patch ${Build.VERSION.SECURITY_PATCH}")
        line("Build: ${Build.DISPLAY}")
        line("Fingerprint: ${Build.FINGERPRINT}")
        oneUi()?.let { line("One UI: $it") }

        section("Shizuku")
        safely("Shizuku") {
            val state = ShizukuState.current()
            line("State: $state")
            if (state != ShizukuState.NOT_RUNNING) {
                line("Server version: ${Shizuku.getVersion()}")
                if (state == ShizukuState.READY) {
                    val uid = Shizuku.getUid()
                    line("Runs as: ${if (uid == 0) "root" else if (uid == 2000) "shell" else "uid $uid"}")
                }
            }
            ShizukuWatch.note(app, state)
            val battery = ShizukuWatch.shizukuBatteryUnrestricted(app)
            line("Shizuku battery unrestricted: ${battery ?: "unknown (not installed?)"}")
            val last = ShizukuWatch.lastRunningMillis(app)
            line("Last seen running: ${if (last > 0) time(last) else "never"}")
        }

        section("Shizuku starts and stops (oldest first)")
        safely("Shizuku history") {
            val events = ShizukuWatch.events(app)
            if (events.isEmpty()) line("None recorded.")
            events.forEach {
                val what = when (it.kind) {
                    ShizukuWatch.Kind.STARTED -> "seen running"
                    ShizukuWatch.Kind.STOPPED -> "stopped (seen as it happened)"
                    ShizukuWatch.Kind.FOUND_STOPPED -> "found stopped"
                }
                val before = if (it.lastRunningMillis > 0) ", last seen running ${time(it.lastRunningMillis)}" else ""
                line("${time(it.atMillis)} $what$before")
            }
        }

        section("SIMs")
        line("Phone permission: ${if (Sims.hasPermission(app)) "granted" else "not granted"}")
        safely("SIMs") {
            val sims = Sims.active(app)
            val chosen = Sims.chosen(app)?.subscriptionId
            line("Active SIMs: ${sims.size}")
            line("Default data subId: ${android.telephony.SubscriptionManager.getDefaultDataSubscriptionId()}")
            sims.forEach { sim(app, it, it.subscriptionId == chosen, ::line) }
        }

        section("Settings")
        safely("Settings") {
            val prefs = Prefs(app)
            line("Saved subId: ${prefs.subId}")
            line("Registration timeout: ${prefs.registrationTimeoutSeconds} s")
            line("Return to automatic: ${prefs.returnToAutomatic}")
            val q = uk.daviduk.swop.quality.QualityPrefs(app)
            // Whether a server is set, never the link itself (it may be a private address).
            line("Network tests: level ${q.level}, server ${if (q.serverUrl.isEmpty()) "not set" else "set"}, switch to best ${q.switchToBest}, used this month ${q.usage().bytes} bytes")
            OperatorStore(app).load().forEach {
                line("Operator: ${it.name} ${it.numeric} ${if (it.enabled) "ticked" else "unticked"}${if (it.builtIn) "" else ", custom"}")
            }
        }

        section("Recent swaps (oldest first)")
        safely("Hops") {
            val hops = HopLog.recent(app)
            if (hops.isEmpty()) line("None recorded.")
            hops.forEach {
                line(
                    "${time(it.startedAtMillis)} subId ${it.subId} " +
                        "${it.beforeName} (${it.beforeNumeric.ifEmpty { "none" }}) to " +
                        "${it.targetName.ifEmpty { "?" }} (${it.targetNumeric.ifEmpty { "?" }}), " +
                        "now ${it.afterName} (${it.afterNumeric.ifEmpty { "none" }}), ${it.durationMillis} ms, " +
                        "${it.failure ?: "OK"}, ${if (it.returnedToAutomatic) "automatic" else "not automatic"}. " +
                        it.message + (it.detail?.let { d -> " Detail: $d" } ?: "")
                )
            }
        }

        section("Last crash")
        val crash = CrashLog.last(app)
        if (crash == null) line("None recorded.") else {
            line("At ${time(crash.first)}")
            line(crash.second.trimEnd())
        }

        section("SwOp log (since SwOp was last opened)")
        safely("Log") { line(ownLog().ifBlank { "Empty." }) }

        return Redact.text(out.toString())
    }

    private fun sim(context: Context, sub: SubscriptionInfo, chosen: Boolean, line: (String) -> Unit) {
        val subId = sub.subscriptionId
        val tm = Sims.telephony(context, subId)
        line("- Slot ${Sims.slotLabel(sub)}, subId $subId${if (chosen) ", chosen" else ""}${if (sub.isEmbedded) ", eSIM" else ""}")
        line("  Name: ${sub.displayName}, carrier: ${sub.carrierName}")
        line("  Home network: ${tm.simOperatorName} (${tm.simOperator})")
        line("  Registered on: ${tm.networkOperatorName.ifEmpty { "none" }} (${tm.networkOperator.ifEmpty { "none" }}), roaming ${tm.isNetworkRoaming}")
        line("  Signal level: ${tm.signalStrength?.level ?: "unknown"} of 4")
        val mode = if (ShizukuState.current() == ShizukuState.READY) {
            try {
                when (PhoneService.selectionMode(subId)) {
                    1 -> "automatic"
                    2 -> "manual"
                    else -> "unknown"
                }
            } catch (e: Throwable) {
                "error ${e.javaClass.simpleName}: ${e.message}"
            }
        } else {
            "needs Shizuku"
        }
        line("  Selection mode: $mode")
    }

    private fun installer(context: Context): String {
        val info = context.packageManager.getInstallSourceInfo(context.packageName)
        return info.installingPackageName ?: "unknown (for example adb or a file manager)"
    }

    /**
     * Samsung's One UI version from the system property ro.build.version.oneui, for
     * example 80000 for One UI 8.0. The property name and format are Samsung's, not
     * documented by Google, so the raw value is shown too. Null on other phones.
     */
    private fun oneUi(): String? = try {
        val raw = Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, "ro.build.version.oneui") as String
        raw.toIntOrNull()?.takeIf { it > 0 }?.let { "${it / 10000}.${(it / 100) % 100} (raw $raw)" }
    } catch (e: Throwable) {
        null
    }

    /** SwOp's own log lines from this run, kept in memory by [AppLog]. No shell command is run. */
    private fun ownLog(): String = AppLog.recent().takeLast(LOG_LINES).joinToString("\n")

    private fun time(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.UK).format(Date(millis))
}
