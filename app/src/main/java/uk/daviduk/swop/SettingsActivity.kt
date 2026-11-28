package uk.daviduk.swop

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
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
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.slider.Slider
import uk.daviduk.swop.quality.DataSim
import uk.daviduk.swop.quality.LibreSpeedServers
import uk.daviduk.swop.quality.NetworkTests
import uk.daviduk.swop.quality.QualityPrefs
import uk.daviduk.swop.quality.RankMode
import uk.daviduk.swop.quality.ServerUrl
import uk.daviduk.swop.quality.TestLevel
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.core.AppLog as Log
import uk.daviduk.swop.core.MobileNetworks
import uk.daviduk.swop.core.Sims
import uk.daviduk.swop.ui.UpdateSettings

/**
 * Every SwOp setting on one screen: hop settings, the data SIM check, and network
 * test settings (level, server, how to rank networks, move to best). The test
 * buttons and results live on the main screen; the work is done by [NetworkTests].
 */
class SettingsActivity : AppCompatActivity() {

    private val prefs by lazy { QualityPrefs(this) }

    private lateinit var simStatus: TextView
    private lateinit var openSimSettings: Button
    private lateinit var levelGroup: RadioGroup
    private lateinit var serverText: TextView
    private lateinit var setServer: Button
    private lateinit var switchBest: MaterialSwitch
    private lateinit var switchBestNote: TextView
    private lateinit var usage: TextView
    private lateinit var rankGroup: RadioGroup
    private lateinit var timeoutLabel: TextView
    private lateinit var timeoutSlider: Slider
    private lateinit var returnAuto: MaterialSwitch
    private val hopPrefs by lazy { Prefs(this) }
    private lateinit var updateSettings: UpdateSettings

    private val listener = NetworkTests.Listener { show(it) }

    // Settings only. The test buttons and results are on the main screen.

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_settings)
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
        rankGroup = findViewById(R.id.rankGroup)
        timeoutLabel = findViewById(R.id.timeoutLabel)
        timeoutSlider = findViewById(R.id.timeoutSlider)
        returnAuto = findViewById(R.id.returnAuto)
        setUpHopSettings()
        findViewById<Button>(R.id.scoreHelpSettings).setOnClickListener { uk.daviduk.swop.quality.ScoreHelp.show(this) }
        rankGroup.check(
            when (prefs.rankMode) {
                RankMode.SPEED_FIRST -> R.id.rankSpeed
                RankMode.BALANCED -> R.id.rankBalanced
                RankMode.SIGNAL_FIRST -> R.id.rankSignal
            },
        )
        rankGroup.setOnCheckedChangeListener { _, id ->
            prefs.rankMode = when (id) {
                R.id.rankBalanced -> RankMode.BALANCED
                R.id.rankSignal -> RankMode.SIGNAL_FIRST
                else -> RankMode.SPEED_FIRST
            }
        }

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
        NetworkTests.addListener(listener)
        updateSettings = UpdateSettings(this, findViewById(R.id.root))
    }

    override fun onResume() {
        super.onResume()
        updateSettings.onResume()
        refreshSetup()
        show(NetworkTests.state)
    }

    override fun onPause() {
        updateSettings.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        NetworkTests.removeListener(listener)
        super.onDestroy()
    }

    private fun setUpHopSettings() {
        // The slider moves in 5 second steps from the minimum to the maximum timeout.
        timeoutSlider.valueFrom = Prefs.MIN_TIMEOUT_SECONDS.toFloat()
        timeoutSlider.valueTo = Prefs.MAX_TIMEOUT_SECONDS.toFloat()
        timeoutSlider.stepSize = TIMEOUT_STEP.toFloat()
        val saved = hopPrefs.registrationTimeoutSeconds.coerceIn(Prefs.MIN_TIMEOUT_SECONDS, Prefs.MAX_TIMEOUT_SECONDS)
        timeoutSlider.value = (Prefs.MIN_TIMEOUT_SECONDS +
            (saved - Prefs.MIN_TIMEOUT_SECONDS) / TIMEOUT_STEP * TIMEOUT_STEP).toFloat()
        timeoutSlider.setLabelFormatter { getString(R.string.settings_timeout_state, it.toInt()) }
        timeoutLabel.text = getString(R.string.settings_timeout, timeoutSlider.value.toInt())
        timeoutSlider.addOnChangeListener { _, value, fromUser ->
            timeoutLabel.text = getString(R.string.settings_timeout, value.toInt())
            if (fromUser) hopPrefs.registrationTimeoutSeconds = value.toInt()
        }
        returnAuto.isChecked = hopPrefs.returnToAutomatic
        returnAuto.setOnCheckedChangeListener { _, checked ->
            hopPrefs.returnToAutomatic = checked
            Log.i(TAG, if (checked) "Will return to automatic after a hop" else "Will stay in manual mode after a successful hop")
        }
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

    /** Settings are locked while a test runs, so a run keeps the settings it started with. */
    private fun show(state: NetworkTests.State) {
        val running = state is NetworkTests.State.Running
        for (i in 0 until levelGroup.childCount) levelGroup.getChildAt(i).isEnabled = !running
        for (i in 0 until rankGroup.childCount) rankGroup.getChildAt(i).isEnabled = !running
        setServer.isEnabled = !running
        if (state is NetworkTests.State.Done) refreshSetup()
    }

    private fun showServerDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_test_server, null)
        val layout = view.findViewById<TextInputLayout>(R.id.serverLayout)
        val input = view.findViewById<TextInputEditText>(R.id.serverInput)
        input.setText(prefs.serverUrl)
        view.findViewById<Button>(R.id.presetLibreSpeed).setOnClickListener {
            val servers = LibreSpeedServers.LIST
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.quality_pick_librespeed_title)
                .setItems(servers.map { it.name }.toTypedArray()) { _, which ->
                    input.setText(servers[which].url)
                    layout.error = null
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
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
        private const val TAG = "SwOpSettings"
        private const val TIMEOUT_STEP = 5
    }
}
