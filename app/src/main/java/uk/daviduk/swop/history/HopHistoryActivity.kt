package uk.daviduk.swop.history

import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import uk.daviduk.swop.R
import uk.daviduk.swop.core.HopLog
import uk.daviduk.swop.core.Sims
import uk.daviduk.swop.core.AppLog as Log

/**
 * Recent hops from [HopLog], newest first: when, which SIM, the network before and
 * after, and whether it worked. Read again on every resume, so a hop made from the
 * tile or widget while this screen is in the background shows up on return.
 */
class HopHistoryActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private lateinit var empty: TextView
    private lateinit var toolbar: MaterialToolbar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_history)
        val appBar = findViewById<View>(R.id.historyAppBar)
        list = findViewById(R.id.historyList)
        empty = findViewById(R.id.historyEmpty)
        val listBottom = list.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.historyRoot)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            appBar.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            list.updatePadding(bottom = listBottom + bars.bottom)
            (list.parent as View).updatePadding(left = bars.left, right = bars.right)
            insets
        }
        toolbar = findViewById(R.id.historyToolbar)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.menu_history_clear) {
                confirmClear()
                true
            } else {
                false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val entries = HopHistoryText.newestFirst(HopLog.recent(this))
        // Keep the empty message (first child), drop the old rows.
        while (list.childCount > 1) list.removeViewAt(1)
        empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        toolbar.subtitle = if (entries.isEmpty()) null else getString(R.string.history_subtitle, HopLog.MAX_ENTRIES)
        toolbar.menu.findItem(R.id.menu_history_clear)?.isEnabled = entries.isNotEmpty()

        val words = words()
        // Look the SIMs up once: subId to "Flexifone, slot 2".
        val sims = Sims.active(this).associate {
            it.subscriptionId to getString(R.string.history_sim_known, it.displayName, Sims.slotLabel(it))
        }
        val inflater = layoutInflater
        entries.forEach { entry ->
            val row = inflater.inflate(R.layout.item_hop, list, false)
            row.findViewById<TextView>(R.id.hopTarget).text =
                getString(R.string.history_target, HopHistoryText.target(entry, words))
            row.findViewById<TextView>(R.id.hopTime).text = DateUtils.formatDateTime(
                this,
                entry.startedAtMillis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
            )
            row.findViewById<TextView>(R.id.hopOutcome).apply {
                text = HopHistoryText.outcome(entry, words)
                val attr = if (entry.failure == null) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError
                setTextColor(MaterialColors.getColor(this, attr))
            }
            row.findViewById<TextView>(R.id.hopSim).text = sims[entry.subId]
                ?: entry.simName.takeIf { it.isNotBlank() && entry.simSlot > 0 }
                    ?.let { getString(R.string.history_sim_known, it, entry.simSlot) }
                ?: getString(R.string.history_sim_unknown)
            row.findViewById<TextView>(R.id.hopBefore).text =
                HopHistoryText.network(entry.beforeName, entry.beforeNumeric, words)
            row.findViewById<TextView>(R.id.hopAfter).text =
                HopHistoryText.network(entry.afterName, entry.afterNumeric, words)
            row.findViewById<TextView>(R.id.hopDetails).text = listOf(
                getString(R.string.history_took, HopHistoryText.seconds(entry.durationMillis)),
                getString(if (entry.returnedToAutomatic) R.string.history_auto_yes else R.string.history_auto_no),
            ).joinToString(". ", postfix = ".")
            // On success the message ("Now on O2.") repeats the After row, so only
            // failures show it.
            row.findViewById<TextView>(R.id.hopMessage).apply {
                text = entry.message
                visibility = if (entry.failure == null || entry.message.isBlank()) View.GONE else View.VISIBLE
            }
            list.addView(row)
        }
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.history_clear_title)
            .setMessage(R.string.history_clear_message)
            .setNegativeButton(R.string.history_clear_cancel, null)
            .setPositiveButton(R.string.history_clear_confirm) { _, _ ->
                HopLog.clear(this)
                Log.i(TAG, "Hop history cleared")
                Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
                render()
            }
            .show()
    }

    private fun words() = HopHistoryText.Words(
        noNetwork = getString(R.string.history_no_network),
        unknownTarget = getString(R.string.history_unknown_target),
        success = getString(R.string.history_success),
        failures = mapOf(
            "SHIZUKU_NOT_RUNNING" to getString(R.string.history_failed_shizuku_not_running),
            "SHIZUKU_NO_PERMISSION" to getString(R.string.history_failed_shizuku_no_permission),
            "NO_PHONE_PERMISSION" to getString(R.string.history_failed_no_phone_permission),
            "NO_SIM" to getString(R.string.history_failed_no_sim),
            "IN_CALL" to getString(R.string.history_failed_in_call),
            "NO_TARGET" to getString(R.string.history_failed_no_target),
            "REJECTED" to getString(R.string.history_failed_rejected),
            "TIMEOUT" to getString(R.string.history_failed_timeout),
            "ERROR" to getString(R.string.history_failed_error),
        ),
        failedOther = getString(R.string.history_failed_other),
    )

    private companion object {
        const val TAG = "SwOpHistory"
    }
}
