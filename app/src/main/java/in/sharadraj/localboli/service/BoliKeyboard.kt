package `in`.sharadraj.localboli.service

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.icu.text.BreakIterator
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.text.TextPipeline
import `in`.sharadraj.localboli.text.Words
import `in`.sharadraj.localboli.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * A whole keyboard, with a microphone: for those who do not want the accessibility service. What is typed goes into the
 * field and nowhere else; it is neither kept nor sent.
 */
class BoliKeyboard : InputMethodService(), Dictation.Ui, KeyboardView.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var dictation: Dictation
    private var view: KeyboardView? = null
    private val panel get() = view?.voice
    private var words: Words? = null
    private var loading: Job? = null
    private var suggesting: Job? = null
    /** A suggestion has added a space, which a full stop or comma takes back. */
    private var spaceIsOurs = false
    private var lastSpace = 0L
    private var opening: Job? = null

    override fun onCreate() {
        super.onCreate()
        dictation = Dictation(app, scope, this)
    }

    override fun onCreateInputView(): View = KeyboardView(this, app.settings, this).also {
        view = it
        it.voice.setPhase(dictation.phase)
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
        spaceIsOurs = false
        lastSpace = 0
        view?.start(info)
        showStyle()
        look()
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, composingStart: Int, composingEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, composingStart, composingEnd)
        if (dictation.phase == Phase.Idle) look()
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

    override fun onBackspace() {
        spaceIsOurs = false
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    /** Sends, searches or starts a new line, whichever the field asks for. */
    override fun onEnter() {
        if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    override fun onText(text: String) {
        val input = currentInputConnection ?: return
        if (spaceIsOurs && text in CLOSING && input.getTextBeforeCursor(1, 0)?.toString() == " ") {
            input.beginBatchEdit()
            input.deleteSurroundingText(1, 0)
            input.commitText("$text ", 1)
            input.endBatchEdit()
        } else {
            input.commitText(text, 1)
            spaceIsOurs = false
        }
    }

    override fun onSpace() {
        val input = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val twice = now - lastSpace < 600 && !spaceIsOurs && view?.isProse() == true
        lastSpace = if (twice) 0 else now
        spaceIsOurs = false
        val before = if (twice) input.getTextBeforeCursor(2, 0)?.toString().orEmpty() else ""
        if (before.length == 2 && before[1] == ' ' && !before[0].isWhitespace() && before[0].toString() !in CLOSING) {
            input.beginBatchEdit()
            input.deleteSurroundingText(1, 0)
            input.commitText("${view?.layout?.stop} ", 1)
            input.endBatchEdit()
        } else input.commitText(" ", 1)
    }

    /** Arrow keys would leave the field at its end, so the cursor is placed instead. */
    override fun onMove(steps: Int) {
        val input = currentInputConnection ?: return
        val text = input.getExtractedText(ExtractedTextRequest(), 0) ?: return
        val whole = text.text?.toString() ?: return
        val signs = BreakIterator.getCharacterInstance().apply { setText(whole) }
        var at = text.selectionEnd.coerceIn(0, whole.length)
        repeat(abs(steps)) {
            at = (if (steps > 0) signs.following(at.coerceAtMost(whole.length - 1).coerceAtLeast(0)) else signs.preceding(at)).let { if (it == BreakIterator.DONE) at else it }
        }
        input.setSelection(text.startOffset + at, text.startOffset + at)
    }

    override fun onSuggestion(word: String) {
        val input = currentInputConnection ?: return
        val typed = Words.last(input.getTextBeforeCursor(WORD, 0)?.toString().orEmpty())
        input.beginBatchEdit()
        input.deleteSurroundingText(typed.length, 0)
        input.commitText("$word ", 1)
        input.endBatchEdit()
        spaceIsOurs = true
    }

    override fun onLayout(layout: Layout) {
        loading?.cancel()
        words = null
        loading = scope.launch {
            words = withContext(Dispatchers.Default) { app.words(layout.language) }
            look()
        }
    }

    /** Looks at the field around the cursor: does it want a capital, and which words may be meant? */
    private fun look() {
        val v = view ?: return
        val input = currentInputConnection ?: return
        v.setCapital(!v.isPassword && input.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) != 0)
        suggesting?.cancel()
        val list = words
        val typed = if (list != null && v.wantsWords() && input.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() != true) Words.last(input.getTextBeforeCursor(WORD, 0)?.toString().orEmpty()) else ""
        if (list == null || typed.isEmpty()) return v.showWords(emptyList())
        val own = app.settings.now.dictionary.map { it.word }
        suggesting = scope.launch { v.showWords(withContext(Dispatchers.Default) { list.suggest(typed, own) }) }
    }

    override fun onOtherKeyboard() {
        dictation.cancel()
        if (!switchToPreviousInputMethod()) onKeyboardList()
    }

    override fun onKeyboardList() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    private fun begin() {
        if (isPassword(currentInputEditorInfo?.inputType ?: 0)) return onMessage(say(R.string.no_passwords))
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        dictation.start()
    }

    private fun say(id: Int) = localized().getString(id)

    private fun showStyle() {
        val ai = app.settings.now.ai
        view?.setStyle(if (ai.ready) ai.styleFor(currentApp())?.label(this) ?: say(R.string.as_spoken) else null)
    }

    // --- Dictation.Ui ---

    override fun onPhase(phase: Phase) {
        panel?.setPhase(phase)
        if (phase == Phase.Idle) look()
    }

    override fun onLevel(level: Float) { panel?.setLevel(level) }
    override fun onPartial(text: String) { panel?.setCaption(text) }

    override fun onMessage(text: String) { panel?.showMessage(text) }

    override fun currentApp(): String = currentInputEditorInfo?.packageName.orEmpty()

    override fun selection(): String = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()

    override suspend fun insert(text: String) {
        // The cursor may have moved into a password field in the meantime.
        if (isPassword(currentInputEditorInfo?.inputType ?: 0)) return onMessage(say(R.string.no_passwords))
        val old = beforeCursor()
        val sent = currentInputConnection?.commitText(TextPipeline.fit(text, old?.takeLast(1).orEmpty()), 1) == true
        if (sent && seenSoon { landed(old, beforeCursor(), text) }) {
            panel?.confirm()
        } else {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Local Boli", text))
            onMessage(say(if (sent) R.string.copied_unsure else R.string.copied))
        }
    }

    private fun beforeCursor(): String? = currentInputConnection?.getTextBeforeCursor(LOOK_BACK, 0)?.toString()

    private companion object {
        /** Longer words are not looked up. */
        const val WORD = 48
        /** These belong right behind a word. */
        val CLOSING = setOf(".", ",", "!", "?", ";", ":", "…", ")", "।")
    }
}

/** Whether a field of this input type holds a password: text, visible, web or number. */
fun isPassword(type: Int): Boolean =
    type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) in setOf(0x81, 0x91, 0xe1, 0x12)
