package uk.daviduk.swop

import android.app.Activity
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * "About SwOp": the stacked wordmark, the tagline, the version and the licence.
 * The wordmark is decorative branding, so it carries a full spoken label for
 * screen readers ("SwOp, switch or swap operator").
 */
object AboutDialog {

    fun show(activity: Activity) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val logo = ImageView(activity).apply {
            setImageResource(R.drawable.swop_wordmark)
            adjustViewBounds = true
            contentDescription = activity.getString(R.string.about_logo_description)
        }
        val body = TextView(activity).apply {
            text = activity.getString(
                R.string.about_body,
                activity.getString(R.string.main_tagline),
                BuildConfig.VERSION_NAME,
            )
            setTextIsSelectable(true)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(8))
            addView(logo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(body)
        }

        MaterialAlertDialogBuilder(activity)
            .setView(content)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
