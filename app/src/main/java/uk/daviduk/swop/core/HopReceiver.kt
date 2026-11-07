package uk.daviduk.swop.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/**
 * Shared hop trigger for the home screen widget and launcher shortcuts:
 * a PendingIntent to this receiver starts a hop without opening the app.
 *
 * The hop itself runs in [HopEngine]. goAsync keeps the process in the foreground
 * for up to about 9 seconds, which covers a normal hop (3 to 5 s on the test phone).
 * Uncertain: a slow hop (up to the 30 s timeout) may outlive that window, and Android
 * could in theory kill the process before it returns to automatic. If that shows up
 * in testing, move the hop into a short foreground service.
 */
class HopReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val started = when (intent.action) {
            ACTION_HOP_NEXT -> HopEngine.hopNext(app)
            ACTION_HOP_TO -> {
                val numeric = intent.getStringExtra(EXTRA_NUMERIC)
                val target = OperatorStore(app).load().firstOrNull { it.numeric == numeric }
                target != null && HopEngine.hopTo(app, target)
            }
            else -> false
        }
        if (!started) return

        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        var finished = false
        lateinit var listener: HopEngine.Listener
        val finish = Runnable {
            if (!finished) {
                finished = true
                HopEngine.removeListener(listener)
                pending.finish()
            }
        }
        listener = HopEngine.Listener { state -> if (state is HopState.Done) finish.run() }
        HopEngine.addListener(listener)
        main.postDelayed(finish, ASYNC_LIMIT_MS)
    }

    companion object {
        const val ACTION_HOP_NEXT = "uk.daviduk.swop.action.HOP_NEXT"
        const val ACTION_HOP_TO = "uk.daviduk.swop.action.HOP_TO"
        const val EXTRA_NUMERIC = "numeric"
        private const val ASYNC_LIMIT_MS = 9_000L

        fun hopNextIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, HopReceiver::class.java).setAction(ACTION_HOP_NEXT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun hopToIntent(context: Context, numeric: String): PendingIntent = PendingIntent.getBroadcast(
            context, numeric.hashCode(),
            Intent(context, HopReceiver::class.java).setAction(ACTION_HOP_TO).putExtra(EXTRA_NUMERIC, numeric),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
