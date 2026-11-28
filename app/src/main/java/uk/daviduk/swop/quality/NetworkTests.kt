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
        data class Running(val step: String, val results: List<QualityResult>) : State
        data class Done(val results: List<QualityResult>, val best: QualityResult?, val summary: String) : State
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
        val r = testOne(app, sub.subscriptionId, afterHop = false)
        val summary = when (Assess.overall(r)) {
            Rating.GOOD -> app.getString(R.string.quality_verdict_good, r.name)
            Rating.FAIR -> app.getString(R.string.quality_verdict_fair, r.name)
            Rating.POOR -> app.getString(R.string.quality_verdict_poor, r.name)
            Rating.UNKNOWN -> app.getString(R.string.quality_verdict_unknown)
        }
        return State.Done(listOf(r), null, summary)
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
        publish(State.Running(app.getString(R.string.quality_step_testing_current), results.toList()))
        results += testOne(app, subId, afterHop = false)

        var stoppedByCall = false
        for (op in others) {
            if (cancel.get()) break
            publish(State.Running(app.getString(R.string.quality_step_hopping, op.name), results.toList()))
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
            publish(State.Running(app.getString(R.string.quality_step_testing, op.name), results.toList()))
            results += testOne(app, subId, afterHop = true)
        }

        val pick = Assess.pick(results)
        val best = pick?.best
        if (stoppedByCall) return State.Done(results, best, app.getString(R.string.quality_stopped_call))

        val prefs = QualityPrefs(app)
        val target = if (prefs.switchToBest) {
            best?.let { b -> list.firstOrNull { it.numeric == b.numeric } ?: Operator(b.numeric, b.name) }
        } else {
            startOperator
        }
        var moved = true
        if (target != null && tm.networkOperator != target.numeric) {
            publish(State.Running(app.getString(R.string.quality_step_moving, target.name), results.toList()))
            moved = HopEngine.hopToNow(app, target)?.success == true
        }
        val now = tm.networkOperatorName.orEmpty().ifEmpty { tm.networkOperator.orEmpty() }
        val summary = buildString {
            append(if (pick != null) bestText(app, pick) else app.getString(R.string.quality_no_best))
            append(' ')
            append(
                if (moved) app.getString(R.string.quality_now_on, Operators.nameFor(list, tm.networkOperator) ?: now)
                else app.getString(R.string.quality_move_failed, target?.name.orEmpty()),
            )
            if (cancel.get()) append(' ').append(app.getString(R.string.quality_stopped_early))
        }
        return State.Done(results, best, summary)
    }

    private fun bestText(app: Context, p: Assess.Pick): String {
        val other = p.runnerUp?.name.orEmpty()
        val why = when (p.reason) {
            Assess.Reason.FASTEST -> if (p.runnerUp != null) app.getString(R.string.quality_why_fastest, other, p.slowerPercent)
            else app.getString(R.string.quality_why_fastest_alone)
            Assess.Reason.SIMILAR_SPEED -> app.getString(R.string.quality_why_similar, other)
            Assess.Reason.LOWEST_PING -> app.getString(R.string.quality_why_ping)
            Assess.Reason.STRONGEST_SIGNAL -> app.getString(R.string.quality_why_signal)
            Assess.Reason.ONLY_ONE -> app.getString(R.string.quality_why_only)
        }
        return app.getString(R.string.quality_best_because, p.best.name, why)
    }

    /** Measures the network [subId] is on now, at the level the user chose. */
    private fun testOne(app: Context, subId: Int, afterHop: Boolean): QualityResult {
        if (afterHop) Thread.sleep(SETTLE_MS)
        val prefs = QualityPrefs(app)
        val level = prefs.level
        val tm = Sims.telephony(app, subId)
        val numeric = tm.networkOperator.orEmpty()
        val name = Operators.nameFor(OperatorStore(app).load(), numeric)
            ?: tm.networkOperatorName.orEmpty().ifEmpty { app.getString(R.string.quality_unknown_network) }
        val signal = SignalReader.read(tm)
        val base = QualityResult(numeric, name, signal = signal)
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
            val wifi = CellularLink.wifiIsMain(app)
            val speed = if (level.downloadCapBytes > 0 && !cancel.get()) {
                val started = android.os.SystemClock.elapsedRealtime()
                try {
                    Probes.download(link.network, server.url, level.downloadCapBytes, level.downloadCapMillis, cancel)
                        .also { bytes += it.bytes + Probes.REQUEST_OVERHEAD_BYTES }
                } catch (e: Exception) {
                    Log.w(TAG, "Download failed", e)
                    bytes += Probes.REQUEST_OVERHEAD_BYTES
                    note = app.getString(R.string.quality_note_download_failed, e.message ?: e.javaClass.simpleName)
                    // A failed download must rank below a slow one, not be left out.
                    SpeedResult.failed(android.os.SystemClock.elapsedRealtime() - started)
                }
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
