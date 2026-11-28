package uk.daviduk.swop.quality

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import uk.daviduk.swop.R

/** "How scores work": explains each part of the score and the final score. Numbers come from the code. */
object ScoreHelp {

    fun show(context: Context) {
        val text = context.getString(
            R.string.score_help_text,
            Assess.FULL_SPEED_MBPS.toInt(),
        )
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.score_help_title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
