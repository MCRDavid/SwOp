package uk.daviduk.swop.quality

import android.content.Context
import android.os.Handler
import android.os.Looper
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog as Log
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.HopFailure
import uk.daviduk.swop.core.Operator
import uk.daviduk.swop.core.OperatorStore
import uk.daviduk.swop.core.Operators
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.core.Sims
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs network quality tests on the chosen SIM:
 *
 * - [checkCurrent] measures the network the SIM is on now and says whether a hop
 *   looks worth trying. It needs no Shizuku, so it still works when Shizuku has stopped.
 * - [compare] measures the current network, then hops through every other ticked
 *   network with [HopEngine] and measures each, then moves to the best one (or back
 *   to the starting one, a setting). Needs Shizuku.
 *
 * What is measured follows [QualityPrefs.level]. Signal costs no data. Ping and
 * speed need the chosen SIM to be the mobile data SIM and a test server chosen by the
 * user; otherwise SwOp falls back to signal only for that network and says why.
 *
 * Every hop returns to automatic selection (the hop setting), so if the process is
 * killed mid-comparison the SIM is left on a working network in automatic mode.
 * Listeners are called on the main thread.
 */
object NetworkTests {

    private const val TAG = "SwOpTests"
    private const val LINK_TIMEOUT_MS = 15_000L
    /** Wait after a hop before measuring, so the new network can settle. */
    private const val SETTLE_MS = 3_000L

    sealed interface State {
        data object Idle : State
        /** [results] includes the network being measured, filled in part by part. */
        data class Running(val step: String, val results: List<QualityResult>, val mode: RankMode = RankMode.DEFAULT) : State
        data class Done(
            val results: List<QualityResult>,
            val best: QualityResult?,
            val summary: String,
            val mode: RankMode = RankMode.DEFAULT,
        ) : State
    }

    fun interface Listener {
        fun onTestState(state: State)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val cancel = AtomicBoolean(false)
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var state: State = State.Idle
        private set

    val isRunning: Boolean get() = busy.get()

    fun addListener(l: Listener) = listeners.add(l)
    fun removeListener(l: Listener) = listeners.remove(l)

    /** Asks a running test to stop after the current step. */
    fun stop() = cancel.set(true)

    fun checkCurrent(context: Context): Boolean = launch(context) { app -> runCheck(app) }

    fun compare(context: Context): Boolean = launch(context) { app -> runCompare(app) }

    private fun launch(context: Context, body: (Context) -> State.Done): Boolean {
        val app = context.applicationContext
        if (HopEngine.isRunning || !busy.compareAndSet(false, true)) return false
        cancel.set(false)
        executor.execute {
            val done = try {
                body(app)
            } catch (e: Throwable) {
                Log.e(TAG, "Test crashed", e)
                State.Done(emptyList(), null, app.getString(R.string.quality_failed, e.message ?: e.javaClass.simpleName))
            }
            Log.i(TAG, "Done: ${done.summary}")
            busy.set(false)
            publish(done)
        }
        return true
    }

    private fun runCheck(app: Context): State.Done {
        val sub = Sims.chosen(app) ?: return State.Done(emptyList(), null, app.getString(R.string.quality_no_sim))
        publish(State.Running(app.getString(R.string.quality_step_testing_current), emptyList()))
        val step = app.getString(R.string.quality_step_testing_current)
        val r = testOne(app, sub.subscriptionId, afterHop = false) { partial ->
            publish(State.Running(step, listOf(partial), QualityPrefs(app).rankMode))
        }
        val summary = when (Assess.overall(r)) {
            Rating.GOOD -> app.getString(R.string.quality_verdict_good, r.name)
            Rating.FAIR -> app.getString(R.string.quality_verdict_fair, r.name)
            Rating.POOR -> app.getString(R.string.quality_verdict_poor, r.name)
            Rating.UNKNOWN -> app.getString(R.string.quality_verdict_unknown)
        }
        return State.Done(listOf(r), null, summary, QualityPrefs(app).rankMode)
    }

    private fun runCompare(app: Context): State.Done {
        if (ShizukuState.current() != ShizukuState.READY) {
            return State.Done(emptyList(), null, app.getString(R.string.quality_needs_shizuku))
        }
        val sub = Sims.chosen(app) ?: return State.Done(emptyList(), null, app.getString(R.string.quality_no_sim))
        val subId = sub.subscriptionId
        val tm = Sims.telephony(app, subId)
        val list = OperatorStore(app).load()
        val startNumeric = tm.networkOperator.orEmpty()
        val startOperator = list.firstOrNull { it.numeric == startNumeric }
            ?: startNumeric.takeIf { Operators.isValidNumeric(it) }?.let { Operator(it, tm.networkOperatorName.orEmpty().ifEmpty { it }) }
        val others = list.filter { it.enabled && it.numeric != startNumeric }
        if (others.isEmpty()) return State.Done(emptyList(), null, app.getString(R.string.quality_nothing_to_compare))

        val results = mutableListOf<QualityResult>()
        val mode = QualityPrefs(app).rankMode
        val firstStep = app.getString(R.string.quality_step_testing_current)
        publish(State.Running(firstStep, results.toList(), mode))
        results += testOne(app, subId, afterHop = false) { partial -> publish(State.Running(firstStep, results + partial, mode)) }

        var stoppedByCall = false
        for (op in others) {
            if (cancel.get()) break
            publish(State.Running(app.getString(R.string.quality_step_hopping, op.name), results.toList(), mode))
            val hop = HopEngine.hopToNow(app, op)
                ?: return State.Done(results, null, app.getString(R.string.quality_hop_busy))
            if (!hop.success) {
                results += QualityResult(op.numeric, op.name, hopFailed = true, note = hop.message)
                if (hop.failure == HopFailure.IN_CALL || hop.failure == HopFailure.SHIZUKU_NOT_RUNNING ||
                    hop.failure == HopFailure.SHIZUKU_NO_PERMISSION
                ) {
                    stoppedByCall = hop.failure == HopFailure.IN_CALL
                    break
                }
                continue
            }
            val step = app.getString(R.string.quality_step_testing, op.name)
            publish(State.Running(step, results.toList(), mode))
            results += testOne(app, subId, afterHop = true) { partial -> publish(State.Running(step, results + partial, mode)) }
        }

        val pick = Assess.pick(results, mode)
        val best = pick?.best
        if (stoppedByCall) return State.Done(results, best, app.getString(R.string.quality_stopped_call), mode)

        val prefs = QualityPrefs(app)
        val target = if (prefs.switchToBest) {
            best?.let { b -> list.firstOrNull { it.numeric == b.numeric } ?: Operator(b.numeric, b.name) }
        } else {
            startOperator
        }
        var moved = true
        if (target != null && tm.networkOperator != target.numeric) {
            publish(State.Running(app.getString(R.string.quality_step_moving, target.name), results.toList(), mode))
            moved = HopEngine.hopToNow(app, target)?.success == true
        }
        val now = tm.networkOperatorName.orEmpty().ifEmpty { tm.networkOperator.orEmpty() }
        val summary = buildString {
            append(if (pick != null) bestText(app, pick, mode) else app.getString(R.string.quality_no_best))
            append(' ')
            append(
                if (moved) app.getString(R.string.quality_now_on, Operators.nameFor(list, tm.networkOperator) ?: now)
                else app.getString(R.string.quality_move_failed, target?.name.orEmpty()),
            )
            if (cancel.get()) append(' ').append(app.getString(R.string.quality_stopped_early))
        }
        return State.Done(results, best, summary, mode)
    }

    private fun bestText(app: Context, p: Assess.Pick, mode: RankMode): String {
        val modeName = app.getString(
            when (mode) {
                RankMode.SPEED_FIRST -> R.string.rank_speed_first
                RankMode.BALANCED -> R.string.rank_balanced
                RankMode.SIGNAL_FIRST -> R.string.rank_signal_first
            },
        )
        val runnerUp = p.runnerUp
        val runnerScore = p.runnerUpScore
        return if (runnerUp != null && runnerScore != null) {
            app.getString(R.string.quality_best_scored, p.best.name, Assess.percent(p.bestScore), runnerUp.name, Assess.percent(runnerScore), modeName)
        } else {
            app.getString(R.string.quality_best_alone, p.best.name, Assess.percent(p.bestScore), modeName)
        }
    }

    /** Measures the network [subId] is on now, at the level the user chose. */
    private fun testOne(
        app: Context,
        subId: Int,
        afterHop: Boolean,
        onPartial: (QualityResult) -> Unit = {},
    ): QualityResult {
        if (afterHop) Thread.sleep(SETTLE_MS)
        val prefs = QualityPrefs(app)
        val level = prefs.level
        val tm = Sims.telephony(app, subId)
        val numeric = tm.networkOperator.orEmpty()
        val name = Operators.nameFor(OperatorStore(app).load(), numeric)
            ?: tm.networkOperatorName.orEmpty().ifEmpty { app.getString(R.string.quality_unknown_network) }
        val signal = SignalReader.read(tm)
        val base = QualityResult(numeric, name, signal = signal)
        onPartial(base)
        if (!level.usesData) return base

        val server = ServerUrl.parse(prefs.serverUrl) as? ServerUrl.Parsed.Ok
            ?: return base.copy(note = app.getString(R.string.quality_note_no_server))
        val ds = DataSim.status(app, subId)
        if (!ds.isDataSim) {
            return base.copy(
                note = app.getString(
                    R.string.quality_note_not_data_sim,
                    ds.dataSimName ?: app.getString(R.string.quality_another_sim),
                ),
            )
        }
        if (!ds.dataOn) return base.copy(note = app.getString(R.string.quality_note_data_off))

        val link = CellularLink.open(app, subId, LINK_TIMEOUT_MS)
            ?: return base.copy(note = app.getString(R.string.quality_note_no_link, LINK_TIMEOUT_MS / 1000))
        link.use {
            val withEstimate = signal?.copy(estimateDownKbps = link.downstreamKbps())
            var bytes = 0L
            var note: String? = null
            val latency = if (level.pings > 0 && !cancel.get()) {
                Probes.latency(link.network, server.host, server.port, level.pings, cancel).also {
                    bytes += (it.samplesMs.size + it.failures) * Probes.CONNECT_COST_BYTES
                }
            } else {
                null
            }
            onPartial(base.copy(signal = withEstimate, latency = latency))
            val wifi = CellularLink.wifiIsMain(app)
            val speed = if (level.downloadCapBytes > 0 && !cancel.get()) {
                // Unstable connections may need a second try, and that may still be the best
                // network in the area, so try once more and keep the better result.
                var best: SpeedResult? = null
                var lastError: Exception? = null
                for (attempt in 1..2) {
                    if (cancel.get()) break
                    val started = android.os.SystemClock.elapsedRealtime()
                    val r = try {
                        Probes.download(link.network, server.url, level.downloadCapBytes, level.downloadCapMillis, cancel)
                            .also { bytes += it.bytes + Probes.REQUEST_OVERHEAD_BYTES }
                    } catch (e: Exception) {
                        Log.w(TAG, "Download try $attempt failed", e)
                        bytes += Probes.REQUEST_OVERHEAD_BYTES
                        lastError = e
                        SpeedResult.failed(android.os.SystemClock.elapsedRealtime() - started)
                    }
                    val previous = best
                    best = if (previous == null || r.estimateMbps > previous.estimateMbps) r else previous
                    val slowStart = (r.timeToFirstByteMs ?: 0) >= Probes.SLOW_START_MS
                    if (!r.failed && !slowStart) break
                    if (attempt == 1) Log.i(TAG, if (r.failed) "Retrying the download" else "Slow start (${r.timeToFirstByteMs} ms), retrying the download")
                    if (attempt == 2) best = best?.copy(retried = true)
                }
                val error = lastError
                if (best?.failed == true && error != null) {
                    note = app.getString(R.string.quality_note_download_failed, error.message ?: error.javaClass.simpleName)
                }
                best
            } else {
                null
            }
            prefs.addUsage(bytes)
            return QualityResult(numeric, name, withEstimate, latency, speed, bytes, note, wifiBypassed = wifi)
        }
    }

    private fun publish(newState: State) {
        state = newState
        main.post { listeners.forEach { it.onTestState(newState) } }
    }
}
