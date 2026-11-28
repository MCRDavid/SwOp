package uk.daviduk.swop

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionInfo
import android.telephony.TelephonyManager
import android.view.View
import android.widget.ImageView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import rikka.shizuku.Shizuku
import android.view.WindowManager
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.quality.NetworkTests
import uk.daviduk.swop.quality.QualityPrefs
import uk.daviduk.swop.quality.ResultText
import uk.daviduk.swop.quality.ServerUrl
import uk.daviduk.swop.quality.TestLevel
import uk.daviduk.swop.core.HopState
import uk.daviduk.swop.core.MobileNetworks
import uk.daviduk.swop.core.Operator
import uk.daviduk.swop.core.PhoneService
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.core.ShizukuWatch
import uk.daviduk.swop.core.Sims
import uk.daviduk.swop.core.HopLog
import uk.daviduk.swop.history.HopHistoryText
import uk.daviduk.swop.ui.DiscoverController
import uk.daviduk.swop.ui.OperatorListController
import uk.daviduk.swop.ui.ShizukuHelp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Main screen: Shizuku status, SIM picker, current network, the operator list
 * (tick, reorder, test, add custom codes) and hop settings. Every hop goes through
 * the shared [HopEngine], as the tile and widget do.
 */
class MainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { Prefs(this) }

    private lateinit var shizukuOk: Chip
    private lateinit var shizukuCard: View
    private lateinit var shizukuTitle: TextView
    private lateinit var shizukuStatus: TextView
    private lateinit var grantShizuku: Button
    private lateinit var openShizuku: Button
    private lateinit var shizukuTip: TextView
    private lateinit var grantPhone: Button
    private lateinit var simPicker: MaterialAutoCompleteTextView
    private lateinit var networkSummary: View
    private lateinit var networkName: TextView
    private lateinit var networkDetail: TextView
    private lateinit var signalIcon: ImageView
    private lateinit var modeChip: Chip
    private lateinit var hopProgress: LinearProgressIndicator
    private lateinit var logSection: View
    private lateinit var logChevron: ImageView
    private lateinit var hopNext: Button
    private lateinit var backAuto: Button
    private lateinit var timeoutLabel: TextView
    private lateinit var timeoutSlider: Slider
    private lateinit var returnAuto: MaterialSwitch
    private lateinit var logView: TextView
    private lateinit var savedHopsView: TextView
    private lateinit var operatorList: OperatorListController
    private lateinit var findBest: Button
    private lateinit var checkCurrent: Button
    private lateinit var testLevel: TextView
    private lateinit var testNote: TextView
    private lateinit var testProgress: LinearProgressIndicator
    private lateinit var testStatus: TextView
    private lateinit var testResults: LinearLayout
    private lateinit var testStop: Button
    private val resultText by lazy { ResultText(this) }
    private lateinit var discover: DiscoverController

    private var sims: List<SubscriptionInfo> = emptyList()
    /** Index into [sims] shown in the SIM dropdown. */
    private var simIndex = -1
    private var busy = false
    private var runningTo: String? = null

    /** Listens to the chosen SIM only, to refresh the network line when it changes. */
    private var watchedSubId = -1
    private var watchedTm: TelephonyManager? = null

    @Suppress("DEPRECATION")
    private val phoneListener = object : PhoneStateListener() {
        // Created on the main thread, so callbacks arrive on the main thread.
        // Used only as a trigger: the ServiceState given to apps without location
        // permission may have the operator fields blanked, so the screen reads the
        // network from TelephonyManager instead.
        override fun onServiceStateChanged(serviceState: ServiceState?) = refreshNetwork(checkMode = false)
        override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) = refreshNetwork(checkMode = false)
    }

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
        // Draw behind the status and navigation bars (enforced from Android 15 anyway)
        // and pad the content by the bar sizes.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        val appBar = findViewById<View>(R.id.appBar)
        val content = findViewById<View>(R.id.content)
        val contentBottom = content.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            appBar.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            content.updatePadding(bottom = contentBottom + bars.bottom)
            (content.parent as View).updatePadding(left = bars.left, right = bars.right)
            insets
        }
        findViewById<MaterialToolbar>(R.id.toolbar).setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_refresh -> refreshAll()
                R.id.menu_test_networks -> openNetworkTests()
                R.id.menu_clear_hops -> confirmClearHops()
                R.id.menu_mobile_networks -> openMobileNetworks()
                R.id.menu_reset -> operatorList.confirmReset()
                R.id.menu_copy_log -> copyLog()
                R.id.menu_report -> ReportProblem.show(this)
                else -> return@setOnMenuItemClickListener false
            }
            true
        }

        shizukuOk = findViewById(R.id.shizukuOk)
        shizukuCard = findViewById(R.id.shizukuCard)
        shizukuTitle = findViewById(R.id.shizukuTitle)
        shizukuStatus = findViewById(R.id.shizukuStatus)
        grantShizuku = findViewById(R.id.grantShizuku)
        openShizuku = findViewById(R.id.openShizuku)
        shizukuTip = findViewById(R.id.shizukuTip)
        grantPhone = findViewById(R.id.grantPhone)
        simPicker = findViewById(R.id.simPicker)
        networkSummary = findViewById(R.id.networkSummary)
        networkName = findViewById(R.id.networkName)
        networkDetail = findViewById(R.id.networkDetail)
        signalIcon = findViewById(R.id.signalIcon)
        modeChip = findViewById(R.id.modeChip)
        hopProgress = findViewById(R.id.hopProgress)
        logSection = findViewById(R.id.logSection)
        logChevron = findViewById(R.id.logChevron)
        hopNext = findViewById(R.id.hopNext)
        backAuto = findViewById(R.id.backAuto)
        timeoutLabel = findViewById(R.id.timeoutLabel)
        timeoutSlider = findViewById(R.id.timeoutSlider)
        returnAuto = findViewById(R.id.returnAuto)
        logView = findViewById(R.id.log)
        findBest = findViewById(R.id.findBest)
        checkCurrent = findViewById(R.id.checkCurrent)
        testLevel = findViewById(R.id.testLevel)
        testNote = findViewById(R.id.testNote)
        testProgress = findViewById(R.id.testProgress)
        testStatus = findViewById(R.id.testStatus)
        testResults = findViewById(R.id.testResults)
        testStop = findViewById(R.id.testStop)
        savedHopsView = findViewById(R.id.savedHops)

        operatorList = OperatorListController(
            context = this,
            container = findViewById<LinearLayout>(R.id.operatorList),
            onTest = { hop(it) },
            onLog = { log(it) },
        )

        discover = DiscoverController(
            activity = this,
            selectedSim = { selectedSim() },
            onAdded = { operatorList.reload() },
            onLog = { log(it) },
        )
        findViewById<Button>(R.id.discoverNetworks).setOnClickListener { discover.startScan() }
        findViewById<Button>(R.id.countryNetworks).setOnClickListener { discover.showCountries() }

        grantShizuku.setOnClickListener { Shizuku.requestPermission(REQUEST_SHIZUKU) }
        openShizuku.setOnClickListener { openShizukuApp() }
        findViewById<View>(R.id.shizukuHelp).setOnClickListener { ShizukuHelp.showGuide(this) { log(it) } }
        findViewById<View>(R.id.shizukuWireless).setOnClickListener { ShizukuHelp.openWirelessDebugging(this) { log(it) } }
        findViewById<View>(R.id.shizukuBattery).setOnClickListener { ShizukuHelp.openShizukuAppInfo(this) { log(it) } }
        // The "ready" chip opens the same tips, so they can be read before Shizuku stops.
        shizukuOk.isClickable = true
        shizukuOk.isFocusable = true
        shizukuOk.setOnClickListener { ShizukuHelp.showGuide(this) { log(it) } }
        findViewById<Button>(R.id.mobileNetworks).setOnClickListener { openMobileNetworks() }
        grantPhone.setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQUEST_PHONE)
        }
        hopNext.setOnClickListener { hop(null) }
        backAuto.setOnClickListener { backToAutomatic() }
        findViewById<Button>(R.id.testNetworks).setOnClickListener { openNetworkTests() }
        findBest.setOnClickListener { startTest(compareAll = true) }
        checkCurrent.setOnClickListener { startTest(compareAll = false) }
        testStop.setOnClickListener {
            NetworkTests.stop()
            testStop.isEnabled = false
        }
        testNote.text = getString(R.string.quality_compare_note, prefs.registrationTimeoutSeconds.coerceAtMost(30) / 3 + 10)
        findViewById<Button>(R.id.addOperator).setOnClickListener { operatorList.showAddDialog() }
        findViewById<Button>(R.id.copyLog).setOnClickListener { copyLog() }
        findViewById<Button>(R.id.reportProblem).setOnClickListener { ReportProblem.show(this) }
        findViewById<View>(R.id.logToggle).setOnClickListener { setLogOpen(logSection.visibility != View.VISIBLE) }
        setLogOpen(savedInstanceState?.getBoolean(STATE_LOG_OPEN) ?: false)

        setUpSettings()

        simPicker.setOnItemClickListener { _, _, position, _ -> onSimChosen(position) }

        log("SwOp ${BuildConfig.VERSION_NAME} on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")

        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        HopEngine.addListener(hopListener)
        NetworkTests.addListener(testListener)
        (HopEngine.state as? HopState.Running)?.takeIf { HopEngine.isRunning }?.let { runningTo = it.target.numeric }
        busy = HopEngine.isRunning
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LOG_OPEN, logSection.visibility == View.VISIBLE)
    }

    override fun onResume() {
        super.onResume()
        // The list may have changed elsewhere (a future settings import, for example).
        operatorList.reload()
        refreshAll()
        showTest(NetworkTests.state)
        // Hops from the tile or widget may have run while SwOp was in the background.
        showSavedHops()
    }

    override fun onPause() {
        watchSim(-1)
        super.onPause()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionResult)
        HopEngine.removeListener(hopListener)
        NetworkTests.removeListener(testListener)
        io.shutdown()
        discover.shutdown()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PHONE) refreshAll()
    }

    private fun onSimChosen(position: Int) {
        val sub = sims.getOrNull(position) ?: return
        simIndex = position
        // Only save a real choice. While nothing is saved, Sims.chosen keeps
        // following the suggestion, which matters if the SIMs change.
        if (Sims.chosen(this)?.subscriptionId != sub.subscriptionId) {
            prefs.subId = sub.subscriptionId
            log("Chose SIM: ${Sims.describe(sub)}")
        }
        watchSim(sub.subscriptionId)
        refreshNetwork()
        updateButtons()
    }

    // Settings

    private fun setUpSettings() {
        // The slider moves in 5 second steps from the minimum to the maximum timeout.
        timeoutSlider.valueFrom = Prefs.MIN_TIMEOUT_SECONDS.toFloat()
        timeoutSlider.valueTo = Prefs.MAX_TIMEOUT_SECONDS.toFloat()
        timeoutSlider.stepSize = TIMEOUT_STEP.toFloat()
        val saved = prefs.registrationTimeoutSeconds
            .coerceIn(Prefs.MIN_TIMEOUT_SECONDS, Prefs.MAX_TIMEOUT_SECONDS)
        timeoutSlider.value = (Prefs.MIN_TIMEOUT_SECONDS +
            (saved - Prefs.MIN_TIMEOUT_SECONDS) / TIMEOUT_STEP * TIMEOUT_STEP).toFloat()
        timeoutSlider.setLabelFormatter { getString(R.string.settings_timeout_state, it.toInt()) }
        showTimeout(timeoutSlider.value.toInt())
        timeoutSlider.addOnChangeListener { _, value, fromUser ->
            val seconds = value.toInt()
            showTimeout(seconds)
            if (fromUser) prefs.registrationTimeoutSeconds = seconds
        }

        returnAuto.isChecked = prefs.returnToAutomatic
        returnAuto.setOnCheckedChangeListener { _, checked ->
            prefs.returnToAutomatic = checked
            log(if (checked) "Will return to automatic after a hop" else "Will stay in manual mode after a successful hop")
        }
    }

    private fun showTimeout(seconds: Int) {
        val text = getString(R.string.settings_timeout, seconds)
        timeoutLabel.text = text
    }

    // Status

    private fun refreshAll() {
        refreshShizuku()
        refreshSims()
        refreshNetwork()
        updateButtons()
    }

    private fun refreshShizuku() {
        val state = ShizukuState.current()
        val ready = state == ShizukuState.READY
        shizukuOk.visibility = if (ready) View.VISIBLE else View.GONE
        shizukuCard.visibility = if (ready) View.GONE else View.VISIBLE
        grantShizuku.visibility = if (state == ShizukuState.NO_PERMISSION) View.VISIBLE else View.GONE
        val stopped = state == ShizukuState.NOT_RUNNING || state == ShizukuState.TOO_OLD
        openShizuku.visibility = if (stopped) View.VISIBLE else View.GONE
        findViewById<View>(R.id.mobileNetworks).visibility = if (stopped) View.VISIBLE else View.GONE
        shizukuTip.visibility = if (state == ShizukuState.NOT_RUNNING) View.VISIBLE else View.GONE
        ShizukuWatch.note(this, state)
        refreshShizukuHistory(state == ShizukuState.NOT_RUNNING)
        when (state) {
            ShizukuState.NOT_RUNNING -> {
                shizukuTitle.setText(R.string.shizuku_title_not_running)
                shizukuStatus.setText(R.string.shizuku_not_running)
            }
            ShizukuState.TOO_OLD -> {
                shizukuTitle.setText(R.string.shizuku_title_too_old)
                shizukuStatus.setText(R.string.shizuku_too_old)
            }
            ShizukuState.NO_PERMISSION -> {
                shizukuTitle.setText(R.string.shizuku_title_no_permission)
                shizukuStatus.setText(R.string.shizuku_no_permission)
            }
            ShizukuState.READY -> {
                val who = when (val uid = Shizuku.getUid()) {
                    0 -> "root"
                    2000 -> "shell (ADB)"
                    else -> "uid $uid"
                }
                shizukuOk.text = getString(R.string.shizuku_ok, who)
                shizukuStatus.text = getString(R.string.shizuku_ready, who)
            }
        }
    }

    /**
     * While Shizuku is stopped: when it was last seen running, how often it stopped
     * in the last day, and a warning if its battery setting lets the phone close it.
     */
    private fun refreshShizukuHistory(stopped: Boolean) {
        val history = findViewById<TextView>(R.id.shizukuHistory)
        findViewById<View>(R.id.shizukuHelpRow).visibility = if (stopped) View.VISIBLE else View.GONE
        val battery = ShizukuWatch.shizukuBatteryUnrestricted(this)
        findViewById<View>(R.id.shizukuBattery).visibility = if (battery == false) View.VISIBLE else View.GONE
        if (!stopped) {
            history.visibility = View.GONE
            return
        }
        val lines = mutableListOf<String>()
        val last = ShizukuWatch.lastRunningMillis(this)
        if (last > 0) {
            val format = if (System.currentTimeMillis() - last < DAY_MS) "HH:mm" else "d MMM, HH:mm"
            lines += getString(R.string.shizuku_last_running, SimpleDateFormat(format, Locale.UK).format(Date(last)))
        }
        val stops = ShizukuWatch.stopsSince(this, DAY_MS)
        if (stops > 1) lines += getString(R.string.shizuku_stops_today, stops)
        if (battery == false) lines += getString(R.string.shizuku_battery_warning)
        history.text = lines.joinToString("\n")
        history.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
    }

    /**
     * Opens the Shizuku app from a button tap with its ordinary launcher intent, the
     * same as tapping its icon. Falls back to the download page if it is not installed.
     */
    private fun openShizukuApp() {
        val launch = packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (launch != null) {
            try {
                startActivity(launch)
                log("Opened Shizuku")
                return
            } catch (e: Exception) {
                log("Could not open Shizuku: ${e.javaClass.simpleName}")
            }
        }
        try {
            Toast.makeText(this, R.string.shizuku_not_installed, Toast.LENGTH_LONG).show()
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOWNLOAD)))
            log("Shizuku not found, opened its download page")
        } catch (e: Exception) {
            Toast.makeText(this, R.string.shizuku_cannot_open, Toast.LENGTH_LONG).show()
            log("Could not open the Shizuku download page: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Opens the phone's own Mobile networks screen, so the network can be changed by
     * hand when Shizuku is not running.
     */
    private fun openNetworkTests() {
        startActivity(Intent(this, uk.daviduk.swop.quality.NetworkTestActivity::class.java))
    }

    private fun openMobileNetworks() {
        val opened = MobileNetworks.open(this)
        if (opened != null) {
            log("Opened network settings: $opened")
        } else {
            Toast.makeText(this, R.string.mobile_networks_failed, Toast.LENGTH_LONG).show()
            log("Could not open any network settings screen")
        }
    }

    private fun refreshSims() {
        val permitted = Sims.hasPermission(this)
        grantPhone.visibility = if (permitted) View.GONE else View.VISIBLE
        val list = Sims.active(this)
        val changed = list.map { it.subscriptionId } != sims.map { it.subscriptionId }
        sims = list
        if (list.isEmpty()) {
            simIndex = -1
            simPicker.setText("", false)
            simPicker.setAdapter(null)
            watchSim(-1)
            return
        }
        if (!changed && simIndex >= 0) return

        val suggested = Sims.suggested(list)
        val labels = list.map {
            val text = Sims.describe(it)
            if (it.subscriptionId == suggested?.subscriptionId) getString(R.string.sim_suggested, text) else text
        }
        simPicker.setAdapter(ArrayAdapter(this, R.layout.item_sim_dropdown, labels))
        val chosen = Sims.chosen(this)
        simIndex = list.indexOfFirst { it.subscriptionId == chosen?.subscriptionId }.coerceAtLeast(0)
        simPicker.setText(labels[simIndex], false)
        watchSim(list[simIndex].subscriptionId)
        list.forEach { log("Found SIM: ${Sims.describe(it)}") }
    }

    private fun refreshNetwork(checkMode: Boolean = true) {
        val sub = selectedSim()
        if (sub == null) {
            showNoSim(getString(if (Sims.hasPermission(this)) R.string.sim_none else R.string.sim_needs_permission))
            operatorList.setCurrent(null)
            return
        }
        watchSim(sub.subscriptionId)
        val tm = Sims.telephony(this, sub.subscriptionId)
        val numeric = tm.networkOperator.orEmpty()
        operatorList.setCurrent(numeric)
        if (!checkMode && lastMode != null && lastModeSubId == sub.subscriptionId) {
            showStatus(tm, lastMode!!)
            return
        }

        if (ShizukuState.current() != ShizukuState.READY) {
            setMode(sub.subscriptionId, getString(R.string.mode_needs_shizuku), tm)
            return
        }
        showStatus(tm, getString(R.string.mode_checking))
        io.execute {
            val mode = try {
                getString(
                    when (PhoneService.selectionMode(sub.subscriptionId)) {
                        TelephonyManager.NETWORK_SELECTION_MODE_AUTO -> R.string.mode_automatic
                        TelephonyManager.NETWORK_SELECTION_MODE_MANUAL -> R.string.mode_manual
                        else -> R.string.mode_unknown
                    }
                )
            } catch (e: Throwable) {
                main.post { log("getNetworkSelectionMode failed: $e") }
                getString(R.string.mode_error)
            }
            main.post { if (!isDestroyed) setMode(sub.subscriptionId, mode, tm) }
        }
    }

    private var lastMode: String? = null
    private var lastModeSubId = -1

    private fun setMode(subId: Int, mode: String, tm: TelephonyManager) {
        lastMode = mode
        lastModeSubId = subId
        showStatus(tm, mode)
    }

    private fun showStatus(tm: TelephonyManager, mode: String) {
        val name = tm.networkOperatorName.orEmpty().ifEmpty { getString(R.string.network_none) }
        val code = tm.networkOperator.orEmpty().ifEmpty { getString(R.string.network_no_code) }
        val level = tm.signalStrength?.level
        val signal = if (level == null) getString(R.string.signal_unknown) else getString(R.string.signal_level, level)
        networkName.text = name.replaceFirstChar { it.uppercase(Locale.UK) }
        networkDetail.text = getString(R.string.main_network_detail, code, signal)
        signalIcon.setImageResource(SIGNAL_ICONS[(level ?: 0).coerceIn(0, 4)])
        signalIcon.visibility = View.VISIBLE
        modeChip.text = mode.replaceFirstChar { it.uppercase(Locale.UK) }
        modeChip.visibility = View.VISIBLE
        networkSummary.contentDescription = getString(R.string.main_network_summary, name, code, signal, mode)
    }

    private fun showNoSim(message: String) {
        networkName.text = getString(R.string.network_none).replaceFirstChar { it.uppercase(Locale.UK) }
        networkDetail.text = message
        signalIcon.visibility = View.INVISIBLE
        modeChip.visibility = View.GONE
        networkSummary.contentDescription = message
    }

    @Suppress("DEPRECATION")
    private fun watchSim(subId: Int) {
        if (subId == watchedSubId) return
        watchedTm?.listen(phoneListener, PhoneStateListener.LISTEN_NONE)
        watchedTm = null
        watchedSubId = -1
        if (subId < 0 || isFinishing) return
        try {
            val tm = Sims.telephony(this, subId)
            tm.listen(phoneListener, PhoneStateListener.LISTEN_SERVICE_STATE or PhoneStateListener.LISTEN_SIGNAL_STRENGTHS)
            watchedTm = tm
            watchedSubId = subId
        } catch (e: SecurityException) {
            log("Could not watch the network for changes: $e")
        }
    }

    private fun updateButtons() {
        val testing = NetworkTests.isRunning
        val ready = ShizukuState.current() == ShizukuState.READY && selectedSim() != null && !busy && !testing
        hopNext.isEnabled = ready
        backAuto.isEnabled = ready
        findBest.isEnabled = ready
        // Checking the current network needs no Shizuku, only a SIM.
        checkCurrent.isEnabled = selectedSim() != null && !busy && !testing
        hopProgress.visibility = if (busy) View.VISIBLE else View.INVISIBLE
        val target = runningTo?.let { numeric -> operatorList.nameOf(numeric) ?: numeric }
        hopNext.text = when {
            !busy -> getString(R.string.main_hop_next)
            target != null -> getString(R.string.main_hopping_to, target)
            else -> getString(R.string.main_hopping)
        }
        operatorList.setHopState(canTest = ready, runningTo = if (busy) runningTo else null)
    }

    // Network test

    private val testListener = NetworkTests.Listener { state ->
        showTest(state)
        if (state is NetworkTests.State.Done) {
            log("Network test: ${state.summary}")
            state.results.forEach { log("  ${it.name} (${it.numeric}): ${resultText.describe(it).replace('\n', ';')}") }
            refreshNetwork()
        }
    }

    private fun startTest(compareAll: Boolean) {
        val q = QualityPrefs(this)
        if (q.level.needsServer && ServerUrl.parse(q.serverUrl) !is ServerUrl.Parsed.Ok) {
            Toast.makeText(this, R.string.quality_need_server_first, Toast.LENGTH_LONG).show()
            openNetworkTests()
            return
        }
        val started = if (compareAll) NetworkTests.compare(this) else NetworkTests.checkCurrent(this)
        if (!started) Toast.makeText(this, R.string.quality_busy, Toast.LENGTH_SHORT).show()
        updateButtons()
    }

    private fun showTest(state: NetworkTests.State) {
        val running = state is NetworkTests.State.Running
        testLevel.text = getString(R.string.main_test_level, levelLabel(QualityPrefs(this).level))
        testProgress.visibility = if (running) View.VISIBLE else View.GONE
        testStop.visibility = if (running) View.VISIBLE else View.GONE
        if (!running) testStop.isEnabled = true
        // Keep the screen on while a test runs, so the phone does not sleep mid-comparison.
        if (running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val (text, results, best) = when (state) {
            NetworkTests.State.Idle -> Triple("", emptyList(), null)
            is NetworkTests.State.Running -> Triple(state.step, state.results, null)
            is NetworkTests.State.Done -> Triple(state.summary, state.results, state.best)
        }
        testStatus.text = text
        testStatus.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        resultText.fill(testResults, results, best)
        updateButtons()
    }

    private fun levelLabel(level: TestLevel): String = getString(
        when (level) {
            TestLevel.SIGNAL -> R.string.quality_level_signal
            TestLevel.PING -> R.string.quality_level_ping
            TestLevel.LIGHT -> R.string.quality_level_light
            TestLevel.STANDARD -> R.string.quality_level_standard
        },
    )

    // Actions

    private val hopListener = HopEngine.Listener { state ->
        when (state) {
            is HopState.Running -> {
                runningTo = state.target.numeric
                setBusy(true)
                log("Hopping to ${state.target.name} (${state.target.numeric}) on subId ${state.subId}...")
            }
            is HopState.Done -> {
                val r = state.result
                log(
                    buildString {
                        append(if (r.success) "Hop succeeded" else "Hop failed (${r.failure})")
                        append(": ${r.message} ")
                        append("Before ${r.beforeName.ifBlank { "no name" }} (${r.beforeNumeric.ifEmpty { "none" }}), ")
                        append("after ${r.afterName.ifBlank { "no name" }} (${r.afterNumeric.ifEmpty { "none" }}), ")
                        append("${r.durationMillis} ms, ")
                        append(if (r.returnedToAutomatic) "back to automatic." else "left in manual mode.")
                        r.detail?.let { append(" Detail: $it") }
                    }
                )
                Toast.makeText(this, r.message, Toast.LENGTH_SHORT).show()
                showSavedHops()
                runningTo = null
                setBusy(false)
                refreshNetwork()
            }
            HopState.Idle -> Unit
        }
    }

    private fun hop(target: Operator?) {
        val sub = selectedSim() ?: return
        if (target != null && Sims.telephony(this, sub.subscriptionId).networkOperator == target.numeric) {
            log("Already on ${target.name} (${target.numeric}), so this test will not change network.")
        }
        val started = if (target == null) HopEngine.hopNext(this) else HopEngine.hopTo(this, target)
        if (started) {
            runningTo = target?.numeric
            setBusy(true)
        } else {
            log("Ignored: a hop is already running.")
        }
    }

    private fun backToAutomatic() {
        val sub = selectedSim() ?: return
        val tm = Sims.telephony(this, sub.subscriptionId)
        log("Back to automatic on subId ${sub.subscriptionId}, slot ${Sims.slotLabel(sub)}. Before: ${tm.networkOperatorName} (${tm.networkOperator})")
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

    private fun selectedSim(): SubscriptionInfo? = sims.getOrNull(simIndex)

    private fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.UK).format(Date())
        logView.append("$time $message\n")
    }

    private fun setLogOpen(open: Boolean) {
        logSection.visibility = if (open) View.VISIBLE else View.GONE
        logChevron.rotation = if (open) 180f else 0f
        findViewById<View>(R.id.logToggle).stateDescription =
            getString(if (open) R.string.main_log_collapse else R.string.main_log_expand)
    }

    /** Fills the "Saved hops" part of the log card from HopLog, newest first. */
    private fun showSavedHops() {
        val hops = HopHistoryText.newestFirst(HopLog.recent(this))
        if (hops.isEmpty()) {
            savedHopsView.setText(R.string.saved_hops_none)
            return
        }
        val words = HopHistoryText.Words(
            noNetwork = getString(R.string.saved_hops_no_network),
            unknownTarget = getString(R.string.saved_hops_unknown_target),
            success = getString(R.string.saved_hops_success),
            failures = mapOf(
                "SHIZUKU_NOT_RUNNING" to getString(R.string.saved_hops_failed_shizuku_not_running),
                "SHIZUKU_NO_PERMISSION" to getString(R.string.saved_hops_failed_shizuku_no_permission),
                "NO_PHONE_PERMISSION" to getString(R.string.saved_hops_failed_no_phone_permission),
                "NO_SIM" to getString(R.string.saved_hops_failed_no_sim),
                "IN_CALL" to getString(R.string.saved_hops_failed_in_call),
                "NO_TARGET" to getString(R.string.saved_hops_failed_no_target),
                "REJECTED" to getString(R.string.saved_hops_failed_rejected),
                "TIMEOUT" to getString(R.string.saved_hops_failed_timeout),
                "ERROR" to getString(R.string.saved_hops_failed_error),
            ),
            failedOther = getString(R.string.saved_hops_failed_other),
            simFormat = getString(R.string.saved_hops_sim),
            unknownSim = getString(R.string.saved_hops_unknown_sim),
            routeFormat = getString(R.string.saved_hops_route),
            backToAutomatic = getString(R.string.saved_hops_auto_yes),
            leftManual = getString(R.string.saved_hops_auto_no),
        )
        val simNames = sims.associate { it.subscriptionId to (it.displayName?.toString().orEmpty() to Sims.slotLabel(it)) }
        val time = SimpleDateFormat("d MMM HH:mm", Locale.UK)
        savedHopsView.text = hops.joinToString("\n\n") { e ->
            HopHistoryText.line(e, time.format(Date(e.startedAtMillis)), simNames[e.subId], words)
        }
    }

    private fun confirmClearHops() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.saved_hops_clear_title)
            .setMessage(R.string.saved_hops_clear_message)
            .setNegativeButton(R.string.saved_hops_clear_cancel, null)
            .setPositiveButton(R.string.saved_hops_clear_confirm) { _, _ ->
                HopLog.clear(this)
                log("Saved hops cleared")
                showSavedHops()
            }
            .show()
    }

    private fun copyLog() {
        val text = "${getString(R.string.saved_hops_heading)}\n${savedHopsView.text}\n\n" +
            "${getString(R.string.session_log_heading)}\n${logView.text}"
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("SwOp log", text))
        Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val REQUEST_SHIZUKU = 1
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_DOWNLOAD = "https://shizuku.rikka.app/download/"
        const val REQUEST_PHONE = 2
        const val TIMEOUT_STEP = 5
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val STATE_LOG_OPEN = "logOpen"
        val SIGNAL_ICONS = intArrayOf(
            R.drawable.ic_widget_signal_0,
            R.drawable.ic_widget_signal_1,
            R.drawable.ic_widget_signal_2,
            R.drawable.ic_widget_signal_3,
            R.drawable.ic_widget_signal_4,
        )
    }
}
