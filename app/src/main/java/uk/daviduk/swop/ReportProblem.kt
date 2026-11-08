package uk.daviduk.swop

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import uk.daviduk.swop.core.Diagnostics
import java.util.concurrent.Executors

/**
 * "Report a problem": builds the diagnostics report, shows it so the user can read
 * exactly what would be shared, then copies it and optionally opens a new GitHub
 * issue in the browser with the report filled in. Nothing is sent by the app itself
 * (SwOp has no internet permission); the user submits the issue in their browser.
 *
 * Self-contained so any screen can offer it with one call: ReportProblem.show(activity).
 */
object ReportProblem {

    const val ISSUES_URL = "https://github.com/MCRDavid/SwOp/issues/new"
    private const val TEMPLATE = "bug_report.yml"

    /**
     * Browsers and GitHub cope with long URLs, but very long ones can fail. Above this
     * the report is left out of the link and the user pastes it from the clipboard.
     * The limit is a cautious guess, not a documented GitHub figure.
     */
    private const val MAX_URL_LENGTH = 7000

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun show(activity: Activity) {
        Toast.makeText(activity, R.string.report_building, Toast.LENGTH_SHORT).show()
        executor.execute {
            val report = try {
                Diagnostics.build(activity)
            } catch (e: Throwable) {
                "Could not build the report: ${e.javaClass.simpleName}: ${e.message}"
            }
            main.post { if (!activity.isFinishing && !activity.isDestroyed) showDialog(activity, report) }
        }
    }

    private fun showDialog(activity: Activity, report: String) {
        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        val text = TextView(activity).apply {
            this.text = report
            setTextIsSelectable(true)
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(pad, pad, pad, pad)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.report_title)
            .setMessage(R.string.report_explainer)
            .setView(ScrollView(activity).apply { addView(text) })
            .setPositiveButton(R.string.report_open_issue) { _, _ ->
                copy(activity, report)
                openIssue(activity, report)
            }
            .setNeutralButton(R.string.report_copy) { _, _ ->
                copy(activity, report)
                Toast.makeText(activity, R.string.report_copied, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun copy(activity: Activity, report: String) {
        activity.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("SwOp diagnostics", report))
    }

    private fun openIssue(activity: Activity, report: String) {
        val withReport = issueUri(report)
        val uri = if (withReport.toString().length <= MAX_URL_LENGTH) withReport else issueUri(null)
        if (uri !== withReport) {
            Toast.makeText(activity, R.string.report_paste, Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(activity, R.string.report_copied, Toast.LENGTH_SHORT).show()
        }
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, activity.getString(R.string.report_no_browser, ISSUES_URL), Toast.LENGTH_LONG).show()
        }
    }

    /** GitHub issue forms fill a field from a query parameter named after its id. */
    private fun issueUri(report: String?): Uri =
        Uri.parse(ISSUES_URL).buildUpon()
            .appendQueryParameter("template", TEMPLATE)
            .apply { if (report != null) appendQueryParameter("diagnostics", report) }
            .build()
}
