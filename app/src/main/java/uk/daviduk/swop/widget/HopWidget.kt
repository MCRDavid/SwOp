package uk.daviduk.swop.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import uk.daviduk.swop.core.AppLog as Log
import android.view.View
import android.widget.RemoteViews
import rikka.shizuku.Shizuku
import uk.daviduk.swop.MainActivity
import uk.daviduk.swop.R
import uk.daviduk.swop.core.HopEngine
import uk.daviduk.swop.core.HopResult
import uk.daviduk.swop.core.HopState
import uk.daviduk.swop.core.NetworkStatus
import uk.daviduk.swop.core.OperatorStore
import uk.daviduk.swop.core.Operators
import uk.daviduk.swop.core.ShizukuState
import uk.daviduk.swop.core.Sims
import uk.daviduk.swop.service.HopService
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Home screen widget: shows the chosen SIM's network and signal, and hops to the next
 * ticked network when tapped, like the Quick Settings tile.
 *
 * Taps come back here as a broadcast rather than going straight to the shared
 * HopReceiver, for two reasons:
 *
 * 1. A tap can start a cold process. Shizuku hands its binder to a new process a moment
 *    after it starts, so a hop started straight away could wrongly report that Shizuku
 *    is not running. We wait up to [BINDER_WAIT_MS] for the binder first.
 * 2. The hop then runs in [HopService], a short foreground service. Android 12 and later
 *    let an app start one when the user taps its widget; unverified on One UI. If the
 *    start is refused, HopService hops in the process instead, and goAsync (up to
 *    [ASYNC_LIMIT_MS], under the 60 second AOSP limit for background broadcasts such as
 *    widget clicks) keeps the process alive for a normal hop.
 *
 * When Shizuku is not ready (not running, too old, or no permission) a tap opens SwOp
 * instead, where the main screen explains the problem and offers "Open Shizuku" and
 * "Mobile networks". The widget cannot know Shizuku stopped while SwOp's process was
 * not running, so a tap on a stale "Tap to hop" also checks first and opens SwOp.
 *
 * The widget redraws itself on every hop state change (from any source, including the
 * main screen and the tile), when Shizuku starts or stops, on the refresh button, and
 * every 30 minutes. It does not watch the network in the background, so a change made
 * by the phone on its own shows up on the next redraw.
 */
class HopWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext
        install(app)
        val pending = goAsync()
        whenShizukuSettled {
            render(app)
            pending.finish()
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            ACTION_HOP -> hop(app)
            ACTION_REFRESH -> {
                install(app)
                val pending = goAsync()
                whenShizukuSettled {
                    render(app)
                    pending.finish()
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    private fun hop(app: Context) {
        install(app)
        // Double taps: the engine ignores requests while a hop runs, but checking here
        // too avoids redrawing "Starting hop" over the running hop.
        if (HopEngine.isRunning) {
            Log.i(TAG, "Widget tap ignored: a hop is already running")
            return
        }
        render(app, starting = true)

        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        lateinit var listener: HopEngine.Listener
        val finish = Runnable {
            if (finished.compareAndSet(false, true)) {
                HopEngine.removeListener(listener)
                main.removeCallbacksAndMessages(TOKEN)
                pending.finish()
            }
        }
        listener = HopEngine.Listener { state -> if (state is HopState.Done) finish.run() }
        main.postAtTime(finish, TOKEN, android.os.SystemClock.uptimeMillis() + ASYNC_LIMIT_MS)

        whenShizukuSettled {
            if (ShizukuState.current() != ShizukuState.READY) {
                // Shizuku stopped since the widget was last drawn. A hop would only
                // fail, so show the real state and open SwOp, which has the buttons to
                // fix it. Unverified on One UI: Android may block opening a screen
                // from a widget broadcast. If so, the redrawn widget says what to do
                // and the next tap opens SwOp directly.
                Log.i(TAG, "Widget tap: Shizuku is not ready, opening SwOp")
                render(app)
                try {
                    app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    Log.w(TAG, "Could not open SwOp from the widget", e)
                }
                finish.run()
                return@whenShizukuSettled
            }
            HopEngine.addListener(listener)
            // Through the tile's short foreground service, so the process lives until the
            // SIM is back on automatic. It falls back to an in-process hop if Android
            // refuses the start.
            if (!HopService.hopNext(app)) {
                // Another hop started between the check above and now.
                finish.run()
                render(app)
            }
        }
    }

    companion object {
        private const val TAG = "SwOpWidget"
        const val ACTION_HOP = "uk.daviduk.swop.widget.action.HOP"
        const val ACTION_REFRESH = "uk.daviduk.swop.widget.action.REFRESH"

        /** How long to wait for Shizuku's binder in a freshly started process. */
        private const val BINDER_WAIT_MS = 3_000L

        /** Safely under the 60 second AOSP background broadcast limit. */
        private const val ASYNC_LIMIT_MS = 50_000L

        private const val PREFS = "swop_widget"
        private const val KEY_LAST_MESSAGE = "last_message"
        private const val KEY_LAST_SUCCESS = "last_success"
        private const val KEY_LAST_TIME = "last_time"

        private val TOKEN = Any()
        private val installed = AtomicBoolean(false)

        /**
         * Registers process wide listeners so the widget follows hops started anywhere
         * in the app. Safe to call many times. Called from the Application and from
         * every widget broadcast.
         */
        fun install(context: Context) {
            if (!installed.compareAndSet(false, true)) return
            val app = context.applicationContext
            HopEngine.addListener { state ->
                if (state is HopState.Done) saveLast(app, state.result)
                if (hasWidgets(app)) render(app, state)
            }
            val redraw = { if (hasWidgets(app)) render(app) }
            Shizuku.addBinderReceivedListener({ redraw() }, Handler(Looper.getMainLooper()))
            Shizuku.addBinderDeadListener({ redraw() }, Handler(Looper.getMainLooper()))
        }

        /** Redraws every SwOp widget. Cheap when there are none. */
        fun updateAll(context: Context) {
            val app = context.applicationContext
            if (hasWidgets(app)) render(app)
        }

        private fun hasWidgets(app: Context): Boolean =
            AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, HopWidget::class.java)).isNotEmpty()

        /** Runs [block] on the main thread once Shizuku's binder is here, or after [BINDER_WAIT_MS]. */
        private fun whenShizukuSettled(block: () -> Unit) {
            val main = Handler(Looper.getMainLooper())
            val alive = try {
                Shizuku.pingBinder()
            } catch (e: Throwable) {
                false
            }
            if (alive) {
                main.post(block)
                return
            }
            val done = AtomicBoolean(false)
            lateinit var listener: Shizuku.OnBinderReceivedListener
            val once = {
                if (done.compareAndSet(false, true)) {
                    Shizuku.removeBinderReceivedListener(listener)
                    block()
                }
            }
            listener = Shizuku.OnBinderReceivedListener { main.post(once) }
            Shizuku.addBinderReceivedListenerSticky(listener, main)
            main.postDelayed(once, BINDER_WAIT_MS)
        }

        private fun saveLast(app: Context, result: HopResult) {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_MESSAGE, result.message)
                .putBoolean(KEY_LAST_SUCCESS, result.success)
                .putLong(KEY_LAST_TIME, result.startedAtMillis)
                .apply()
        }

        private fun render(app: Context, state: HopState = HopEngine.state, starting: Boolean = false) {
            val views = try {
                build(app, state, starting)
            } catch (e: Throwable) {
                // Never let a drawing problem crash the receiver; log it for the maintainer.
                Log.e(TAG, "Widget render failed", e)
                return
            }
            val manager = AppWidgetManager.getInstance(app)
            manager.updateAppWidget(ComponentName(app, HopWidget::class.java), views)
        }

        private fun build(app: Context, state: HopState, starting: Boolean): RemoteViews {
            val views = RemoteViews(app.packageName, R.layout.widget_hop)
            val shizuku = ShizukuState.current()
            val hasPhone = Sims.hasPermission(app)
            val status = if (hasPhone) NetworkStatus.current(app) else null
            val running = state is HopState.Running && HopEngine.isRunning

            views.setTextViewText(R.id.widgetSim, status?.simName?.ifEmpty { null } ?: app.getString(R.string.widget_sim_unknown))
            views.setTextViewText(R.id.widgetNetwork, status?.label ?: app.getString(R.string.widget_no_network))
            val level = status?.signalLevel ?: -1
            // Bars rather than "Signal 4 of 4", which read like 4 networks to choose from.
            if (level >= 0) {
                views.setImageViewResource(R.id.widgetSignal, R.drawable.ic_widget_signal)
                views.setInt(R.id.widgetSignal, "setImageLevel", level.coerceIn(0, 4))
                views.setContentDescription(R.id.widgetSignal, app.getString(R.string.widget_signal, level))
                views.setViewVisibility(R.id.widgetSignal, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widgetSignal, View.GONE)
            }

            val hopIntent = broadcast(app, ACTION_HOP, 1)
            val (hint, click) = when {
                running -> app.getString(R.string.widget_hopping, (state as HopState.Running).target.name) to hopIntent
                starting -> app.getString(R.string.widget_starting) to hopIntent
                shizuku == ShizukuState.NOT_RUNNING || shizuku == ShizukuState.TOO_OLD ->
                    app.getString(R.string.widget_shizuku_off) to activity(app, MainActivity::class.java, 3)
                shizuku == ShizukuState.NO_PERMISSION ->
                    app.getString(R.string.widget_shizuku_permission) to activity(app, MainActivity::class.java, 3)
                !hasPhone -> app.getString(R.string.widget_phone_permission) to activity(app, MainActivity::class.java, 3)
                status == null -> app.getString(R.string.widget_no_sim) to activity(app, MainActivity::class.java, 3)
                else -> {
                    val next = Operators.next(OperatorStore(app).load(), status.numeric)
                    if (next != null) {
                        app.getString(R.string.widget_tap_to_hop, next.name) to hopIntent
                    } else {
                        app.getString(R.string.widget_nothing_to_hop) to broadcast(app, ACTION_REFRESH, 4)
                    }
                }
            }
            views.setTextViewText(R.id.widgetHint, hint)
            views.setViewVisibility(R.id.widgetProgress, if (running || starting) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.widgetRoot, click)
            views.setOnClickPendingIntent(R.id.widgetRefresh, broadcast(app, ACTION_REFRESH, 4))

            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val message = prefs.getString(KEY_LAST_MESSAGE, null)
            if (message != null) {
                val time = DateFormat.getTimeFormat(app).format(Date(prefs.getLong(KEY_LAST_TIME, 0)))
                views.setTextViewText(R.id.widgetLast, app.getString(R.string.widget_last, time, message))
                views.setTextColor(
                    R.id.widgetLast,
                    app.getColor(if (prefs.getBoolean(KEY_LAST_SUCCESS, true)) R.color.widget_text_secondary else R.color.widget_error),
                )
                views.setViewVisibility(R.id.widgetLast, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widgetLast, View.GONE)
            }
            return views
        }

        private fun broadcast(app: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                app, requestCode,
                Intent(app, HopWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun activity(app: Context, cls: Class<*>, requestCode: Int): PendingIntent =
            PendingIntent.getActivity(
                app, requestCode,
                Intent(app, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
