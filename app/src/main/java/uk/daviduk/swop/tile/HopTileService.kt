package uk.daviduk.swop.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import uk.daviduk.swop.core.AppLog as Log
import android.widget.Toast
import rikka.shizuku.Shizuku
import uk.daviduk.swop.MainActivity
import uk.daviduk.swop.R
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.MobileNetworks
import uk.daviduk.swop.core.HopResult
import uk.daviduk.swop.core.HopState
import uk.daviduk.swop.core.NetworkStatus
import uk.daviduk.swop.core.OperatorStore
import uk.daviduk.swop.core.Operators
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.service.HopService

/**
 * Quick Settings tile.
 *
 * Label: the chosen SIM's current network (from [NetworkStatus]).
 * Tap: hop to the next ticked network after the current one, through [HopService]
 * (which runs [HopEngine] as a short foreground service so the hop can finish after
 * the panel closes). While a hop runs the tile shows "Hopping" and the target, then
 * the result for [RESULT_SHOW_MS]. Taps during a hop are ignored by the engine.
 *
 * If Shizuku is not running, a tap opens Mobile networks so the network can still be
 * changed by hand, and a toast points to SwOp for how to start Shizuku. If Shizuku is
 * running but SwOp lacks its permission, a tap opens SwOp to grant it.
 *
 * On a secure lock screen the tap asks for unlock first, so a stranger cannot change
 * the network from the lock screen.
 */
class HopTileService : TileService() {

    private val main = Handler(Looper.getMainLooper())
    private var listening = false
    private var waitingForBinder = false

    private val hopListener = HopEngine.Listener { state ->
        if (state is HopState.Done) {
            lastResult = state.result
            lastResultAt = SystemClock.elapsedRealtime()
            // Clear the result line once it has been on screen long enough.
            main.postDelayed(::render, RESULT_SHOW_MS + 100)
        }
        render()
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener { main.post(::render) }
    private val binderDead = Shizuku.OnBinderDeadListener { main.post(::render) }

    override fun onStartListening() {
        super.onStartListening()
        listening = true
        HopEngine.addListener(hopListener)
        // The Shizuku binder arrives a moment after a cold start, so render again then.
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        render()
    }

    override fun onStopListening() {
        listening = false
        HopEngine.removeListener(hopListener)
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        // Keep a pending binder wait: the tap should still be acted on.
        if (!waitingForBinder) main.removeCallbacksAndMessages(null)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isSecure && isLocked) {
            unlockAndRun { handleClick() }
        } else {
            handleClick()
        }
    }

    private fun handleClick() {
        if (HopEngine.isRunning) {
            Log.i(TAG, "Tap ignored: a hop is already running")
            return
        }
        if (ShizukuState.current() == ShizukuState.NOT_RUNNING && !waitingForBinder) {
            // In a cold process Shizuku's binder arrives a moment after start, so
            // pingBinder can be false at first. Wait up to BINDER_WAIT_MS before
            // deciding Shizuku is really off.
            waitingForBinder = true
            var done = false
            lateinit var listener: Shizuku.OnBinderReceivedListener
            val decide = Runnable {
                if (done) return@Runnable
                done = true
                Shizuku.removeBinderReceivedListener(listener)
                waitingForBinder = false
                act(ShizukuState.current())
            }
            listener = Shizuku.OnBinderReceivedListener { main.post(decide) }
            Shizuku.addBinderReceivedListenerSticky(listener)
            main.postDelayed(decide, BINDER_WAIT_MS)
            return
        }
        if (waitingForBinder) return
        act(ShizukuState.current())
    }

    private fun act(shizuku: ShizukuState) {
        when (shizuku) {
            ShizukuState.READY -> {
                toastResultOfNextHop()
                HopService.hopNext(this)
                render()
            }
            ShizukuState.NOT_RUNNING -> {
                // Explain how to start Shizuku, then open Mobile networks.
                Toast.makeText(this, R.string.shizuku_off_opening_settings, Toast.LENGTH_LONG).show()
                collapseInto(MobileNetworks.intent(this))
            }
            ShizukuState.TOO_OLD, ShizukuState.NO_PERMISSION -> {
                collapseInto(
                    android.content.Intent(this, MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    /**
     * Shows a toast with the outcome of the hop just started from the tile, even if the
     * panel has been closed by then (the tile's own listener stops when it closes).
     */
    private fun toastResultOfNextHop() {
        val app = applicationContext
        lateinit var once: HopEngine.Listener
        once = HopEngine.Listener { state ->
            if (state !is HopState.Done) return@Listener
            HopEngine.removeListener(once)
            val r = state.result
            val text = if (r.success && r.target != null) {
                val was = Operators.nameFor(OperatorStore(app).load(), r.beforeNumeric) ?: r.beforeName
                if (was.isNotEmpty()) app.getString(R.string.tile_toast_hopped_from, r.target.name, was)
                else app.getString(R.string.tile_toast_hopped, r.target.name)
            } else {
                r.message
            }
            Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        }
        HopEngine.addListener(once)
    }

    /** Opens [intent] and closes the panel, using the API the running Android expects. */
    private fun collapseInto(intent: android.content.Intent) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(
                    PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not open $intent", e)
            Toast.makeText(this, R.string.tile_toast_open_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun render() {
        if (!listening) return
        val tile = qsTile ?: return
        val shizuku = ShizukuState.current()
        val status = try {
            NetworkStatus.current(this)
        } catch (e: Exception) {
            Log.w(TAG, "NetworkStatus failed", e)
            null
        }
        val engine = HopEngine.state
        val recent = lastResult?.takeIf { SystemClock.elapsedRealtime() - lastResultAt < RESULT_SHOW_MS }

        val label: String
        val subtitle: String
        val state: Int
        when {
            HopEngine.isRunning && engine is HopState.Running -> {
                label = getString(R.string.tile_hopping)
                subtitle = getString(R.string.tile_hopping_to, engine.target.name)
                state = Tile.STATE_ACTIVE
            }
            HopEngine.isRunning -> {
                label = getString(R.string.tile_hopping)
                subtitle = status?.label.orEmpty()
                state = Tile.STATE_ACTIVE
            }
            shizuku == ShizukuState.NOT_RUNNING || shizuku == ShizukuState.TOO_OLD -> {
                label = status?.label ?: getString(R.string.app_name)
                subtitle = getString(R.string.tile_shizuku_off)
                state = Tile.STATE_INACTIVE
            }
            shizuku == ShizukuState.NO_PERMISSION -> {
                label = status?.label ?: getString(R.string.app_name)
                subtitle = getString(R.string.tile_needs_permission)
                state = Tile.STATE_INACTIVE
            }
            status == null -> {
                label = getString(R.string.app_name)
                subtitle = getString(R.string.tile_no_sim)
                state = Tile.STATE_INACTIVE
            }
            recent != null && !recent.success -> {
                label = status.label
                subtitle = getString(R.string.tile_failed)
                state = Tile.STATE_ACTIVE
            }
            else -> {
                // Say where a tap goes, so the tile is not a mystery cycle.
                label = status.label
                val next = Operators.next(OperatorStore(this).load(), status.numeric)
                subtitle = if (next != null) getString(R.string.tile_next, next.name) else getString(R.string.tile_tap_to_hop)
                state = Tile.STATE_ACTIVE
            }
        }

        tile.label = label
        tile.subtitle = subtitle
        tile.state = state
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_hop)
        tile.contentDescription = getString(R.string.tile_description, label, subtitle)
        tile.updateTile()
    }

    companion object {
        private const val TAG = "SwOpTile"
        private const val RESULT_SHOW_MS = 10_000L
        private const val BINDER_WAIT_MS = 3_000L

        // Kept in the process so a reopened panel still shows the last result briefly.
        @Volatile private var lastResult: HopResult? = null
        @Volatile private var lastResultAt = 0L

        /** Asks Android to refresh the tile, for example after a hop finished elsewhere. */
        fun requestUpdate(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, HopTileService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "requestListeningState failed", e)
            }
        }
    }
}
