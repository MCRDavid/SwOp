package uk.daviduk.swop

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.HopState
import uk.daviduk.swop.core.Operator
import uk.daviduk.swop.core.Operators
import uk.daviduk.swop.core.PhoneService
import uk.daviduk.swop.core.Sims
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Milestone 1 test screen. Deliberately plain: its only job is to show whether
 * the Shizuku network selection calls work on a given phone, and to produce a
 * log that can be copied into a test report.
 */
class MainActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("swop", MODE_PRIVATE) }

    private lateinit var shizukuStatus: TextView
    private lateinit var grantShizuku: Button
    private lateinit var grantPhone: Button
    private lateinit var simPicker: Spinner
    private lateinit var networkStatus: TextView
    private lateinit var hopButtons: List<Button>
    private lateinit var backAuto: Button
    private lateinit var logView: TextView

    private var sims: List<SubscriptionInfo> = emptyList()
    private var busy = false

    private val binderReceived = Shizuku.OnBinderReceivedListener { main.post { refreshAll() } }
    private val binderDead = Shizuku.OnBinderDeadListener { main.post { refreshAll() } }
    private val permissionResult =
        Shizuku.OnRequestPermissionResultListener { _, result ->
            main.post {
                log(if (result == PackageManager.PERMISSION_GRANTED) "Shizuku permission granted" else "Shizuku permission denied")
                refreshAll()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        shizukuStatus = findViewById(R.id.shizukuStatus)
        grantShizuku = findViewById(R.id.grantShizuku)
        grantPhone = findViewById(R.id.grantPhone)
        simPicker = findViewById(R.id.simPicker)
        networkStatus = findViewById(R.id.networkStatus)
        backAuto = findViewById(R.id.backAuto)
        logView = findViewById(R.id.log)

        grantShizuku.setOnClickListener { Shizuku.requestPermission(REQUEST_SHIZUKU) }
        grantPhone.setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQUEST_PHONE)
        }
        findViewById<Button>(R.id.refresh).setOnClickListener { refreshAll() }
        hopButtons = TEST_OPERATORS.map { (id, numeric) ->
            findViewById<Button>(id).apply {
                setOnClickListener { hop(Operators.DEFAULTS.first { it.numeric == numeric }) }
            }
        } + findViewById<Button>(R.id.hopNext).apply { setOnClickListener { hop(null) } }
        backAuto.setOnClickListener { backToAutomatic() }
        findViewById<Button>(R.id.copyLog).setOnClickListener { copyLog() }
        findViewById<Button>(R.id.reportProblem).setOnClickListener { ReportProblem.show(this) }

        simPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val sub = sims.getOrNull(position) ?: return
                if (prefs.getInt(PREF_SUB_ID, -1) != sub.subscriptionId) {
                    prefs.edit().putInt(PREF_SUB_ID, sub.subscriptionId).apply()
                    log("Chose SIM: ${describe(sub)}")
                }
                refreshNetwork()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        log("SwOp ${BuildConfig.VERSION_NAME} on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")

        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        HopEngine.addListener(hopListener)
        busy = HopEngine.isRunning
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionResult)
        HopEngine.removeListener(hopListener)
        io.shutdown()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PHONE) refreshAll()
    }

    // Status

    private fun shizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    private fun shizukuGranted(): Boolean =
        shizukuRunning() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    private fun phoneGranted(): Boolean =
        checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private fun refreshAll() {
        refreshShizuku()
        refreshSims()
        refreshNetwork()
        updateButtons()
    }

    private fun refreshShizuku() {
        val running = shizukuRunning()
        grantShizuku.visibility = if (running && !shizukuGranted()) View.VISIBLE else View.GONE
        shizukuStatus.text = when {
            !running -> "Not running. Open the Shizuku app and start it with wireless debugging, then come back here."
            Shizuku.isPreV11() -> "This Shizuku version is too old. Please update Shizuku."
            !shizukuGranted() -> "Running, but SwOp does not have permission yet."
            else -> {
                val uid = Shizuku.getUid()
                val who = when (uid) {
                    0 -> "root"
                    2000 -> "shell (ADB)"
                    else -> "uid $uid"
                }
                "Running as $who, permission granted."
            }
        }
    }

    private fun refreshSims() {
        grantPhone.visibility = if (phoneGranted()) View.GONE else View.VISIBLE
        if (!phoneGranted()) {
            sims = emptyList()
            simPicker.adapter = null
            return
        }
        val sm = getSystemService(SubscriptionManager::class.java)
        val list = try {
            sm.activeSubscriptionInfoList.orEmpty().sortedBy { it.simSlotIndex }
        } catch (e: SecurityException) {
            log("Could not list SIMs: $e")
            emptyList()
        }
        val changed = list.map { it.subscriptionId } != sims.map { it.subscriptionId }
        sims = list
        if (!changed && simPicker.adapter != null) return

        simPicker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, list.map { describe(it) })
        if (list.isEmpty()) return

        // Use the saved choice if it is still active, otherwise suggest a SIM whose
        // name contains "Flexi", otherwise the first SIM.
        val saved = prefs.getInt(PREF_SUB_ID, -1)
        val index = list.indexOfFirst { it.subscriptionId == saved }.takeIf { it >= 0 }
            ?: list.indexOfFirst { name(it).contains("flexi", ignoreCase = true) }.takeIf { it >= 0 }
            ?: 0
        simPicker.setSelection(index)
        list.forEach { log("Found SIM: ${describe(it)}") }
    }

    private fun refreshNetwork() {
        val sub = selectedSim()
        if (sub == null) {
            networkStatus.text = if (phoneGranted()) "No active SIM found." else "Allow SwOp to see your SIMs first."
            return
        }
        val tm = telephonyFor(sub)
        val signal = tm.signalStrength?.level?.let { "$it of 4" } ?: "unknown"
        val base = "Network: ${tm.networkOperatorName.ifEmpty { "none" }} (${tm.networkOperator.ifEmpty { "no code" }})\nSignal: $signal"
        networkStatus.text = "$base\nSelection mode: checking..."

        if (!shizukuGranted()) {
            networkStatus.text = "$base\nSelection mode: needs Shizuku"
            return
        }
        io.execute {
            val mode = try {
                when (PhoneService.selectionMode(sub.subscriptionId)) {
                    1 -> "automatic"
                    2 -> "manual"
                    else -> "unknown"
                }
            } catch (e: Throwable) {
                "error, see log"
                    .also { main.post { log("getNetworkSelectionMode failed: $e") } }
            }
            main.post { networkStatus.text = "$base\nSelection mode: $mode" }
        }
    }

    private fun updateButtons() {
        val ready = shizukuGranted() && selectedSim() != null && !busy
        hopButtons.forEach { it.isEnabled = ready }
        backAuto.isEnabled = ready
    }

    // Actions (all hops go through the shared HopEngine, as the tile and widget will)

    private val hopListener = HopEngine.Listener { state ->
        when (state) {
            is HopState.Running -> log("Hopping to ${state.target.name} (${state.target.numeric}) on subId ${state.subId}...")
            is HopState.Done -> {
                val r = state.result
                log(
                    buildString {
                        append(if (r.success) "Hop succeeded" else "Hop failed (${r.failure})")
                        append(": ${r.message} ")
                        append("Before ${r.beforeName} (${r.beforeNumeric.ifEmpty { "none" }}), ")
                        append("after ${r.afterName} (${r.afterNumeric.ifEmpty { "none" }}), ")
                        append("${r.durationMillis} ms, ")
                        append(if (r.returnedToAutomatic) "back to automatic." else "left in manual mode.")
                        r.detail?.let { append(" Detail: $it") }
                    }
                )
                setBusy(false)
                refreshNetwork()
            }
            HopState.Idle -> Unit
        }
    }

    private fun hop(target: Operator?) {
        val sub = selectedSim() ?: return
        val before = telephonyFor(sub).networkOperator
        if (target != null && before == target.numeric) {
            log("Already on ${target.numeric}, so this hop will not prove a network change.")
        }
        val started = if (target == null) HopEngine.hopNext(this) else HopEngine.hopTo(this, target)
        if (started) setBusy(true) else log("Ignored: a hop is already running.")
    }

    private fun backToAutomatic() {
        val sub = selectedSim() ?: return
        log("Back to automatic on subId ${sub.subscriptionId}, slot ${Sims.slotLabel(sub)}. Before: ${telephonyFor(sub).networkOperatorName} (${telephonyFor(sub).networkOperator})")
        val started = HopEngine.returnToAutomatic(this) { error ->
            log(if (error == null) "Returned to automatic." else "setNetworkSelectionModeAutomatic threw: $error")
            setBusy(false)
            refreshNetwork()
        }
        if (started) setBusy(true) else log("Ignored: a hop is already running.")
    }

    // Helpers

    private fun setBusy(value: Boolean) {
        busy = value
        updateButtons()
    }

    private fun selectedSim(): SubscriptionInfo? = sims.getOrNull(simPicker.selectedItemPosition)

    private fun telephonyFor(sub: SubscriptionInfo): TelephonyManager =
        getSystemService(TelephonyManager::class.java).createForSubscriptionId(sub.subscriptionId)

    private fun name(sub: SubscriptionInfo): String = "${sub.displayName} ${sub.carrierName}"

    private fun describe(sub: SubscriptionInfo): String = Sims.describe(sub)

    private fun post(message: String) = main.post { log(message) }

    private fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.UK).format(Date())
        logView.append("$time $message\n")
    }

    private fun copyLog() {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("SwOp log", logView.text))
        Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val REQUEST_SHIZUKU = 1
        const val REQUEST_PHONE = 2
        const val PREF_SUB_ID = "sub_id"
        // Test buttons: view id and MCC+MNC. The operator list screen replaces these.
        val TEST_OPERATORS = listOf(
            R.id.hopO2 to "23410",
            R.id.hopEE to "23430",
            R.id.hopThree to "23420",
        )
    }
}
