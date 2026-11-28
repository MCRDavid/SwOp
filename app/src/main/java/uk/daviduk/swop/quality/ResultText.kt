package uk.daviduk.swop.quality

import android.content.Context
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import uk.daviduk.swop.R

/** Turns network test results into rows of text. Shared by the main screen. */
class ResultText(private val context: Context) {

    /** Replaces the rows in [container] with one row per result. */
    fun fill(container: LinearLayout, list: List<QualityResult>, best: QualityResult?) {
        container.removeAllViews()
        if (list.isEmpty()) return
        val inflater = LayoutInflater.from(context)
        for (r in list) {
            val row = inflater.inflate(R.layout.item_quality_result, container, false)
            row.findViewById<TextView>(R.id.resultTitle).text =
                context.getString(R.string.quality_row_title, r.name, r.numeric.ifEmpty { "?" })
            row.findViewById<View>(R.id.resultBest).visibility =
                if (best != null && best.numeric == r.numeric && list.size > 1) View.VISIBLE else View.GONE
            row.findViewById<TextView>(R.id.resultDetail).text = describe(r)
            container.addView(row)
        }
    }

    fun describe(r: QualityResult): String = buildList {
        if (r.hopFailed) add(context.getString(R.string.quality_hop_failed_row))
        else add(context.getString(R.string.quality_row_signal, signalText(r.signal)))
        // Below 1 Mbit/s the phone figure is a placeholder, not an estimate (seen as 0.0 on One UI).
        r.signal?.estimateDownKbps?.takeIf { it >= 1000 }?.let { add(context.getString(R.string.quality_modem_estimate, QualityMath.roundMbps(it / 1000.0))) }
        r.latency?.let { l ->
            val median = l.medianMs
            val text = if (median == null) context.getString(R.string.quality_ping_failed)
            else context.getString(R.string.quality_ping_value, median.toInt(), ratingText(Assess.latency(l)))
            add(context.getString(R.string.quality_row_ping, text))
            if (median != null && l.failures > 0) {
                add(context.getString(R.string.quality_ping_partial, l.failures, l.failures + l.samplesMs.size))
            }
        }
        r.speed?.takeIf { it.failed }?.let { add(context.getString(R.string.quality_row_speed, context.getString(R.string.quality_speed_failed))) }
        r.speed?.takeIf { !it.failed }?.let { s ->
            add(
                context.getString(
                    R.string.quality_row_speed,
                    context.getString(
                        R.string.quality_speed_value,
                        QualityMath.roundMbps(s.estimateMbps),
                        ratingText(Assess.speed(s)),
                        Formatter.formatShortFileSize(context, s.bytes),
                    ),
                ),
            )
        }
        if (r.dataBytes > 0) add(context.getString(R.string.quality_row_data, Formatter.formatShortFileSize(context, r.dataBytes)))
        if (r.wifiBypassed) add(context.getString(R.string.quality_wifi_bypassed))
        r.note?.let { add(it) }
    }.joinToString("\n")

    private fun signalText(s: SignalReading?): String {
        if (s == null) return context.getString(R.string.quality_signal_unknown)
        val rating = ratingText(Assess.signal(s))
        val radio = s.radio.ifEmpty { "?" }
        return when {
            s.dbm != null -> context.getString(R.string.quality_signal_value, radio, s.dbm, rating)
            s.level >= 0 -> context.getString(R.string.quality_signal_bars, radio, s.level, rating)
            else -> context.getString(R.string.quality_signal_unknown)
        }
    }

    private fun ratingText(r: Rating) = when (r) {
        Rating.GOOD -> context.getString(R.string.quality_rating_good)
        Rating.FAIR -> context.getString(R.string.quality_rating_fair)
        Rating.POOR -> context.getString(R.string.quality_rating_poor)
        Rating.UNKNOWN -> context.getString(R.string.quality_signal_unknown)
    }
}
