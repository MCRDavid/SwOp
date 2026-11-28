package uk.daviduk.swop.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.TelecomManager
import uk.daviduk.swop.core.AppLog as Log
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Why a hop did not happen or did not finish. */
enum class HopFailure {
    SHIZUKU_NOT_RUNNING,
    SHIZUKU_NO_PERMISSION,
    NO_PHONE_PERMISSION,
    NO_SIM,
    IN_CALL,
    NO_TARGET,
    REJECTED,
    TIMEOUT,
    ERROR,
}

/**
 * Outcome of one hop, with enough detail for the tile, the log on screen and a
 * future hop history.
 */
data class HopResult(
    val target: Operator?,
    val subId: Int,
    val beforeNumeric: String,
    val beforeName: String,
    val afterNumeric: String,
    val afterName: String,
    val returnedToAutomatic: Boolean,
    val startedAtMillis: Long,
    val durationMillis: Long,
    val failure: HopFailure?,
    /** Short British English message for a toast or the tile subtitle. */
    val message: String,
    /** Exception text, if any, for the log. */
    val detail: String? = null,
) {
    val success: Boolean get() = failure == null
}

sealed interface HopState {
    data object Idle : HopState
    data class Running(val target: Operator, val subId: Int) : HopState
    data class Done(val result: HopResult) : HopState
}

/**
 * Hops the chosen SIM to another network through Shizuku:
 *
 * 1. Refuse if Shizuku or the phone permission is missing, there is no SIM, or a call
 *    is in progress on any SIM.
 * 2. setNetworkSelectionModeManual(subId, target, persist = false). On the test phone
 *    this call blocks until the modem has registered (about 3 to 5 s).
 * 3. Wait until the SIM reports the target network code, up to the configured timeout.
 * 4. Return to automatic selection (setting, default on). After a failure, always
 *    return to automatic so the phone is never left stuck in manual mode.
 *
 * Only one hop runs at a time; requests while one is running are ignored, which also
 * covers double taps on the tile. Listeners are called on the main thread.
 *
 * Caveat: a binder call cannot be cancelled. If the modem takes longer than the
 * timeout to answer step 2 (for example with no coverage of the target), the hop
 * lasts as long as that call does. Not yet seen on the test phone.
 */
object HopEngine {

    private const val TAG = "SwOpHop"
    private const val POLL_MS = 500L

    fun interface Listener {
        fun onHopState(state: HopState)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var state: HopState = HopState.Idle
        private set

    val isRunning: Boolean get() = busy.get()

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    /**
     * Hops the chosen SIM to the next ticked operator after its current network.
     * Returns false if a hop is already running (the request is ignored).
     */
    fun hopNext(context: Context): Boolean {
        val app = context.applicationContext
        return start(app) {
            val sub = Sims.chosen(app)
            val current = sub?.let { Sims.telephony(app, it.subscriptionId).networkOperator }
            Operators.next(OperatorStore(app).load(), current)
        }
    }

    /** Hops the chosen SIM to [target]. Returns false if a hop is already running. */
    fun hopTo(context: Context, target: Operator): Boolean {
        val app = context.applicationContext
        return start(app) { target }
    }

    /**
     * Puts the chosen SIM back to automatic network selection.
     * Returns false if a hop is running.
     */
    fun returnToAutomatic(context: Context, done: (Throwable?) -> Unit = {}): Boolean {
        val app = context.applicationContext
        if (!busy.compareAndSet(false, true)) return false
        executor.execute {
            val error = try {
                val sub = Sims.chosen(app) ?: error("No active SIM")
                PhoneService.selectAutomatic(sub.subscriptionId)
                null
            } catch (e: Throwable) {
                Log.w(TAG, "setNetworkSelectionModeAutomatic failed", e)
                e
            }
            busy.set(false)
            main.post { done(error) }
        }
        return true
    }

    /**
     * Hops the chosen SIM to [target] on the calling thread and returns the result,
     * for the network comparison, which runs its own background thread. Never call
     * it on the main thread. Returns null if a hop is already running.
     */
    fun hopToNow(context: Context, target: Operator): HopResult? {
        val app = context.applicationContext
        if (!busy.compareAndSet(false, true)) {
            Log.i(TAG, "Hop ignored: one is already running")
            return null
        }
        return runAndFinish(app) { target }
    }

    private fun start(app: Context, pickTarget: () -> Operator?): Boolean {
        if (!busy.compareAndSet(false, true)) {
            Log.i(TAG, "Hop ignored: one is already running")
            return false
        }
        executor.execute { runAndFinish(app, pickTarget) }
        return true
    }

    /** Runs one hop, records it and clears [busy]. The caller must have set [busy]. */
    private fun runAndFinish(app: Context, pickTarget: () -> Operator?): HopResult {
        val result = try {
            run(app, pickTarget)
        } catch (e: Throwable) {
            Log.e(TAG, "Hop crashed", e)
            failed(null, -1, "", "", System.currentTimeMillis(), SystemClock.elapsedRealtime(), HopFailure.ERROR, "Swap failed: ${e.message}", e.toString(), false)
        }
        Log.i(TAG, "Hop result: $result")
        try {
            HopLog.record(app, result)
        } catch (e: Throwable) {
            Log.w(TAG, "Could not record the hop", e)
        }
        busy.set(false)
        publish(HopState.Done(result))
        return result
    }

    private fun run(app: Context, pickTarget: () -> Operator?): HopResult {
        val wallStart = System.currentTimeMillis()
        val start = SystemClock.elapsedRealtime()

        when (ShizukuState.current()) {
            ShizukuState.NOT_RUNNING, ShizukuState.TOO_OLD ->
                return failed(null, -1, "", "", wallStart, start, HopFailure.SHIZUKU_NOT_RUNNING, "Shizuku is not running.")
            ShizukuState.NO_PERMISSION ->
                return failed(null, -1, "", "", wallStart, start, HopFailure.SHIZUKU_NO_PERMISSION, "SwOp needs Shizuku permission.")
            ShizukuState.READY -> Unit
        }
        if (!Sims.hasPermission(app)) {
            return failed(null, -1, "", "", wallStart, start, HopFailure.NO_PHONE_PERMISSION, "SwOp needs the phone permission.")
        }
        val sub = Sims.chosen(app)
            ?: return failed(null, -1, "", "", wallStart, start, HopFailure.NO_SIM, "No active SIM.")
        val subId = sub.subscriptionId
        val tm = Sims.telephony(app, subId)
        val beforeNumeric = tm.networkOperator.orEmpty()
        val beforeName = tm.networkOperatorName.orEmpty()

        if (inCall(app)) {
            return failed(null, subId, beforeNumeric, beforeName, wallStart, start, HopFailure.IN_CALL, "Not swapping during a call.")
        }
        val target = pickTarget()
            ?: return failed(null, subId, beforeNumeric, beforeName, wallStart, start, HopFailure.NO_TARGET, "No other ticked network to swap to.")

        publish(HopState.Running(target, subId))
        Log.i(TAG, "Hop to ${target.name} (${target.numeric}) on subId $subId, slot ${Sims.slotLabel(sub)}, from $beforeName ($beforeNumeric)")

        val prefs = Prefs(app)
        val timeoutMs = prefs.registrationTimeoutSeconds * 1000L

        val accepted = try {
            PhoneService.selectManual(subId, target.numeric, target.name)
        } catch (e: Throwable) {
            Log.w(TAG, "setNetworkSelectionModeManual threw", e)
            val auto = backToAutomatic(subId)
            return failed(target, subId, beforeNumeric, beforeName, wallStart, start, HopFailure.ERROR, "Could not select ${target.name}.", e.toString(), auto, tm)
        }
        Log.i(TAG, "setNetworkSelectionModeManual returned $accepted after ${SystemClock.elapsedRealtime() - start} ms")
        if (!accepted) {
            val auto = backToAutomatic(subId)
            return failed(target, subId, beforeNumeric, beforeName, wallStart, start, HopFailure.REJECTED, "${target.name} refused the request.", null, auto, tm)
        }

        val deadline = start + timeoutMs
        while (tm.networkOperator != target.numeric && SystemClock.elapsedRealtime() < deadline) {
            Thread.sleep(POLL_MS)
        }
        if (tm.networkOperator != target.numeric) {
            val auto = backToAutomatic(subId)
            return failed(target, subId, beforeNumeric, beforeName, wallStart, start, HopFailure.TIMEOUT,
                "No signal from ${target.name} after ${prefs.registrationTimeoutSeconds} s.", null, auto, tm)
        }

        val wantAuto = prefs.returnToAutomatic
        val auto = if (wantAuto) backToAutomatic(subId) else false
        return HopResult(
            target = target,
            subId = subId,
            beforeNumeric = beforeNumeric,
            beforeName = beforeName,
            afterNumeric = tm.networkOperator.orEmpty(),
            afterName = tm.networkOperatorName.orEmpty(),
            returnedToAutomatic = auto,
            startedAtMillis = wallStart,
            durationMillis = SystemClock.elapsedRealtime() - start,
            failure = null,
            // The hop worked, but if Shizuku stopped before the last step the SIM is
            // still in manual mode and cannot fall back when coverage drops. Say so.
            message = if (wantAuto && !auto) {
                "Now on ${target.name}, but could not return to automatic."
            } else {
                "Now on ${target.name}."
            },
        )
    }

    private fun backToAutomatic(subId: Int): Boolean = try {
        PhoneService.selectAutomatic(subId)
        true
    } catch (e: Throwable) {
        Log.w(TAG, "setNetworkSelectionModeAutomatic failed", e)
        false
    }

    private fun inCall(app: Context): Boolean = try {
        app.getSystemService(TelecomManager::class.java).isInCall
    } catch (e: SecurityException) {
        // Treat "cannot tell" as "maybe in a call": hopping mid-call would drop it.
        true
    }

    private fun failed(
        target: Operator?,
        subId: Int,
        beforeNumeric: String,
        beforeName: String,
        wallStart: Long,
        start: Long,
        failure: HopFailure,
        message: String,
        detail: String? = null,
        returnedToAutomatic: Boolean = false,
        tm: android.telephony.TelephonyManager? = null,
    ) = HopResult(
        target = target,
        subId = subId,
        beforeNumeric = beforeNumeric,
        beforeName = beforeName,
        afterNumeric = tm?.networkOperator.orEmpty(),
        afterName = tm?.networkOperatorName.orEmpty(),
        returnedToAutomatic = returnedToAutomatic,
        startedAtMillis = wallStart,
        durationMillis = SystemClock.elapsedRealtime() - start,
        failure = failure,
        message = message,
        detail = detail,
    )

    private fun publish(newState: HopState) {
        state = newState
        main.post { listeners.forEach { it.onHopState(newState) } }
    }
}
