package uk.daviduk.swop.quality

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
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog as Log
import uk.daviduk.swop.core.MobileNetworks
import uk.daviduk.swop.core.Sims

/**
 * Network test settings: what to measure, the test server and what to do after a
 * comparison. The test buttons and results live on the main screen, and the work is
 * done by [NetworkTests].
 */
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

    private val listener = NetworkTests.Listener { show(it) }

    // Settings only. The test buttons and results are on the main screen.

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

    /** Settings are locked while a test runs, so a run keeps the settings it started with. */
    private fun show(state: NetworkTests.State) {
        val running = state is NetworkTests.State.Running
        for (i in 0 until levelGroup.childCount) levelGroup.getChildAt(i).isEnabled = !running
        setServer.isEnabled = !running
        if (state is NetworkTests.State.Done) refreshSetup()
    }

    private fun showServerDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_test_server, null)
        val layout = view.findViewById<TextInputLayout>(R.id.serverLayout)
        val input = view.findViewById<TextInputEditText>(R.id.serverInput)
        input.setText(prefs.serverUrl)
        view.findViewById<Button>(R.id.presetLibreSpeed).setOnClickListener { input.setText(PRESET_LIBRESPEED) }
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

        // A suggestion the user can tap to fill the field. Never used unless chosen,
        // so SwOp still has no default server. Only an open source, self-hostable
        // LibreSpeed server is suggested, to keep clear of F-Droid's Non-Free Network
        // Services anti-feature. Answered on 27 November 2026; it may change or go away. The LibreSpeed one is from the public list at
        // https://librespeed.org/backend-servers/servers.php (London, run by Clouvider).
        // garbage.php ignores Range, so the byte and time caps end the transfer.
        const val PRESET_LIBRESPEED = "https://lon.speedtest.clouvider.net/backend/garbage.php?ckSize=4"
    }
}
