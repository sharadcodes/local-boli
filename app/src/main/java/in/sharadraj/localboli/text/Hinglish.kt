package `in`.sharadraj.localboli.text

/**
 * Hindi typed in Latin letters, "kaise ho", and what it is in Hindi: "कैसे हो". [spellings]: lines with a spelling and the
 * places of the words in [hindi] it may stand for, sorted by spelling; see scripts/make-predictions.py.
 */
class Hinglish(private val spellings: List<String>, private val hindi: List<String>, private val english: (String) -> Boolean) {
    private val keys = Array(spellings.size) { spellings[it].substringBefore(' ') }
    /** People agree on the sounds more than on the letters. */
    private val bySound: Map<String, IntArray> = HashMap<String, IntArray>().also { map ->
        for (i in keys.indices) map.merge(sound(keys[i]), words(i)) { a, b -> if (a.size > 8) a else (a + b).distinct().sorted().toIntArray() }
    }

    private fun words(i: Int) = spellings[i].split(' ').drop(1).map { it.toInt() }.toIntArray()
    private fun find(spelling: String) = keys.binarySearch(spelling)

    /** Whether people write a Hindi word like this. */
    fun knows(word: String) = word.length > 1 && find(word.lowercase()) >= 0

    /** What [typed] may be in Hindi, the likeliest first. [likely]: words that fit what stands before. */
    fun convert(typed: String, likely: List<Int> = emptyList()): List<String> {
        val t = typed.lowercase().filter { it in 'a'..'z' }.ifEmpty { return emptyList() }
        val exact = find(t).let { if (it >= 0) words(it).toList() else emptyList() }
        val sounds = bySound[sound(t)]?.toList().orEmpty()
        // "meeting" and "office" stay what they are
        if (exact.isEmpty() && english(t)) return listOf(typed) + sounds.map { hindi[it] }.take(2)
        val all = (exact + sounds).distinct()
        val first = likely.firstOrNull { it in exact } ?: all.firstOrNull()
        return (listOfNotNull(first?.let { hindi[it] }) + all.map { hindi[it] } + spell(t)).distinct().take(4)
    }

    /** Words whose spelling begins like [typed]. */
    fun complete(typed: String, count: Int): List<String> {
        val t = typed.lowercase()
        if (t.length < 2) return emptyList()
        var i = find(t).let { if (it < 0) -it - 1 else it }
        val found = ArrayList<Int>()
        while (i < keys.size && keys[i].startsWith(t)) { if (keys[i] != t) found += words(i).first(); i++ }
        return found.distinct().sorted().take(count).map { hindi[it] }
    }

    /** All spellings, for [Glide]: those of the commonest word first. */
    fun drawable(): List<String> = keys.indices.sortedBy { words(it).first() }.map { keys[it] }

    companion object {
        private val SAME = listOf("aa" to "a", "ee" to "i", "ii" to "i", "oo" to "u", "uu" to "u", "ou" to "au", "ph" to "f", "chh" to "ch", "ck" to "k", "sh" to "s", "ei" to "ai", "ey" to "e", "ay" to "ai", "w" to "v", "z" to "j", "q" to "k", "x" to "ks", "m" to "n")

        /** The same for spellings that sound alike. */
        internal fun sound(s: String): String {
            var t = s
            for ((a, b) in SAME) t = t.replace(a, b)
            return buildString { for (c in t) if (isEmpty() || last() != c) append(c) }
        }

        private val CONSONANTS = mapOf(
            "chh" to "छ", "kh" to "ख", "gh" to "घ", "ch" to "च", "jh" to "झ", "th" to "थ", "dh" to "ध", "ph" to "फ", "bh" to "भ", "sh" to "श", "gy" to "ज्ञ", "k" to "क", "g" to "ग", "c" to "क",
            "j" to "ज", "t" to "त", "d" to "द", "n" to "न", "p" to "प", "f" to "फ़", "b" to "ब", "m" to "म", "y" to "य", "r" to "र", "l" to "ल", "v" to "व", "w" to "व", "s" to "स", "h" to "ह", "z" to "ज़", "q" to "क़", "x" to "क्स",
        )
        private val VOWELS = mapOf(
            "aa" to ("आ" to "ा"), "ai" to ("ऐ" to "ै"), "au" to ("औ" to "ौ"), "ee" to ("ई" to "ी"), "ii" to ("ई" to "ी"), "oo" to ("ऊ" to "ू"), "uu" to ("ऊ" to "ू"),
            "a" to ("अ" to ""), "i" to ("इ" to "ि"), "u" to ("उ" to "ु"), "e" to ("ए" to "े"), "o" to ("ओ" to "ो"),
        )

        /** Letter by letter, for names and whatever is in no list. */
        internal fun spell(t: String): String = buildString {
            var i = 0
            var open = false // a consonant that may still get a vowel
            while (i < t.length) {
                val c = (3 downTo 1).firstNotNullOfOrNull { n -> t.substring(i, minOf(i + n, t.length)).takeIf { it in CONSONANTS } }
                if (c != null) {
                    val last = t.length == i + c.length
                    // "n" before another consonant is a dot above, "ghanta"
                    if (c == "n" && !last && i > 0 && t[i + 1] !in "aeiouynh") { append('ं'); open = false; i++; continue }
                    if (open && (t[i - 1] == t[i] || c in listOf("r", "y", "v"))) append('्')
                    append(CONSONANTS.getValue(c))
                    open = true
                    i += c.length
                    continue
                }
                val v = (2 downTo 1).firstNotNullOfOrNull { n -> t.substring(i, minOf(i + n, t.length)).takeIf { it in VOWELS } } ?: return@buildString
                val end = t.length == i + v.length
                val (alone, sign) = VOWELS.getValue(v)
                // at the end of a word, "a" and "i" are long: "priya", "rani"
                append(if (!open) alone else if (end && v == "a") "ा" else if (end && v == "i") "ी" else sign)
                open = false
                i += v.length
            }
        }
    }
}
