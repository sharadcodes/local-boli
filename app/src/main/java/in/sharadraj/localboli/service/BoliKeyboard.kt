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
import `in`.sharadraj.localboli.text.Glide
import `in`.sharadraj.localboli.text.Hinglish
import `in`.sharadraj.localboli.text.TextPipeline
import `in`.sharadraj.localboli.text.Typist
import `in`.sharadraj.localboli.text.Words
import `in`.sharadraj.localboli.ui.MainActivity
import `in`.sharadraj.localboli.ui.Screen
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
    private var typist: Typist? = null
    private var hinglish: Hinglish? = null
    private var glide: Glide? = null
    /** The last word that was drawn, with the space before it, and what else it may have been. */
    private var drawn: Drawn? = null
    private var loading: Job? = null
    private var suggesting: Job? = null
    /** A suggestion has added a space, which a full stop or comma takes back. */
    private var spaceIsOurs = false
    private var lastSpace = 0L
    /** What a space writes in the place of the word at the cursor, worked out while it was typed. */
    private var ready: Ready? = null
    /** The last word that a space has changed. Deleting right after it brings back what was typed. */
    private var mended: Mended? = null
    /** Words that are to stay as they were typed. */
    private val kept = HashSet<String>()
    private var undo: Undo? = null
    /** The text before the cursor when a finger began to hold the delete key. */
    private var erasing: String? = null
    /** The text and where its selected part begins and ends, while words are marked to be deleted. */
    private var marking: Marking? = null
    private val copied = ClipboardManager.OnPrimaryClipChangedListener { remember() }

    override fun onCreate() {
        super.onCreate()
        dictation = Dictation(app, scope, this)
        getSystemService(ClipboardManager::class.java).addPrimaryClipChangedListener(copied)
    }

    override fun onCreateInputView(): View = KeyboardView(this, app.settings, this).also {
        view = it
        it.voice.setPhase(dictation.phase)
    }

    /** In landscape, Android would otherwise cover the app with a text field of its own. */
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        spaceIsOurs = false
        lastSpace = 0
        mended = null
        marking = null
        if (!restarting) undo = null
        remember()
        view?.start(info, restarting)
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
        view?.closeAi()
        // Nobody can see any more that the microphone is on.
        if (dictation.phase == Phase.Listening) dictation.cancel()
    }

    override fun onDestroy() {
        app.keyboardOpen.value = false
        getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(copied)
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

    override fun onScript() {
        app.settings.update { it.withOtherScript(currentApp()) }
        showStyle()
    }

    override fun onBackspace() {
        spaceIsOurs = false
        // a word that was drawn goes as one
        justDrawn()?.let {
            drawn = null
            currentInputConnection?.deleteSurroundingText(it.written.length, 0)
            return
        }
        // a word that we have changed comes back as it was typed, and stays like that
        mended?.let { m ->
            mended = null
            if (endsWith(m.now)) {
                kept += m.typed.lowercase()
                replace(m.now.length, m.typed + m.now.drop(m.word.length))
                return
            }
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    /** Sends, searches or starts a new line, whichever the field asks for. */
    override fun onEnter() {
        // what goes off must be in Hindi; anything else has been seen as it is
        if (view?.layout?.isHinglish == true) endWord("")
        mended = null
        undo = null
        if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    override fun onText(text: String) {
        val input = currentInputConnection ?: return
        undo = null
        // the next word begins
        val wasDrawn = justDrawn() != null
        if (wasDrawn && text[0].isLetter()) input.commitText(" ", 1)
        drawn = null
        if (!wasDrawn && text in CLOSING && endWord(text)) { spaceIsOurs = false; return }
        mended = null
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
        val wasDrawn = justDrawn() != null
        drawn = null
        undo = null
        if (spaceIsOurs && input.getTextBeforeCursor(1, 0)?.toString() == " ") {
            // the suggestion has already added it
            spaceIsOurs = false
            lastSpace = now
            return
        }
        if (!wasDrawn && endWord(" ")) { lastSpace = now; return }
        mended = null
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
        val typed = justDrawn()?.word ?: Words.last(before(WORD))
        drawn = null
        mended = null
        undo = null
        if (word == typed) kept += typed.lowercase()
        replace(typed.length, "$word ")
        spaceIsOurs = true
    }

    private fun before(count: Int) = currentInputConnection?.getTextBeforeCursor(count, 0)?.toString().orEmpty()
    private fun endsWith(text: String) = before(text.length) == text

    /** Writes [text] in the place of the last [count] signs. */
    private fun replace(count: Int, text: String) {
        val input = currentInputConnection ?: return
        input.beginBatchEdit()
        if (count > 0) input.deleteSurroundingText(count, 0)
        input.commitText(text, 1)
        input.endBatchEdit()
    }

    /** What [typed] is to become, behind [before]; null if it stays. */
    private fun better(typed: String, before: String): String? {
        val v = view ?: return null
        if (typed.lowercase() in kept || before.lastOrNull().let { it != null && !it.isWhitespace() && it !in QUOTES }) return null
        val list = typist ?: return null
        if (v.layout.isHinglish) return if (v.isProse()) hinglish?.convert(typed, list.likely(before))?.firstOrNull()?.takeIf { it != typed } else null
        return if (app.settings.now.autoCorrect && v.layout.capitals && v.wantsWords()) list.mend(typed, before, own()) else null
    }

    private fun own() = app.settings.now.dictionary.map { it.word }

    /** A word is complete, and [after] comes behind it. True if all that has been written here. */
    private fun endWord(after: String): Boolean {
        val input = currentInputConnection ?: return false
        val text = before(CONTEXT)
        val typed = Words.last(text)
        if (typed.isEmpty() || !input.getSelectedText(0).isNullOrEmpty() || input.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetterOrDigit() == true) return false
        val rest = text.dropLast(typed.length)
        val word = (ready?.takeIf { it.typed == typed && it.before == rest } ?: Ready(typed, rest, better(typed, rest))).word ?: return false
        replace(typed.length, word + after)
        mended = Mended(typed, word, word + after)
        return true
    }

    override fun onGlide(line: List<Glide.Point>, capital: (String) -> String) {
        val input = currentInputConnection ?: return
        var found = glide?.find(line, own()).orEmpty()
        // in Hinglish, spellings have been drawn
        hinglish?.let { h -> val fits = typist?.likely(before(CONTEXT) + " ").orEmpty(); found = found.mapNotNull { h.convert(it, fits).firstOrNull() } }
        found = found.map(capital).distinct()
        if (found.isEmpty()) return
        mended = null
        undo = null
        val before = input.getTextBeforeCursor(1, 0)?.lastOrNull()
        val gap = if (before == null || before.isWhitespace() || before in OPENING) "" else " "
        if (gap.isNotEmpty()) {
            input.commitText(gap, 1)
            // only behind the space can the field tell that a new sentence starts
            if (input.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) != 0) found = found.map { w -> w.replaceFirstChar { it.titlecase() } }.distinct()
        }
        drawn = Drawn(found[0], gap + found[0], found.drop(1))
        spaceIsOurs = false
        input.commitText(found[0], 1)
    }

    /** The drawn word, if the cursor is still right behind it. */
    private fun justDrawn() = drawn?.takeIf { currentInputConnection?.getTextBeforeCursor(it.written.length, 0)?.toString() == it.written }

    // --- deleting much at once ---

    override fun onErase(on: Boolean) {
        if (on) { erasing = before(PAGE); return }
        val was = erasing ?: return
        erasing = null
        scope.launch {
            // the field may still be busy with it
            delay(80)
            val now = before(PAGE)
            if (was.startsWith(now) && was.length - now.length > FEW) offerUndo("", was.drop(now.length))
        }
    }

    override fun onEraseWord() {
        spaceIsOurs = false
        val input = currentInputConnection ?: return
        if (!input.getSelectedText(0).isNullOrEmpty()) { input.commitText("", 1); return }
        val text = before(WORD)
        // some apps do not tell what is in their fields
        if (text.isEmpty()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) else input.deleteSurroundingText(text.length - Words.back(text, 1), 0)
    }

    override fun onMark(words: Int) {
        val input = currentInputConnection ?: return
        val m = marking ?: run {
            val e = input.getExtractedText(ExtractedTextRequest(), 0) ?: return
            val text = e.text?.toString() ?: return
            Marking(text, e.startOffset, minOf(e.selectionStart, e.selectionEnd).coerceIn(0, text.length), maxOf(e.selectionStart, e.selectionEnd).coerceIn(0, text.length)).also { marking = it }
        }
        input.setSelection(m.offset + Words.back(m.text.take(m.start), words), m.offset + m.end)
    }

    override fun onMarked(delete: Boolean) {
        val m = marking ?: return
        marking = null
        val input = currentInputConnection ?: return
        if (!delete) { input.setSelection(m.offset + m.start, m.offset + m.end); return }
        val gone = selection()
        if (gone.isEmpty()) return
        drawn = null
        mended = null
        spaceIsOurs = false
        input.commitText("", 1)
        offerUndo("", gone)
    }

    /** [wrote] has taken the place of [was], right before the cursor. */
    private fun offerUndo(wrote: String, was: String) {
        if (isPassword(currentInputEditorInfo?.inputType ?: 0)) return
        undo = Undo(before(wrote.length + TAIL), wrote, was)
        look()
    }

    /** Nothing has been changed since. */
    private fun canUndo() = undo?.let { u -> before(u.wrote.length + TAIL) == u.text && selection().isEmpty() } == true

    override fun onUndo() {
        val u = undo?.takeIf { canUndo() } ?: return look()
        undo = null
        replace(u.wrote.length, u.was)
    }

    // --- the clipboard ---

    override fun onKeepClips() = remember()

    /** Keeps what was copied, if that is wanted and it is no secret. */
    private fun remember() {
        if (!app.settings.now.keepClips) return
        val board = getSystemService(ClipboardManager::class.java)
        runCatching {
            val about = board.primaryClipDescription ?: return
            if (about.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            app.clips.add(board.primaryClip?.getItemAt(0)?.text?.toString() ?: return, about.timestamp.takeIf { it > 0 } ?: System.currentTimeMillis())
        }
    }

    override fun onSettings() = openApp(Screen.Speaking)

    private fun openApp(screen: Screen) =
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.SCREEN, screen.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))

    override fun onLayout(layout: Layout) {
        loading?.cancel()
        typist = null
        hinglish = null
        glide = null
        ready = null
        loading = scope.launch {
            val h = if (layout.isHinglish) withContext(Dispatchers.Default) { app.hinglish() } else null
            typist = withContext(Dispatchers.Default) { app.typist(layout) }
            hinglish = h
            look()
            if (app.settings.now.glide) glide = withContext(Dispatchers.Default) { app.glide(layout) }
        }
    }

    /** Looks at the field around the cursor: does it want a capital, and which words may be meant? */
    private fun look() {
        val v = view ?: return
        val input = currentInputConnection ?: return
        // the selection is ours for a moment
        if (marking != null) return
        v.textChanged()
        v.setCapital(!v.isPassword && input.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) != 0)
        suggesting?.cancel()
        val back = canUndo()
        val wanted = v.wantsWords() && app.settings.now.suggestions
        justDrawn()?.let { return v.showWords(if (wanted) it.others else emptyList()) }
        val list = typist
        val text = before(CONTEXT)
        val typed = Words.last(text)
        val inside = input.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true || selection().isNotEmpty()
        if (list == null || back || inside || !v.wantsWords() && !v.layout.isHinglish) return v.showWords(emptyList(), undoable = back)
        val rest = text.dropLast(typed.length)
        suggesting = scope.launch {
            val (words, strong) = withContext(Dispatchers.Default) {
                if (typed.isEmpty()) (if (wanted) list.next(rest) else emptyList()) to -1 else {
                    val word = better(typed, rest)
                    ready = Ready(typed, rest, word)
                    val h = hinglish
                    val more = if (h != null) h.convert(typed, list.likely(rest)).let { c -> c.take(1) + h.complete(typed, 2) + c.drop(1) } else if (wanted) list.suggest(typed, rest, own()) else emptyList()
                    // what was typed, what a space writes, and something else
                    if (word != null) (listOf(typed, word) + more.filter { it != word && it != typed }.take(1)) to 1 else more.distinct().take(3) to -1
                }
            }
            v.showWords(words, strong)
        }
    }

    override fun onOtherKeyboard() {
        dictation.cancel()
        if (!switchToPreviousInputMethod()) onKeyboardList()
    }

    override fun onKeyboardList() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    override val writing = object : KeyboardAi.Host {
        override fun written(): Written {
            val input = currentInputConnection
            return Written(input?.getTextBeforeCursor(PAGE, 0)?.toString().orEmpty(), input?.getTextAfterCursor(PAGE, 0)?.toString().orEmpty(), selection())
        }

        override fun take(text: String, old: Written?) {
            val input = currentInputConnection
            if (input == null || isPassword(currentInputEditorInfo?.inputType ?: 0)) return keep(text, R.string.copied)
            drawn = null
            if (old == null) {
                scope.launch { insert(text) }
                return
            }
            // never over something that the AI has not seen
            if (written() != old) return keep(text, R.string.copied)
            input.beginBatchEdit()
            input.finishComposingText()
            if (old.selected.isBlank()) {
                if (selection().isNotEmpty()) input.setSelection(old.before.length, old.before.length)
                input.deleteSurroundingText(old.before.length, old.after.length)
            }
            input.commitText(text, 1)
            input.endBatchEdit()
            mended = null
            offerUndo(text, old.text)
        }

        override fun listen(onHeard: (String) -> Unit) = begin(onHeard)
        override fun setUpAi() = openApp(Screen.Ai)
    }

    private fun keep(text: String, message: Int) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Local Boli", text))
        onMessage(say(message))
    }

    private fun begin(onHeard: ((String) -> Unit)? = null) {
        if (isPassword(currentInputEditorInfo?.inputType ?: 0)) return onMessage(say(R.string.no_passwords))
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        dictation.start(onHeard)
    }

    private fun say(id: Int) = localized().getString(id)

    private fun showStyle() {
        val ai = app.settings.now.ai
        view?.setStyle(if (app.ai.ready) ai.styleFor(currentApp())?.label(this) ?: say(R.string.as_spoken) else null)
        view?.setScript(app.settings.now.latinHindiIn(currentApp())?.let(::scriptSign))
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
            keep(text, if (sent) R.string.copied_unsure else R.string.copied)
        }
    }

    private fun beforeCursor(): String? = currentInputConnection?.getTextBeforeCursor(LOOK_BACK, 0)?.toString()

    /** [before]: what stands before [typed]; [word]: what it becomes, or null. */
    private class Ready(val typed: String, val before: String, val word: String?)
    /** [now]: [word] and what came behind it. */
    private class Mended(val typed: String, val word: String, val now: String)
    /** [text]: what stands before the cursor, [wrote] at its end, which can be changed back to [was]. */
    private class Undo(val text: String, val wrote: String, val was: String)
    private class Marking(val text: String, val offset: Int, val start: Int, val end: Int)
    private class Drawn(val word: String, val written: String, val others: List<String>)

    private companion object {
        /** No space belongs behind these. */
        const val OPENING = "([{\"'“‘«¿¡/@#_-"
        const val QUOTES = "([{\"“‘«¿¡"
        /** How much of the text tells what fits. */
        const val CONTEXT = 120
        /** What is deleted beyond this many signs can be brought back. */
        const val FEW = 6
        const val TAIL = 40
        /** Longer words are not looked up. */
        const val WORD = 48
        /** How much of the text the AI gets, before the cursor and after it. */
        const val PAGE = 12_000
        /** These belong right behind a word. */
        val CLOSING = setOf(".", ",", "!", "?", ";", ":", "…", ")", "।")
    }
}

/** Whether a field of this input type holds a password: text, visible, web or number. */
fun isPassword(type: Int): Boolean =
    type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) in setOf(0x81, 0x91, 0xe1, 0x12)
