package `in`.sharadraj.localboli.text

import java.text.Normalizer
import java.util.Locale

/** A language's words, from a list with the commonest word first. */
class Words(val list: List<String>, private val locale: Locale) {
    private class Word(val text: String, val plain: String, val rank: Int)

    private val words = list.mapIndexed { i, w -> Word(w, plain(w), i) }.sortedBy { it.plain }

    /** Without capitals, accents and apostrophes, so that "cafe" finds "café" and "dont" finds "don't". */
    internal fun plain(w: String): String {
        val small = w.lowercase(locale).filter { it != '\'' && it != '’' }
        return if (small.all { it < '\u0080' } || small.any { it in '\u0900'..'\u097f' }) small else Normalizer.normalize(small, Normalizer.Form.NFD).replace(MARKS, "")
    }

    /**
     * Up to [count] words that [typed] may become or may have been meant as. [own]: the user's words, which go first.
     * [likely]: the places of words that fit what stands before.
     */
    fun suggest(typed: String, own: List<String> = emptyList(), count: Int = 3, likely: List<Int> = emptyList()): List<String> {
        if (typed.isEmpty()) return emptyList()
        val p = plain(typed).ifEmpty { return emptyList() }
        val found = ArrayList<Pair<String, Int>>()
        var i = words.binarySearchBy(p) { it.plain }.let { if (it < 0) -it - 1 else it }
        while (i > 0 && words[i - 1].plain == p) i--
        var known = false
        while (i < words.size && words[i].plain.startsWith(p)) {
            val w = words[i++]
            if (w.plain == p) known = true
            found += w.text to w.rank
        }
        // Only what is no word can be a slip, and hardly if common words begin like it.
        val later = if (found.any { it.second < COMMON }) words.size else 0
        if (!known && p.length >= 3) for (w in words) if (oneSlip(p, w.plain)) found += w.text to w.rank + later
        return (own.filter { plain(it).startsWith(p) } + found.sortedBy { (_, rank) -> likely.indexOf(rank).let { if (it >= 0) it - likely.size else rank } }.take(count + 1).map { it.first })
            .map { like(typed, it) }.filter { it != typed }.distinct().take(count)
    }

    /** Words that differ from [plain] only in accents, apostrophes and capitals, the commonest first. */
    internal fun same(plain: String): List<String> {
        var i = words.binarySearchBy(plain) { it.plain }.also { if (it < 0) return emptyList() }
        while (i > 0 && words[i - 1].plain == plain) i--
        return generateSequence(i) { it + 1 }.takeWhile { it < words.size && words[it].plain == plain }.map { words[it] }.sortedBy { it.rank }.map { it.text }.toList()
    }

    /** Calls [found] with every word that is one slip from [plain]: the word, its plain form and its place. */
    internal fun slips(plain: String, found: (String, String, Int) -> Unit) { for (w in words) if (oneSlip(plain, w.plain)) found(w.text, w.plain, w.rank) }

    /** Gives [word] the capitals of [typed]. */
    internal fun like(typed: String, word: String) = when {
        typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } && typed.any { it.isUpperCase() } -> word.uppercase(locale)
        typed[0].isUpperCase() -> word.replaceFirstChar { it.titlecase(locale) }
        else -> word
    }

    companion object {
        private const val COMMON = 3000
        private val MARKS = Regex("[\\u0300-\\u036f]")

        /** One letter too many, missing, wrong, or two swapped. */
        fun oneSlip(a: String, b: String): Boolean {
            if (a.length - b.length !in -1..1 || a == b) return false
            var i = 0
            while (i < a.length && i < b.length && a[i] == b[i]) i++
            fun rest(x: Int, y: Int) = a.length - x == b.length - y && a.regionMatches(x, b, y, a.length - x)
            return when {
                a.length > b.length -> rest(i + 1, i)
                a.length < b.length -> rest(i, i + 1)
                else -> rest(i + 1, i + 1) || (i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && rest(i + 2, i + 2))
            }
        }

        /** The word that ends where [before] ends. */
        fun last(before: String): String = before.takeLastWhile { it.isLetter() || it.isMark() || it == '\'' || it == '’' }.trimStart('\'', '’')

        /** Where the last [count] words of [text] begin. Signs between words count as words of their own. */
        fun back(text: String, count: Int): Int {
            fun inWord(c: Char) = c.isLetterOrDigit() || c.isMark() || c == '\'' || c == '’' || c == '\u200d'
            var i = text.length
            repeat(count) {
                while (i > 0 && text[i - 1].isWhitespace()) i--
                if (i == 0) return 0
                val word = inWord(text[i - 1])
                while (i > 0 && !text[i - 1].isWhitespace() && inWord(text[i - 1]) == word) i--
            }
            return i
        }

        private fun Char.isMark() = category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK
    }
}
