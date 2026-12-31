package `in`.sharadraj.localboli.text

import `in`.sharadraj.localboli.data.DictionaryWord
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.data.Snippet

/** What happens to recognized text on the phone, before any AI. Pure functions. */
object TextPipeline {
    fun clean(text: String, s: Settings): String {
        var t = text
        if (s.removeFillers) t = removeFillers(t)
        if (s.spokenLineBreaks) t = lineBreaks(t)
        t = correct(t, s.dictionary)
        return t.trim()
    }

    // Only sounds that are not words in any of the app's languages; "er" and "um" are German words.
    private val fillers = Regex("""(?iu)(^|[\s,])(?:u+h+m*|u+m{2,}|um(?=,)|e+r+m+|h+m{2,}|m{3,})(?=[\s,.?!…]|$)[,…]?""")
    private val englishUm = Regex("""(?iu)(^|[\s,])(?:um|uh)(?=[\s,.?!…]|$)[,…]?""")

    fun removeFillers(text: String): String {
        val r = if (looksEnglish(text)) englishUm.replace(fillers.replace(text, "$1"), "$1") else fillers.replace(text, "$1")
        if (r == text) return text
        val tidy = r.replace(Regex(""" {2,}"""), " ").replace(Regex(""" +([,.?!…])"""), "$1").replace(Regex(""",(?:\s*,)+"""), ",")
            .replace(Regex("""^[\s,.?!…]+"""), "").replace(Regex(""",([.?!])"""), "$1").replace(Regex("""([.?!])\s*[.,](?=\s|$)"""), "$1")
        return capitalizeLike(text, tidy)
    }

    private val englishWords = setOf("the", "and", "is", "to", "of", "that", "it", "you", "i", "we", "a", "in", "for", "this", "so", "my", "was")

    private fun looksEnglish(text: String): Boolean {
        val words = text.lowercase().split(Regex("""[^\p{L}']+""")).filter { it.isNotEmpty() }
        return words.isNotEmpty() && words.none { w -> w.any { it.code > 0x24F } } && (words.size <= 3 || words.count { it in englishWords } * 12 >= words.size)
    }

    private fun capitalizeLike(before: String, after: String) =
        if (before.firstOrNull { it.isLetter() }?.isUpperCase() == true) after.replaceFirstChar { it.uppercaseChar() } else after

    private val breaks = Regex("""(?iu)[\s,]*(?<![\p{L}\p{N}])new (line|paragraph)(?![\p{L}\p{N}])[.,!?]?\s*""")

    /** "new line" and "new paragraph" become line breaks. "a new line" stays, being ordinary speech. */
    fun lineBreaks(text: String): String {
        val out = StringBuilder()
        var from = 0
        for (m in breaks.findAll(text)) {
            val before = text.substring(0, m.range.first).trimEnd().substringAfterLast(' ').lowercase()
            if (before in setOf("a", "the", "this", "that", "our", "your", "my", "their", "its", "his", "her", "whole", "brand", "entire", "each", "every", "another", "any")) continue
            out.append(text, from, m.range.first)
            out.append(if (m.groupValues[1].lowercase() == "line") "\n" else "\n\n")
            from = m.range.last + 1
            if (from < text.length) {
                out.append(text[from].uppercaseChar())
                from++
            }
        }
        return out.append(text, from, text.length).toString()
    }

    /** Writes the user's words the user's way: fixes capitals, and what was [DictionaryWord.heardAs] something else. */
    fun correct(text: String, words: List<DictionaryWord>): String {
        var t = text
        for (w in words) for (heard in listOf(w.word) + w.heardAs.split(',')) {
            if (heard.isNotBlank()) t = phrase(heard).replace(t) { w.word }
        }
        return t
    }

    /** Replaces spoken triggers by their text. A dictation that is nothing but the trigger becomes exactly the text. */
    fun expand(text: String, snippets: List<Snippet>): String {
        for (s in snippets) {
            if (s.trigger.isNotBlank() && Regex(phrase(s.trigger).pattern + """[.!?,…]*""", RegexOption.IGNORE_CASE).matches(text.trim())) return s.text
        }
        var t = text
        for (s in snippets.sortedByDescending { it.trigger.length }) if (s.trigger.isNotBlank()) t = phrase(s.trigger).replace(t) { s.text }
        return t
    }

    /** Matches whole words only, with any spacing or punctuation between them. */
    private fun phrase(p: String): Regex {
        val words = p.trim().split(Regex("""[\s,.]+""")).filter { it.isNotEmpty() }.joinToString("""[\s,.]+""") { Regex.escape(it) }
        return Regex("""(?<![\p{L}\p{M}\p{N}])$words(?![\p{L}\p{M}\p{N}])""", RegexOption.IGNORE_CASE)
    }

    /** Adapts text to where it lands: a space after a word, no capital in the middle of a sentence. */
    fun fit(text: String, before: String): String {
        if (text.isEmpty() || before.isEmpty()) return text
        val last = before.last()
        if (last.isWhitespace() || last in "([{\"'“‘/@#" || !spaced(text.first()) || !spaced(last)) return text
        return if (text.first() in ".,!?;:)") text else " $text"
    }

    /** Chinese, Japanese, Thai, Lao, Khmer and Burmese are written without spaces between words. */
    private fun spaced(c: Char) = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
        -> false
        else -> c !in "。，、？！"
    }
}
