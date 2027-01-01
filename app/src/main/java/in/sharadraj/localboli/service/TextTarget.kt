package `in`.sharadraj.localboli.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import `in`.sharadraj.localboli.text.TextPipeline
import kotlinx.coroutines.delay

/** Reads and writes the text field that has the cursor, in whatever app is in front. */
class TextTarget(private val service: AccessibilityService) {
    /** [Unsure]: sent to the field but not seen in it, so it is on the clipboard too. */
    enum class Result { Written, Unsure, Copied, Refused }

    fun field(): AccessibilityNodeInfo? = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }

    private fun AccessibilityNodeInfo.content(): CharSequence = if (isShowingHintText) "" else text ?: ""

    fun selection(): String {
        val f = field()?.takeUnless { it.isPassword } ?: return ""
        val (from, to) = minOf(f.textSelectionStart, f.textSelectionEnd) to maxOf(f.textSelectionStart, f.textSelectionEnd)
        val t = f.content()
        return if (from in 0 until to && to <= t.length) t.substring(from, to) else ""
    }

    /**
     * Apps differ in what they accept, and some take a text without using it. So each way is checked, and the next one
     * is tried only when the field can be read and has not changed: otherwise the text could be there twice.
     */
    suspend fun write(text: String): Result {
        val start = field()
        if (start?.isPassword == true) return Result.Refused
        val oldField = readable(start)
        val oldBefore = beforeCursor()
        var sent = false
        for (way in listOf(::writeAsKeyboard, ::setText, ::paste)) {
            val now = field()
            if (now?.isPassword == true) return Result.Refused
            if (!way(now, text)) continue
            sent = true
            if (seenSoon { landed(oldBefore, beforeCursor(), text) || landed(oldField, readable(field()), text) }) return Result.Written
            val newField = readable(field())
            if (newField == null || newField != oldField || beforeCursor() != oldBefore) break
        }
        copy(text)
        return if (sent) Result.Unsure else Result.Copied
    }

    /** What the field holds, read anew. */
    private fun readable(f: AccessibilityNodeInfo?): String? = f?.takeUnless { it.isPassword }?.apply { refresh() }?.content()?.toString()

    private fun beforeCursor(): String? {
        if (Build.VERSION.SDK_INT < 33) return null
        val around = service.inputMethod?.takeIf { it.currentInputStarted }?.currentInputConnection?.getSurroundingText(LOOK_BACK, 0, 0) ?: return null
        return around.text.substring(0, minOf(around.selectionStart, around.selectionEnd).coerceIn(0, around.text.length))
    }

    /** Android 13+: types through the same channel a keyboard uses, which works in every app that accepts typing. */
    @Suppress("UNUSED_PARAMETER") // one shape for all three ways
    private fun writeAsKeyboard(f: AccessibilityNodeInfo?, text: String): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val method = service.inputMethod?.takeIf { it.currentInputStarted } ?: return false
        val connection = method.currentInputConnection ?: return false
        val around = connection.getSurroundingText(1, 0, 0)
        val before = around?.let { it.text.subSequence(0, minOf(it.selectionStart, it.selectionEnd).coerceIn(0, it.text.length)).toString() }.orEmpty()
        connection.commitText(TextPipeline.fit(text, before), 1, null)
        return true
    }

    private fun setText(f: AccessibilityNodeInfo?, text: String): Boolean {
        if (f == null) return false
        // Web pages and custom editors often accept the action without updating themselves; they get a paste.
        if (AccessibilityAction.ACTION_SET_TEXT !in f.actionList || f.className?.toString() != "android.widget.EditText" || f.isInWebView()) return false
        val old = f.content()
        val a = f.textSelectionStart.takeIf { it in 0..old.length } ?: old.length
        val b = f.textSelectionEnd.takeIf { it in 0..old.length } ?: old.length
        val (from, to) = minOf(a, b) to maxOf(a, b)
        val put = TextPipeline.fit(text, old.substring(0, from))
        val done = f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, old.replaceRange(from, to, put))
        })
        if (done) f.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, from + put.length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, from + put.length)
        })
        return done
    }

    private fun AccessibilityNodeInfo.isInWebView(): Boolean {
        var n: AccessibilityNodeInfo? = parent
        repeat(40) {
            if (n?.className?.contains("WebView") == true) return true
            n = n?.parent ?: return false
        }
        return false
    }

    private fun paste(f: AccessibilityNodeInfo?, text: String): Boolean {
        if (f == null) return false
        val old = f.content()
        copy(TextPipeline.fit(text, old.substring(0, f.textSelectionStart.coerceIn(0, old.length))))
        return f.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun copy(text: String) {
        service.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Local Boli", text))
    }
}

/** How much text before the cursor to compare. */
const val LOOK_BACK = 300

/** Apps take a moment to show new text, web pages the longest. */
suspend fun seenSoon(look: () -> Boolean): Boolean {
    for (wait in longArrayOf(60, 140, 300, 500)) {
        delay(wait)
        if (look()) return true
    }
    return false
}

/** Whether a field that held [old] has received [text], now that it holds [now]. Null: it cannot be read. */
fun landed(old: String?, now: String?, text: String): Boolean {
    if (now == null || now == old) return false
    // Apps may change the spaces and line breaks, and only the end of a long text is in reach.
    fun String.solid() = filterNot { it.isWhitespace() || it == '\u200b' }
    return text.solid().takeLast(40) in now.solid()
}
