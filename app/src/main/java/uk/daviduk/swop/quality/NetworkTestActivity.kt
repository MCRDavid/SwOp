package uk.daviduk.swop.quality

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog as Log
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.MobileNetworks
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.core.Sims

/** Network test screen. The work is done by [NetworkTests]; this only shows it. */
class NetworkTestActivity : AppCompatActivity() {

    private val prefs by lazy { QualityPrefs(this) }

    private lateinit var simStatus: TextView
    private lateinit var openSimSettings: Button
    private lateinit var levelGroup: RadioGroup
    private lateinit var serverText: TextView
    private lateinit var setServer: Button
    private lateinit var switchBest: MaterialSwitch
    private lateinit var switchBestNote: TextView
    private lateinit var usage: TextView
    private lateinit var checkCurrent: Button
    private lateinit var compare: Button
    private lateinit var compareNote: TextView
    private lateinit var progress: LinearProgressIndicator
    private lateinit var status: TextView
    private lateinit var stop: Button
    private lateinit var results: LinearLayout

    private val listener = NetworkTests.Listener { show(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_network_test)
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
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        simStatus = findViewById(R.id.simStatus)
        openSimSettings = findViewById(R.id.openSimSettings)
        levelGroup = findViewById(R.id.levelGroup)
        serverText = findViewById(R.id.serverText)
        setServer = findViewById(R.id.setServer)
        switchBest = findViewById(R.id.switchBest)
        switchBestNote = findViewById(R.id.switchBestNote)
        usage = findViewById(R.id.usage)
        checkCurrent = findViewById(R.id.checkCurrent)
        compare = findViewById(R.id.compare)
        compareNote = findViewById(R.id.compareNote)
        progress = findViewById(R.id.progress)
        status = findViewById(R.id.status)
        stop = findViewById(R.id.stop)
        results = findViewById(R.id.results)

        levelGroup.check(idFor(prefs.level))
        levelGroup.setOnCheckedChangeListener { _, id -> prefs.level = levelFor(id) }
        switchBest.isChecked = prefs.switchToBest
        switchBestNote.visibility = if (prefs.switchToBest) View.GONE else View.VISIBLE
        switchBest.setOnCheckedChangeListener { _, on ->
            prefs.switchToBest = on
            switchBestNote.visibility = if (on) View.GONE else View.VISIBLE
        }
        setServer.setOnClickListener { showServerDialog() }
        openSimSettings.setOnClickListener { openConnectionSettings() }
        checkCurrent.setOnClickListener { start(compareAll = false) }
        compare.setOnClickListener { start(compareAll = true) }
        stop.setOnClickListener {
            NetworkTests.stop()
            stop.isEnabled = false
        }
        compareNote.text = getString(R.string.quality_compare_note, Prefs(this).registrationTimeoutSeconds.coerceAtMost(30) / 3 + 10)
        NetworkTests.addListener(listener)
    }

    override fun onResume() {
        super.onResume()
        refreshSetup()
        show(NetworkTests.state)
    }

    override fun onDestroy() {
        NetworkTests.removeListener(listener)
        super.onDestroy()
    }

    private fun idFor(level: TestLevel) = when (level) {
        TestLevel.SIGNAL -> R.id.levelSignal
        TestLevel.PING -> R.id.levelPing
        TestLevel.LIGHT -> R.id.levelLight
        TestLevel.STANDARD -> R.id.levelStandard
    }

    private fun levelFor(id: Int) = when (id) {
        R.id.levelPing -> TestLevel.PING
        R.id.levelLight -> TestLevel.LIGHT
        R.id.levelStandard -> TestLevel.STANDARD
        else -> TestLevel.SIGNAL
    }

    private fun refreshSetup() {
        val sub = Sims.chosen(this)
        if (sub == null) {
            simStatus.setText(R.string.quality_sim_none)
            openSimSettings.visibility = View.GONE
        } else {
            val name = sub.displayName?.toString().orEmpty()
            val ds = DataSim.status(this, sub.subscriptionId)
            simStatus.text = when {
                !ds.isDataSim -> getString(R.string.quality_sim_not_data, name, ds.dataSimName ?: getString(R.string.quality_another_sim))
                !ds.dataOn -> getString(R.string.quality_sim_data_off, name)
                else -> getString(R.string.quality_sim_is_data, name)
            }
            openSimSettings.visibility = if (ds.isDataSim && ds.dataOn) View.GONE else View.VISIBLE
            Log.i(TAG, "Chosen subId ${sub.subscriptionId}, data subId ${ds.dataSubId}, data on ${ds.dataOn}")
        }
        val url = prefs.serverUrl
        serverText.text = url.ifEmpty { getString(R.string.quality_server_none) }
        setServer.setText(if (url.isEmpty()) R.string.quality_server_set else R.string.quality_server_change)
        usage.text = getString(
            R.string.quality_usage,
            Formatter.formatShortFileSize(this, prefs.usage().bytes),
        )
    }

    private fun start(compareAll: Boolean) {
        if (prefs.level.needsServer && ServerUrl.parse(prefs.serverUrl) !is ServerUrl.Parsed.Ok) {
            Toast.makeText(this, R.string.quality_need_server_first, Toast.LENGTH_LONG).show()
            showServerDialog()
            return
        }
        val started = if (compareAll) NetworkTests.compare(this) else NetworkTests.checkCurrent(this)
        if (!started) Toast.makeText(this, R.string.quality_busy, Toast.LENGTH_SHORT).show()
        if (HopEngine.isRunning && !started) Log.i(TAG, "Test not started: a hop is running")
    }

    private fun show(state: NetworkTests.State) {
        val running = state is NetworkTests.State.Running
        progress.visibility = if (running) View.VISIBLE else View.GONE
        stop.visibility = if (running) View.VISIBLE else View.GONE
        if (!running) stop.isEnabled = true
        checkCurrent.isEnabled = !running
        compare.isEnabled = !running
        levelGroup.isEnabled = !running
        for (i in 0 until levelGroup.childCount) levelGroup.getChildAt(i).isEnabled = !running
        setServer.isEnabled = !running
        // Keep the screen on while a test runs, so the phone does not sleep mid-comparison.
        if (running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        when (state) {
            NetworkTests.State.Idle -> {
                status.text = ""
                showResults(emptyList(), null)
            }
            is NetworkTests.State.Running -> {
                status.text = state.step
                showResults(state.results, null)
            }
            is NetworkTests.State.Done -> {
                status.text = state.summary
                showResults(state.results, state.best)
                refreshSetup()
            }
        }
    }

    private fun showResults(list: List<QualityResult>, best: QualityResult?) {
        results.removeAllViews()
        if (list.isEmpty()) {
            results.addView(line(getString(R.string.quality_results_none), small = true))
            return
        }
        for (r in list) {
            val row = LayoutInflater.from(this).inflate(R.layout.item_quality_result, results, false)
            val title = getString(R.string.quality_row_title, r.name, r.numeric.ifEmpty { "?" })
            row.findViewById<TextView>(R.id.resultTitle).text = title
            row.findViewById<View>(R.id.resultBest).visibility =
                if (best != null && best.numeric == r.numeric && list.size > 1) View.VISIBLE else View.GONE
            row.findViewById<TextView>(R.id.resultDetail).text = describe(r)
            results.addView(row)
        }
    }

    private fun describe(r: QualityResult): String = buildList {
        if (r.hopFailed) add(getString(R.string.quality_hop_failed_row))
        if (!r.hopFailed) add(getString(R.string.quality_row_signal, signalText(r.signal)))
        r.signal?.estimateDownKbps?.let { add(getString(R.string.quality_modem_estimate, QualityMath.roundMbps(it / 1000.0))) }
        r.latency?.let { l ->
            val median = l.medianMs
            val text = if (median == null) getString(R.string.quality_ping_failed)
            else getString(R.string.quality_ping_value, median.toInt(), ratingText(Assess.latency(l)))
            add(getString(R.string.quality_row_ping, text))
            if (median != null && l.failures > 0) {
                add(getString(R.string.quality_ping_partial, l.failures, l.failures + l.samplesMs.size))
            }
        }
        r.speed?.let { s ->
            add(getString(R.string.quality_row_speed, getString(
                R.string.quality_speed_value,
                QualityMath.roundMbps(s.estimateMbps),
                ratingText(Assess.speed(s)),
                Formatter.formatShortFileSize(this@NetworkTestActivity, s.bytes),
            )))
        }
        if (r.dataBytes > 0) add(getString(R.string.quality_row_data, Formatter.formatShortFileSize(this@NetworkTestActivity, r.dataBytes)))
        r.note?.let { add(it) }
    }.joinToString("\n")

    private fun signalText(s: SignalReading?): String {
        if (s == null) return getString(R.string.quality_signal_unknown)
        val rating = ratingText(Assess.signal(s))
        val radio = s.radio.ifEmpty { "?" }
        return when {
            s.dbm != null -> getString(R.string.quality_signal_value, radio, s.dbm, rating)
            s.level >= 0 -> getString(R.string.quality_signal_bars, radio, s.level, rating)
            else -> getString(R.string.quality_signal_unknown)
        }
    }

    private fun ratingText(r: Rating) = when (r) {
        Rating.GOOD -> getString(R.string.quality_rating_good)
        Rating.FAIR -> getString(R.string.quality_rating_fair)
        Rating.POOR -> getString(R.string.quality_rating_poor)
        Rating.UNKNOWN -> getString(R.string.quality_signal_unknown)
    }

    private fun line(text: String, small: Boolean): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(if (small) R.style.SwOp_Small else R.style.SwOp_Body)
        setPadding(0, 8, 0, 0)
    }

    private fun showServerDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_test_server, null)
        val layout = view.findViewById<TextInputLayout>(R.id.serverLayout)
        val input = view.findViewById<TextInputEditText>(R.id.serverInput)
        input.setText(prefs.serverUrl)
        view.findViewById<Button>(R.id.presetLibreSpeed).setOnClickListener { input.setText(PRESET_LIBRESPEED) }
        view.findViewById<Button>(R.id.presetThinkbroadband).setOnClickListener { input.setText(PRESET_THINKBROADBAND) }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.quality_server_dialog_title)
            .setView(view)
            .setPositiveButton(R.string.quality_server_save, null)
            .setNeutralButton(R.string.quality_server_clear) { _, _ ->
                prefs.serverUrl = ""
                refreshSetup()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                when (val p = ServerUrl.parse(input.text?.toString().orEmpty())) {
                    is ServerUrl.Parsed.Ok -> {
                        prefs.serverUrl = p.url
                        if (!p.https) Toast.makeText(this, R.string.quality_server_http_warning, Toast.LENGTH_LONG).show()
                        refreshSetup()
                        dialog.dismiss()
                    }
                    is ServerUrl.Parsed.Bad -> layout.error = getString(
                        when (p.reason) {
                            ServerUrl.Reason.EMPTY -> R.string.quality_server_bad_empty
                            ServerUrl.Reason.NOT_A_LINK -> R.string.quality_server_bad_link
                            ServerUrl.Reason.NOT_HTTP -> R.string.quality_server_bad_scheme
                        },
                    )
                }
            }
        }
        dialog.show()
    }

    private fun openConnectionSettings() {
        try {
            startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        } catch (e: Exception) {
            Log.w(TAG, "Could not open connection settings", e)
            MobileNetworks.open(this)
        }
    }

    companion object {
        private const val TAG = "SwOpTestScreen"

        // Suggestions the user can tap to fill the field. Never used unless chosen,
        // so SwOp still has no default server. Both answered on 27 November 2026;
        // either may change or go away. The LibreSpeed one is from the public list at
        // https://librespeed.org/backend-servers/servers.php (London, run by Clouvider).
        // garbage.php ignores Range, so the byte and time caps end the transfer.
        const val PRESET_LIBRESPEED = "https://lon.speedtest.clouvider.net/backend/garbage.php?ckSize=4"
        const val PRESET_THINKBROADBAND = "http://ipv4.download.thinkbroadband.com/5MB.zip"
    }
}
