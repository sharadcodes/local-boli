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

    /**
     * Mends names that were heard almost right, "Ashwaria" for "Aishwarya". [isWord]: what people also write, which is left
     * alone, as is anything short: "Nabin" is not a slip for "Nabina".
     */
    fun names(text: String, words: List<DictionaryWord>, isWord: (String) -> Boolean): String {
        val names = words.map { it.word }.filter { w -> w.length > 3 && w.all { it.isLetter() && it.code < 0x250 } }
        if (names.isEmpty()) return text
        val sounds = names.map { it to heard(it) }
        return LATIN_WORD.replace(text) { m ->
            val w = m.value
            val small = w.lowercase()
            if (w.length < 4 || names.any { it.equals(w, true) } || isWord(small)) return@replace w
            val sound = heard(w)
            val (name, off) = sounds.map { (n, s) -> n to slips(sound, s) }.minBy { it.second }
            val length = minOf(sound.length, heard(name).length)
            if (off <= (if (length >= 8) 2 else if (length >= 6) 1 else 0)) name else w
        }
    }

    private fun heard(name: String) = Hinglish.sound(name.lowercase()).replace('y', 'i')
    private val LATIN_WORD = Regex("[a-zA-Z\u00C0-\u024F]+")

    /** How many letters differ. Another beginning is another name. */
    private fun slips(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty() || a[0] != b[0]) return Int.MAX_VALUE
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length]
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
