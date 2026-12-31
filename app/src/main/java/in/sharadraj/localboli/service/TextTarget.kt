package `in`.sharadraj.localboli.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import `in`.sharadraj.localboli.text.TextPipeline

/** Reads and writes the text field that has the cursor, in whatever app is in front. */
class TextTarget(private val service: AccessibilityService) {
    enum class Result { Written, Copied, Refused }

    fun field(): AccessibilityNodeInfo? = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }

    private fun AccessibilityNodeInfo.content(): CharSequence = if (isShowingHintText) "" else text ?: ""

    fun selection(): String {
        val f = field()?.takeUnless { it.isPassword } ?: return ""
        val (from, to) = minOf(f.textSelectionStart, f.textSelectionEnd) to maxOf(f.textSelectionStart, f.textSelectionEnd)
        val t = f.content()
        return if (from in 0 until to && to <= t.length) t.substring(from, to) else ""
    }

    fun write(text: String): Result {
        val f = field()
        if (f?.isPassword == true) return Result.Refused
        if (writeAsKeyboard(text)) return Result.Written
        if (f != null && (setText(f, text) || paste(f, text))) return Result.Written
        copy(text)
        return Result.Copied
    }

    /** Android 13+: types through the same channel a keyboard uses, which works in every app that accepts typing. */
    private fun writeAsKeyboard(text: String): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val method = service.inputMethod?.takeIf { it.currentInputStarted } ?: return false
        val connection = method.currentInputConnection ?: return false
        val around = connection.getSurroundingText(1, 0, 0)
        val before = around?.let { it.text.subSequence(0, minOf(it.selectionStart, it.selectionEnd).coerceIn(0, it.text.length)).toString() }.orEmpty()
        connection.commitText(TextPipeline.fit(text, before), 1, null)
        return true
    }

    private fun setText(f: AccessibilityNodeInfo, text: String): Boolean {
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

    private fun paste(f: AccessibilityNodeInfo, text: String): Boolean {
        val old = f.content()
        copy(TextPipeline.fit(text, old.substring(0, f.textSelectionStart.coerceIn(0, old.length))))
        return f.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun copy(text: String) {
        service.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Local Boli", text))
    }
}
