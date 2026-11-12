package uk.daviduk.swop.ui

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.SubscriptionInfo
import android.util.TypedValue
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import uk.daviduk.swop.R
import uk.daviduk.swop.core.CountryNetworks
import uk.daviduk.swop.core.Discovery
import uk.daviduk.swop.core.FoundNetwork
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.LiveNetworkScan
import uk.daviduk.swop.core.NetworkScanner
import uk.daviduk.swop.core.OperatorStore
import uk.daviduk.swop.core.ScanFailure
import uk.daviduk.swop.core.ScanOutcome
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.core.Sims
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * "Discover networks" (a live scan through Shizuku) and "Add networks by country"
 * (presets). Both end in the same picker, which adds the ticked networks to the
 * operator list through [OperatorStore] and then calls [onAdded].
 */
class DiscoverController(
    private val activity: Activity,
    private val selectedSim: () -> SubscriptionInfo?,
    private val onAdded: () -> Unit,
    private val onLog: (String) -> Unit,
) {

    private val store = OperatorStore(activity)

    /** Remembers which live scan settings the modem accepted, so the next search starts with them. */
    private val scanPrefs = activity.getSharedPreferences("swop_scan", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    /** Own thread, because a scan blocks for up to a couple of minutes. */
    private val worker = Executors.newSingleThreadExecutor()
    private val scanning = AtomicBoolean(false)

    /** The live scan in progress, so it can be stopped if the screen closes. */
    @Volatile
    private var activeLive: LiveNetworkScan? = null

    fun shutdown() {
        worker.shutdown()
        activeLive?.let { scan -> Thread { scan.stop() }.start() }
    }

    // Discover

    fun startScan() {
        val sim = selectedSim()
        val problem = when {
            ShizukuState.current() != ShizukuState.READY -> R.string.discover_needs_shizuku
            sim == null -> R.string.discover_needs_sim
            HopEngine.isRunning -> R.string.discover_hop_running
            scanning.get() -> R.string.discover_already_running
            else -> null
        }
        if (problem != null || sim == null) {
            toast(problem ?: R.string.discover_needs_sim)
            return
        }
        if (!scanning.compareAndSet(false, true)) return

        val subId = sim.subscriptionId
        val startedAt = SystemClock.elapsedRealtime()
        val status = TextView(activity).apply { setPadding(0, dp(8), 0, 0) }
        // Stop sits in the dialog body, not the button bar, so hiding it leaves no gap.
        val stopButton = Button(activity).apply {
            setText(R.string.discover_stop)
            visibility = View.GONE
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
            addView(ProgressBar(activity).apply { isIndeterminate = true })
            addView(status)
            addView(stopButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        var live: LiveNetworkScan? = null
        var found: List<FoundNetwork> = emptyList()
        var liveMode = true
        val progress = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.discover_progress_title)
            .setMessage(activity.getString(R.string.discover_progress_message, sim.displayName))
            .setView(body)
            .setNegativeButton(R.string.discover_hide, null)
            .setCancelable(true)
            .create()

        fun seconds() = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt()

        fun updateStatus() {
            status.text = when {
                !liveMode -> activity.getString(R.string.discover_status_blocking, seconds())
                found.isEmpty() -> activity.getString(R.string.discover_status_none_yet, seconds())
                else -> activity.resources.getQuantityString(
                    R.plurals.discover_status_found, found.size, seconds(), found.size,
                    found.joinToString { it.name },
                )
            }
        }

        val ticker = object : Runnable {
            override fun run() {
                if (!scanning.get()) return
                updateStatus()
                if (liveMode && seconds() >= LiveNetworkScan.GIVE_UP_SECONDS) {
                    onLog("Search still running after ${LiveNetworkScan.GIVE_UP_SECONDS} s, stopping it.")
                    live?.let { scan -> worker.execute { scan.stop() }; scan.finishNow() }
                    return
                }
                main.postDelayed(this, 1000)
            }
        }

        fun done(outcome: ScanOutcome) {
            scanning.set(false)
            activeLive = null
            main.removeCallbacks(ticker)
            if (progress.isShowing) progress.dismiss()
            if (activity.isFinishing || activity.isDestroyed) return
            showScanOutcome(outcome)
        }

        fun runBlocking(reason: String) {
            onLog("Using the one step search instead ($reason).")
            liveMode = false
            stopButton.visibility = View.GONE
            updateStatus()
            worker.execute {
                val outcome = NetworkScanner.scan(subId)
                main.post { done(outcome) }
            }
        }

        val variants = LiveNetworkScan.ordered(scanPrefs.getString(KEY_LAST_VARIANT, null))

        fun attempt(index: Int) {
            val variant = variants[index]
            val hasNext = index + 1 < variants.size
            val listener = object : LiveNetworkScan.Listener {
                override fun onUpdate(networks: List<FoundNetwork>) {
                    found = named(networks)
                    updateStatus()
                }

                override fun onFinished(networks: List<FoundNetwork>, error: Int?) {
                    val millis = SystemClock.elapsedRealtime() - startedAt
                    when {
                        error != null && networks.isEmpty() && hasNext && LiveNetworkScan.isSettingsError(error) -> {
                            onLog("Live search (${variant.label}) rejected with error $error, trying other settings.")
                            attempt(index + 1)
                        }
                        error != null && networks.isEmpty() ->
                            runBlocking("live search (${variant.label}) error $error after $millis ms")
                        else -> {
                            if (error != null) onLog("Live search ended with error $error; showing what it found.")
                            done(ScanOutcome.Found(networks, millis))
                        }
                    }
                }
            }
            worker.execute {
                val scan = LiveNetworkScan(subId, variant, listener)
                val started = try {
                    scan.start()
                } catch (e: Throwable) {
                    main.post { runBlocking("live search refused: $e") }
                    return@execute
                }
                main.post {
                    if (started) {
                        live = scan
                        activeLive = scan
                        scanPrefs.edit().putString(KEY_LAST_VARIANT, variant.label).apply()
                        stopButton.visibility = View.VISIBLE
                        onLog("Live search started (${variant.label}, scan id ${scan.scanId}).")
                    } else {
                        runBlocking("live search refused softly, scan id ${scan.scanId}")
                    }
                }
            }
        }

        progress.show()
        stopButton.setOnClickListener {
            onLog("Stopped by the user.")
            live?.let { scan -> worker.execute { scan.stop() }; scan.finishNow() }
        }
        updateStatus()
        main.postDelayed(ticker, 1000)
        onLog("Searching for networks on ${Sims.describe(sim)}...")
        attempt(0)
    }

    private fun named(networks: List<FoundNetwork>): List<FoundNetwork> =
        Discovery.fillNames(networks) { CountryNetworks.nameFor(activity, it) }

    private fun showScanOutcome(outcome: ScanOutcome) {
        when (outcome) {
            is ScanOutcome.Found -> {
                val result = outcome.copy(networks = named(outcome.networks))
                val seconds = (result.millis / 1000).toInt()
                onLog(
                    "Search finished in ${result.millis} ms: " +
                        result.networks.joinToString { "${it.name} (${it.numeric}, ${it.state})" }.ifEmpty { "nothing found" }
                )
                if (result.networks.isEmpty()) {
                    message(R.string.discover_none_title, activity.getString(R.string.discover_none_message))
                } else {
                    showPicker(
                        title = activity.getString(R.string.discover_results_title),
                        intro = activity.getString(R.string.discover_results_intro, result.networks.size, seconds),
                        countries = null,
                        initialCountry = 0,
                        initialNetworks = result.networks,
                    )
                }
            }
            is ScanOutcome.Failed -> {
                onLog("Search failed (${outcome.reason}): ${outcome.detail}")
                val text = when (outcome.reason) {
                    ScanFailure.LOCATION_OFF -> R.string.discover_failed_location
                    ScanFailure.RADIO_NOT_AVAILABLE -> R.string.discover_failed_radio_off
                    ScanFailure.RADIO_ERROR -> R.string.discover_failed_radio_error
                    ScanFailure.REFUSED -> R.string.discover_failed_refused
                    ScanFailure.NOT_SUPPORTED -> R.string.discover_failed_unsupported
                    ScanFailure.ERROR -> R.string.discover_failed_error
                }
                message(R.string.discover_failed_title, activity.getString(text))
            }
        }
    }

    // Country presets

    fun showCountries() {
        val countries = CountryNetworks.all(activity)
        // Default to the UK, unless the chosen SIM is on a network in another listed country.
        val here = selectedSim()?.let { sim ->
            try {
                Sims.telephony(activity, sim.subscriptionId).networkCountryIso.orEmpty().lowercase(Locale.ROOT)
            } catch (e: Exception) {
                ""
            }
        }.orEmpty()
        val hereIndex = countries.indexOfFirst { it.iso == here && it.iso != CountryNetworks.UK }
        showPicker(
            title = activity.getString(R.string.country_title),
            intro = null,
            countries = countries,
            initialCountry = hereIndex.coerceAtLeast(0),
            initialNetworks = countries.getOrNull(hereIndex.coerceAtLeast(0))?.networks.orEmpty(),
            hereIndex = hereIndex,
        )
    }

    // Shared picker

    private fun showPicker(
        title: String,
        intro: String?,
        countries: List<CountryNetworks.Country>?,
        initialCountry: Int,
        initialNetworks: List<FoundNetwork>,
        hereIndex: Int = -1,
    ) {
        val inList = store.load().map { it.numeric }.toSet()
        val boxes = mutableListOf<Pair<CheckBox, FoundNetwork>>()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val introView = TextView(activity).apply { setPadding(0, 0, 0, dp(8)) }
        val listView = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        fun fill(networks: List<FoundNetwork>, text: String?) {
            introView.text = text.orEmpty()
            introView.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
            listView.removeAllViews()
            boxes.clear()
            if (networks.isEmpty()) {
                listView.addView(TextView(activity).apply { setText(R.string.country_none) })
            }
            networks.forEach { n ->
                val box = CheckBox(activity).apply {
                    minHeight = dp(48)
                    this.text = label(n, n.numeric in inList)
                    if (n.numeric in inList) {
                        isChecked = true
                        isEnabled = false
                    }
                }
                listView.addView(box)
                if (n.numeric !in inList) boxes += box to n
            }
        }

        if (countries != null) {
            val spinner = Spinner(activity).apply {
                minimumHeight = dp(48)
                contentDescription = activity.getString(R.string.country_picker_description)
                adapter = ArrayAdapter(activity, R.layout.spinner_selected, countries.map { it.name }).apply {
                    setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                setSelection(initialCountry)
            }
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val c = countries[position]
                    val text = buildString {
                        append(activity.getString(if (c.iso == CountryNetworks.UK) R.string.country_intro_uk else R.string.country_intro_other))
                        if (position == hereIndex) append(' ').append(activity.getString(R.string.country_intro_here))
                    }
                    fill(c.networks, text)
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
            root.addView(spinner)
        }
        root.addView(introView)
        root.addView(ScrollView(activity).apply { addView(listView) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        fill(initialNetworks, intro)

        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(root)
            .setPositiveButton(R.string.pick_add) { _, _ ->
                val picked = boxes.filter { it.first.isChecked }.map { it.second }
                var added = 0
                store.update { list ->
                    val (updated, count) = Discovery.addAll(list, picked)
                    added = count
                    updated
                }
                if (added > 0) {
                    onLog("Added ${picked.joinToString { "${it.name} (${it.numeric})" }}")
                    Toast.makeText(activity, activity.resources.getQuantityString(R.plurals.pick_added, added, added), Toast.LENGTH_LONG).show()
                    onAdded()
                } else {
                    toast(R.string.pick_added_none)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun label(n: FoundNetwork, inList: Boolean): String {
        var text = activity.getString(R.string.pick_item, n.name, n.numeric)
        when (n.state) {
            "CURRENT" -> text = activity.getString(R.string.pick_state_current, text)
            "FORBIDDEN" -> text = activity.getString(R.string.pick_state_forbidden, text)
        }
        if (inList) text = activity.getString(R.string.pick_in_list, text)
        return text
    }

    private fun message(title: Int, text: String) {
        MaterialAlertDialogBuilder(activity).setTitle(title).setMessage(text).setPositiveButton(R.string.ok, null).show()
    }

    private fun toast(text: Int) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()

    private companion object {
        const val KEY_LAST_VARIANT = "lastLiveScanVariant"
    }
}
