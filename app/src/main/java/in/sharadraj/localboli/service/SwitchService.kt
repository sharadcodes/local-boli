package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.provider.Settings.canDrawOverlays
import android.view.inputmethod.InputMethodManager
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.localized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The speech keyboard is switched on in Android's list of keyboards. */
fun Context.hasKeyboard() = getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }

/** The ways to the speech keyboard from inside other apps: a notification, and a floating button for those who want it. */
object KeyboardSwitch {
    private const val CHANNEL = "switch"
    const val ID = 4

    /** Shows what the settings ask for, and takes away the rest. */
    fun sync(context: Context) {
        val s = context.app.settings.now
        val wanted = s.way == Way.Keyboard && context.hasKeyboard()
        val floating = wanted && s.switchFloating && canDrawOverlays(context)
        val service = Intent(context, SwitchService::class.java)
        // Android forbids the start in some moments; the next time the app is opened makes up for it.
        if (floating && runCatching { context.startForegroundService(service) }.isSuccess) return
        context.stopService(service)
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (wanted && s.switchNotification) notifications.notify(ID, notification(context)) else notifications.cancel(ID)
    }

    fun notification(context: Context): Notification {
        val texts = context.localized()
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, texts.getString(R.string.choose_keyboard), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(context, ID, open(context), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_logo).setContentTitle(texts.getString(R.string.switch_title)).setContentText(texts.getString(R.string.switch_text))
            .setContentIntent(open).setOngoing(true).setShowWhen(false).build()
    }

    fun open(context: Context): Intent = Intent(context, SwitchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Keeps the floating switch button on screen. Android demands a notification for that, which is the switch as well. */
class SwitchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var button: SwitchButton? = null
    private var wake: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = KeyboardSwitch.notification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(KeyboardSwitch.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(KeyboardSwitch.ID, n)
        if (button == null) {
            button = SwitchButton(this, app.settings, { startActivity(KeyboardSwitch.open(this)) }, { app.snoozedUntil.value = SystemClock.elapsedRealtime() + SNOOZE_MS })
            scope.launch { combine(app.settings.flow, app.snoozedUntil, app.keyboardOpen) { _, _, _ -> }.collect { refresh() } }
        }
        return START_STICKY
    }

    private fun refresh() {
        val b = button ?: return
        if (!canDrawOverlays(this)) return stopSelf()
        val snooze = app.snoozedUntil.value - SystemClock.elapsedRealtime()
        wake?.cancel()
        if (snooze > 0) wake = scope.launch { delay(snooze + 50); refresh() }
        b.applySettings()
        if (snooze <= 0 && !app.keyboardOpen.value) b.show() else b.hide()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        button?.applySettings()
    }

    override fun onDestroy() {
        button?.hide()
        button = null
        scope.cancel()
        super.onDestroy()
    }
}

/** Brings the switch back after the phone was restarted or the app updated. */
class SwitchReceiver : BroadcastReceiver() {
    @SuppressLint("UnsafeProtectedBroadcastReceiver") // not exported, and it does the same whoever asks
    override fun onReceive(context: Context, intent: Intent) = KeyboardSwitch.sync(context)
}
