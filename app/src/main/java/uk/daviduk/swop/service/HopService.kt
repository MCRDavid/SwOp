package uk.daviduk.swop.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import uk.daviduk.swop.core.AppLog as Log
import uk.daviduk.swop.R
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.HopState
import uk.daviduk.swop.core.OperatorStore
import uk.daviduk.swop.core.Prefs
import uk.daviduk.swop.tile.HopTileService

/**
 * Runs one hop as a short foreground service, so Android keeps the app process alive
 * until [HopEngine] has finished and returned the SIM to automatic. Without this, a hop
 * started from the tile could in theory be cut off if the panel closes and the process
 * is killed, leaving the SIM in manual mode.
 *
 * Android 14 and later: type shortService (no extra permission, about 3 minutes
 * allowed, far more than a hop needs). Earlier versions: a plain foreground service.
 *
 * Uncertain, needs testing on the phone: Android 12 and later can refuse to start a
 * foreground service from the background. A tile tap should count as the user
 * interacting with the app, but this is not documented for tiles. If Android refuses,
 * [hopNext] falls back to running the hop in the process directly, as before, and logs
 * "Foreground service refused".
 *
 * The widget can use this too: call [hopNext] or [hopTo] instead of HopEngine.
 */
class HopService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var listener: HopEngine.Listener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()

        if (listener == null) {
            val l = HopEngine.Listener { state ->
                if (state is HopState.Done) finish()
            }
            listener = l
            HopEngine.addListener(l)
        }

        val started = when (intent?.action) {
            ACTION_HOP_TO -> {
                val numeric = intent.getStringExtra(EXTRA_NUMERIC)
                val target = OperatorStore(this).load().firstOrNull { it.numeric == numeric }
                target != null && HopEngine.hopTo(this, target)
            }
            else -> HopEngine.hopNext(this)
        }
        if (!started && !HopEngine.isRunning) {
            // Nothing to wait for (bad target, or a hop that already finished).
            finish()
            return START_NOT_STICKY
        }

        // Safety net in case the Done event is missed: the timeout plus margin for the
        // blocking manual selection call.
        main.removeCallbacksAndMessages(null)
        main.postDelayed(::finish, Prefs(this).registrationTimeoutSeconds * 1000L + SAFETY_MARGIN_MS)
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.hop_channel_name), NotificationManager.IMPORTANCE_LOW)
                    .apply { description = getString(R.string.hop_channel_description) },
            )
        }
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_hop)
            .setContentTitle(getString(R.string.hop_notification_title))
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setProgress(0, 0, true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun finish() {
        main.removeCallbacksAndMessages(null)
        listener?.let { HopEngine.removeListener(it) }
        listener = null
        HopTileService.requestUpdate(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 14: called if the short service runs too long. Must stop or the app is killed. */
    @Deprecated("Replaced by the two argument version on Android 15")
    override fun onTimeout(startId: Int) {
        Log.w(TAG, "Short service timed out")
        finish()
    }

    /** Android 15 and later: as above. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Short service timed out")
        finish()
    }

    override fun onDestroy() {
        listener?.let { HopEngine.removeListener(it) }
        listener = null
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SwOpHopService"
        private const val CHANNEL_ID = "hop"
        private const val NOTIFICATION_ID = 1
        private const val SAFETY_MARGIN_MS = 30_000L
        const val ACTION_HOP_NEXT = "uk.daviduk.swop.service.HOP_NEXT"
        const val ACTION_HOP_TO = "uk.daviduk.swop.service.HOP_TO"
        const val EXTRA_NUMERIC = "numeric"

        /** Hops to the next ticked network. Returns false if a hop is already running. */
        fun hopNext(context: Context): Boolean =
            start(context, Intent(context, HopService::class.java).setAction(ACTION_HOP_NEXT)) {
                HopEngine.hopNext(context)
            }

        /** Hops to the listed network with code [numeric]. Returns false if a hop is running. */
        fun hopTo(context: Context, numeric: String): Boolean =
            start(context, Intent(context, HopService::class.java).setAction(ACTION_HOP_TO).putExtra(EXTRA_NUMERIC, numeric)) {
                val target = OperatorStore(context).load().firstOrNull { it.numeric == numeric }
                target != null && HopEngine.hopTo(context, target)
            }

        private fun start(context: Context, intent: Intent, fallback: () -> Boolean): Boolean {
            if (HopEngine.isRunning) return false
            return try {
                context.startForegroundService(intent)
                true
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (Android 12+) is an
                // IllegalStateException. Run the hop in the process instead.
                Log.w(TAG, "Foreground service refused, hopping without it", e)
                fallback()
            } catch (e: SecurityException) {
                Log.w(TAG, "Foreground service refused, hopping without it", e)
                fallback()
            }
        }
    }
}
