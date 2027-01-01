package `in`.sharadraj.localboli.text

import kotlin.math.hypot
import kotlin.math.ln

/**
 * Looks over the shoulder of someone who types in one language: completes words, mends slips and says what may come
 * next. Nothing of it is kept. [known]: more words that are no mistakes, in small letters. [places]: where the letters
 * are, because fingers miss to the side. [hinglish]: for people who also write Hindi in Latin letters.
 * [capitalsAreNames]: so in most languages, not in German.
 */
class Typist(private val words: Words, private val next: Next?, private val known: Set<String>, private val places: List<Glide.Key>, private val hinglish: Hinglish? = null, private val capitalsAreNames: Boolean = true) {
    private val index = HashMap<String, Int>(words.list.size * 2).also { map -> words.list.forEachIndexed { i, w -> map.putIfAbsent(w.lowercase(), i) } }
    private val exact = words.list.toHashSet()

    /** Places of the words that may follow [before], which ends where a word starts. */
    fun likely(before: String): List<Int> {
        if (next == null) return emptyList()
        val sentence = before.takeLastWhile { it !in ENDS }
        if (sentence.isNotEmpty() && !sentence.last().isWhitespace()) return emptyList()
        val said = sentence.trim().split(SPACES).takeLast(2).map { index[it.lowercase().replace('’', '\'').trim(',', ';', ':', '"', '(', ')')] }
        val near = said.lastOrNull() ?: return emptyList()
        return next.after(near, said.takeIf { it.size > 1 }?.first())
    }

    fun next(before: String, count: Int = 3): List<String> = likely(before).take(count).map { words.list[it] }

    /** What [typed] may become, after [before]. */
    fun suggest(typed: String, before: String, own: List<String>, count: Int = 3) = words.suggest(typed, own, count, likely(before))

    /** What [typed] was surely meant to be, or null when it may stay. */
    fun mend(typed: String, before: String, own: List<String>): String? {
        val small = typed.lowercase().replace('’', '\'')
        // "USA", "iPhone" and names of one's own are meant as they are
        if (typed.drop(1).any { it.isUpperCase() } || own.any { it.equals(typed, ignoreCase = true) }) return null
        if (capitalsAreNames && typed[0].isUpperCase() && before.trimEnd().isNotEmpty() && before.takeLastWhile { it.isWhitespace() || it in ENDS }.none { it in ENDS }) return null
        index[small]?.let { i ->
            val w = words.list[i]
            // "dont" is common, but still wrong
            if (small !in known) words.same(words.plain(small)).firstOrNull { it.lowercase() != small }?.let { if (index.getValue(it.lowercase()) * 10 < i) return words.like(typed, it) }
            // "i" and "paris", unless it is another word too
            return if (typed == small && w != small && small !in exact && small !in known && hinglish?.knows(small) != true) w else null
        }
        if (hinglish?.knows(small) == true) return null
        val plain = words.plain(small)
        if (plain.length < 2) return null
        // "l'histoire" and "qu'elle" are two words; what is left of "we'll" is none
        val cut = small.lastIndexOf('\'') + 1
        if (cut > 0) return if (small.length - cut < 3) null else mend(typed.drop(cut), "", own)?.let { typed.take(cut) + it }
        val twin = words.same(plain).firstOrNull()
        // "dont" is some name, but that is not what anybody means
        if (small in known) return twin?.takeIf { '\'' in it && index.getValue(it.lowercase()) < COMMON }?.let { words.like(typed, it) }
        if (twin != null) return words.like(typed, twin)
        if (plain.length < 3) return null
        val fits = likely(before)
        var best: String? = null
        var (first, second) = Float.MAX_VALUE to Float.MAX_VALUE
        words.slips(plain) { text, other, rank ->
            val cost = ln(rank + 20f) * HABIT + slip(plain, other) - if (rank in fits) CONTEXT else 0f
            if (cost < first) { second = first; first = cost; best = text } else if (cost < second) second = cost
        }
        val limit = LIMITS[minOf(plain.length, 6) - 3]
        return best?.takeIf { first < limit && second - first > CLEAR }?.let { words.like(typed, it) }
    }

    /** How unlikely it is that someone who meant [b] has written [a], which is one slip away. */
    private fun slip(a: String, b: String): Float {
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        // hardly anybody gets the first letter wrong
        val start = if (i == 0) 2f else 0f
        return start + when {
            a.length > b.length -> if (i > 0 && a[i] == a[i - 1]) 0.6f else if (i > 0 && near(a[i], a[i - 1]) || i < b.length && near(a[i], b[i])) 1.6f else 3f
            a.length < b.length -> if (i > 0 && b[i] == b[i - 1]) 0.6f else 1.8f
            i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] -> 0.8f
            near(a[i], b[i]) -> 1.4f
            a[i] in VOWELS && b[i] in VOWELS -> 1.6f
            else -> 4f
        }
    }

    private fun near(a: Char, b: Char): Boolean {
        val x = places.find { it.letters.firstOrNull() == a } ?: return false
        val y = places.find { it.letters.firstOrNull() == b } ?: return false
        return hypot(x.x - y.x, x.y - y.y) < 1.3f
    }

    private companion object {
        const val ENDS = ".?!।\n…"
        const val VOWELS = "aeiouyаеиоуы"
        val SPACES = Regex("\\s+")
        // Chosen with common misspellings, and with texts in which nothing may be changed.
        const val HABIT = 0.6f
        const val CONTEXT = 4f
        const val CLEAR = 1.2f
        /** For words of 3, 4, 5 and more letters. */
        val LIMITS = floatArrayOf(3.9f, 5.2f, 6.5f, 7.5f)
        const val COMMON = 3000
    }
}
