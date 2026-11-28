package uk.daviduk.swop.quality

import android.content.Context
import android.content.res.ColorStateList
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import uk.daviduk.swop.R

/** Turns network test results into rows of text. Shared by the main screen. */
class ResultText(private val context: Context) {

    /**
     * Replaces the rows in [container] with one row per result. Each row has a strip of
     * scores (signal, ping, speed and the final score for [mode]). A score is green when
     * it is the best of the networks measured so far for that part, red when another
     * network did better, and grey while there is nothing to compare it with yet.
     */
    fun fill(container: LinearLayout, list: List<QualityResult>, best: QualityResult?, mode: RankMode) {
        container.removeAllViews()
        if (list.isEmpty()) return
        val inflater = LayoutInflater.from(context)
        val parts: List<(QualityResult) -> Double?> = listOf(
            { Assess.signalScore(it.signal) },
            { Assess.pingScore(it.latency) },
            { Assess.speedScore(it.speed) },
            { Assess.total(it, mode) },
        )
        val labels = listOf(R.string.score_signal, R.string.score_ping, R.string.score_speed, R.string.score_total)
        val chipIds = listOf(R.id.scoreSignal, R.id.scorePing, R.id.scoreSpeed, R.id.scoreTotal)
        for (r in list) {
            val row = inflater.inflate(R.layout.item_quality_result, container, false)
            row.findViewById<TextView>(R.id.resultTitle).text =
                context.getString(R.string.quality_row_title, r.name, r.numeric.ifEmpty { "?" })
            row.findViewById<View>(R.id.resultBest).visibility =
                if (best != null && best.numeric == r.numeric && list.size > 1) View.VISIBLE else View.GONE
            for (i in parts.indices) {
                val chip = row.findViewById<TextView>(chipIds[i])
                val value = if (r.hopFailed) null else parts[i](r)
                val others = list.filter { !it.hopFailed }.mapNotNull { parts[i](it) }
                val label = context.getString(labels[i])
                if (value == null) {
                    chip.text = context.getString(R.string.score_missing, label)
                    chip.backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.score_grey))
                    chip.contentDescription = context.getString(R.string.score_missing_spoken, label)
                    continue
                }
                val percent = Assess.percent(value)
                chip.text = context.getString(R.string.score_value, label, percent)
                val colour = when {
                    others.size < 2 -> R.color.score_grey
                    value >= others.max() - 0.005 -> R.color.score_green
                    else -> R.color.score_red
                }
                chip.backgroundTintList = ColorStateList.valueOf(context.getColor(colour))
                chip.contentDescription = context.getString(
                    when (colour) {
                        R.color.score_green -> R.string.score_spoken_best
                        R.color.score_red -> R.string.score_spoken_behind
                        else -> R.string.score_spoken_alone
                    },
                    label,
                    percent,
                )
            }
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
        if (r.speed?.retried == true) add(context.getString(R.string.quality_retried))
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
