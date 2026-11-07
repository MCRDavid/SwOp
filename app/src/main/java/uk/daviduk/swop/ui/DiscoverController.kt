package uk.daviduk.swop.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionInfo
import android.util.TypedValue
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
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
    private val main = Handler(Looper.getMainLooper())

    /** Own thread, because a scan blocks for up to a couple of minutes. */
    private val worker = Executors.newSingleThreadExecutor()
    private val scanning = AtomicBoolean(false)

    fun shutdown() = worker.shutdown()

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
        val progress = AlertDialog.Builder(activity)
            .setTitle(R.string.discover_progress_title)
            .setMessage(activity.getString(R.string.discover_progress_message, sim.displayName))
            .setView(ProgressBar(activity).apply { isIndeterminate = true; setPadding(0, dp(16), 0, dp(16)) })
            .setNegativeButton(R.string.discover_hide, null)
            .setCancelable(true)
            .show()
        onLog("Searching for networks on ${Sims.describe(sim)}...")

        worker.execute {
            val outcome = NetworkScanner.scan(subId)
            main.post {
                scanning.set(false)
                if (progress.isShowing) progress.dismiss()
                if (activity.isFinishing || activity.isDestroyed) return@post
                showScanOutcome(outcome)
            }
        }
    }

    private fun showScanOutcome(outcome: ScanOutcome) {
        when (outcome) {
            is ScanOutcome.Found -> {
                val seconds = (outcome.millis / 1000).toInt()
                onLog(
                    "Search finished in ${outcome.millis} ms: " +
                        outcome.networks.joinToString { "${it.name} (${it.numeric}, ${it.state})" }.ifEmpty { "nothing found" }
                )
                if (outcome.networks.isEmpty()) {
                    message(R.string.discover_none_title, activity.getString(R.string.discover_none_message))
                } else {
                    showPicker(
                        title = activity.getString(R.string.discover_results_title),
                        intro = activity.getString(R.string.discover_results_intro, outcome.networks.size, seconds),
                        countries = null,
                        initialCountry = 0,
                        initialNetworks = outcome.networks,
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

        AlertDialog.Builder(activity)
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
        AlertDialog.Builder(activity).setTitle(title).setMessage(text).setPositiveButton(R.string.ok, null).show()
    }

    private fun toast(text: Int) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()
}
