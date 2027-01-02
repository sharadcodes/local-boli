package `in`.sharadraj.localboli.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Shows the bubble over other apps and writes the text into them. An accessibility service is the only kind of app part
 * that may do both. It looks at the focused field only: whether there is one, whether it is a password, and what
 * surrounds the cursor.
 */
class BoliService : AccessibilityService(), Dictation.Ui, Bubble.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var bubble: Bubble? = null
    private lateinit var dictation: Dictation
    private val target = TextTarget(this)
    private var check: Job? = null
    private var frontApp = ""

    override fun onServiceConnected() {
        if (Build.VERSION.SDK_INT >= 33) serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR }
        dictation = Dictation(app, scope, this)
        bubble?.remove()
        bubble = Bubble(this, app.settings, this)
        connected.value = true
        running = this
        scope.launch { combine(app.settings.flow, app.snoozedUntil, app.keyboardOpen) { _, _, _ -> }.collect { bubble?.applySettings(); refresh() } }
        // The service is the only part that is always there, so it is what notices new versions.
        scope.launch { while (true) { app.updates.checkIfDue(); delay(UPDATE_CHECK_MS) } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = checkSoon()

    /** Events come in bursts while windows and keyboards move; one look after they settle is enough. */
    private fun checkSoon() {
        if (check?.isActive == true) return
        check = scope.launch {
            delay(150)
            refresh()
        }
    }

    private fun refresh() {
        val b = bubble ?: return
        rootInActiveWindow?.packageName?.toString()?.let { if (it != frontApp) { frontApp = it; showStyle() } }
        if (dictation.phase != Phase.Idle) return b.show()
        val s = app.settings.now
        val snooze = app.snoozedUntil.value - SystemClock.elapsedRealtime()
        if (snooze > 0) scope.launch { delay(snooze + 50); checkSoon() }
        val visible = s.bubble && snooze <= 0 && !app.keyboardOpen.value && (!s.bubbleOnlyWhenTyping || isTyping())
        if (visible) b.show() else b.hide()
    }

    private fun isTyping(): Boolean {
        val keyboard = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val field = target.field()
        return if (field != null) keyboard && !field.isPassword else keyboard && Build.VERSION.SDK_INT >= 33 && inputMethod?.let { it.currentInputStarted && !isPassword(it.currentInputEditorInfo?.inputType ?: 0) } == true
    }

    // --- the bubble ---

    override fun onTap() = when (dictation.phase) {
        Phase.Idle -> begin()
        Phase.Listening -> dictation.finish()
        Phase.Recognizing -> Unit
        Phase.Rewriting -> dictation.skipRewriting()
    }

    override fun onHoldStart() = begin()
    override fun onHoldEnd() = dictation.finish()
    override fun onCancel() = dictation.cancel()

    override fun onStyle() {
        app.settings.update { it.copy(ai = it.ai.next(frontApp)) }
        showStyle()
    }

    override fun onScript() {
        app.settings.update { it.withOtherScript(frontApp) }
        showStyle()
    }

    override fun onSnooze() {
        app.snoozedUntil.value = SystemClock.elapsedRealtime() + SNOOZE_MS
        onMessage(say(R.string.hidden_message))
    }

    private fun begin() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        showStyle()
        holdForeground(true)
        dictation.start()
        if (dictation.phase == Phase.Idle) holdForeground(false)
    }

    private fun say(id: Int) = localized().getString(id)

    private fun showStyle() {
        val ai = app.settings.now.ai
        bubble?.setStyle(if (app.ai.ready) ai.styleFor(frontApp)?.label(this) ?: say(R.string.as_spoken) else null)
        bubble?.setScript(app.settings.now.latinHindiIn(frontApp)?.let(::scriptSign))
    }

    // --- Dictation.Ui ---

    override fun onPhase(phase: Phase) {
        bubble?.setPhase(phase)
        if (phase == Phase.Idle) checkSoon()
        if (phase != Phase.Listening) holdForeground(false)
    }

    override fun onLevel(level: Float) { bubble?.setLevel(level) }
    override fun onPartial(text: String) { bubble?.setCaption(text) }
    override fun onMessage(text: String) { bubble?.showMessage(text) }
    override fun currentApp() = frontApp
    override fun selection() = target.selection()

    override suspend fun insert(text: String) {
        when (target.write(text)) {
            TextTarget.Result.Written -> bubble?.confirm()
            TextTarget.Result.Unsure -> onMessage(say(R.string.copied_unsure))
            TextTarget.Result.Copied -> onMessage(say(R.string.copied))
            TextTarget.Result.Refused -> onMessage(say(R.string.no_passwords))
        }
    }

    /**
     * While the microphone is on, the service runs in the foreground with a notification: Android requires it for
     * recording behind other apps, and it is honest. Some versions refuse it for accessibility services but let them
     * record anyway, so a refusal is not an error.
     */
    private fun holdForeground(on: Boolean) {
        if (!on) return stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, say(R.string.listening), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_logo).setContentTitle(say(R.string.listening)).setContentText(say(R.string.listening_text)).setContentIntent(open).build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n)
        }
    }

    // --- lifecycle ---

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble?.applySettings()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected.value = false
        running = null
        dictation.cancel()
        bubble?.remove()
        bubble = null
        return false
    }

    override fun onDestroy() {
        connected.value = false
        running = null
        bubble?.remove()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "listening"
        /** How often to see whether the next check is due. */
        private const val UPDATE_CHECK_MS = 60 * 60_000L
        private var running: BoliService? = null

        /** Gives the accessibility permission back. Only the user can grant it again. */
        fun turnOff() { running?.disableSelf() }

        private val connected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = connected
    }
}

/** How long a floating button hides itself when asked to. */
const val SNOOZE_MS = 10 * 60_000L
