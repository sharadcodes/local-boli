package `in`.sharadraj.localboli.service

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.text.TextPipeline
import `in`.sharadraj.localboli.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A keyboard for speaking only, for those who do not want the accessibility service. It stands in for the user's own
 * keyboard while they dictate, and then gives way to it again.
 */
class BoliKeyboard : InputMethodService(), Dictation.Ui, KeyboardPanel.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var dictation: Dictation
    private var panel: KeyboardPanel? = null
    /** The text of this dictation is in the field, and there is nothing else to tell. */
    private var written = false
    private var told = false
    private var opening: Job? = null

    override fun onCreate() {
        super.onCreate()
        dictation = Dictation(app, scope, this)
    }

    override fun onCreateInputView(): View = KeyboardPanel(this, app.settings, this).also {
        panel = it
        it.setPhase(dictation.phase)
    }

    /** In landscape, Android would otherwise cover the app with a text field of its own. */
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info, restarting)
        opening?.cancel()
        if (info == null || info.inputType == InputType.TYPE_NULL || SystemClock.elapsedRealtime() > app.openKeyboardUntil) return
        // The app is only just coming back to the front, and may not be ready for a keyboard at the first try.
        opening = scope.launch {
            for (wait in longArrayOf(50, 150, 300, 500, 800)) {
                delay(wait)
                if (isInputViewShown) break
                requestShowSelf(0)
            }
            app.openKeyboardUntil = 0
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        panel?.applySettings()
        showStyle()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        app.keyboardOpen.value = true
        app.updates.checkIfDue()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        app.keyboardOpen.value = false
        // Nobody can see any more that the microphone is on.
        if (dictation.phase == Phase.Listening) dictation.cancel()
    }

    override fun onDestroy() {
        app.keyboardOpen.value = false
        dictation.cancel()
        scope.cancel()
        super.onDestroy()
    }

    // --- the panel ---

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
        app.settings.update { it.copy(ai = it.ai.next(currentApp())) }
        showStyle()
    }

    override fun onBackspace() = sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)

    /** Sends, searches or starts a new line, whichever the field asks for. */
    override fun onEnter() = sendKeyChar('\n')

    override fun onOtherKeyboard() {
        dictation.cancel()
        if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    private fun begin() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        if (isPassword(currentInputEditorInfo?.inputType ?: 0)) return onMessage(say(R.string.no_passwords))
        written = false
        told = false
        dictation.start()
    }

    private fun say(id: Int) = localized().getString(id)

    private fun showStyle() {
        val ai = app.settings.now.ai
        panel?.setStyle(if (ai.ready) ai.styleFor(currentApp())?.label(this) ?: say(R.string.as_spoken) else null)
    }

    // --- Dictation.Ui ---

    override fun onPhase(phase: Phase) {
        panel?.setPhase(phase)
        if (phase != Phase.Idle || !written) return
        written = false
        // A message has to stay on screen until it is read.
        if (!told && app.settings.now.keyboardGoesBack) switchToPreviousInputMethod()
    }

    override fun onLevel(level: Float) { panel?.setLevel(level) }
    override fun onPartial(text: String) { panel?.setCaption(text) }

    override fun onMessage(text: String) {
        told = true
        panel?.showMessage(text)
    }

    override fun currentApp(): String = currentInputEditorInfo?.packageName.orEmpty()

    override fun selection(): String = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()

    override suspend fun insert(text: String) {
        // The cursor may have moved into a password field in the meantime.
        if (isPassword(currentInputEditorInfo?.inputType ?: 0)) return onMessage(say(R.string.no_passwords))
        val old = beforeCursor()
        val sent = currentInputConnection?.commitText(TextPipeline.fit(text, old?.takeLast(1).orEmpty()), 1) == true
        if (sent && seenSoon { landed(old, beforeCursor(), text) }) {
            written = true
            panel?.confirm()
        } else {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Local Boli", text))
            onMessage(say(if (sent) R.string.copied_unsure else R.string.copied))
        }
    }

    private fun beforeCursor(): String? = currentInputConnection?.getTextBeforeCursor(LOOK_BACK, 0)?.toString()
}

/** Whether a field of this input type holds a password: text, visible, web or number. */
fun isPassword(type: Int): Boolean =
    type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) in setOf(0x81, 0x91, 0xe1, 0x12)
