package `in`.sharadraj.localboli.text

import java.text.Normalizer

/**
 * Hindi in Latin letters, the way people write it in chats: "कल की meeting" becomes "kal ki meeting". [table]: lines with a
 * word and its spelling, for those that the rules get wrong; see scripts/make-predictions.py.
 */
class Romanizer(table: List<String>) {
    private val known = HashMap<String, String>(table.size * 2).also { m -> for (l in table) m[l.substringBefore(' ')] = l.substringAfter(' ') }

    /** [names] are written the user's way: पूजा is "Pooja" for whoever has that in their dictionary. */
    fun write(text: String, names: List<String> = emptyList()): String {
        if (text.none { it in '\u0900'..'\u097F' }) return text
        val own = names.filter { n -> n.length > 2 && n.all { it.code < 0x250 && it.isLetter() } }.associateBy { Hinglish.sound(it.lowercase()) }
        val latin = HINDI.replace(Normalizer.normalize(text, Normalizer.Form.NFC)) { m ->
            word(m.value).let { own[Hinglish.sound(it)] ?: it }
        }.replace('।', '.').replace('॥', '.').map { if (it in '०'..'९') '0' + (it - '०') else it }.joinToString("")
        return STARTS.replace(latin) { it.value.uppercase() }
    }

    private fun word(raw: String): String {
        val w = raw.filter { it != '\u200C' && it != '\u200D' }
        // the same word may be written with or without its dots
        return known[w] ?: known[w.replace("\u093C", "")] ?: known[w.replace('ँ', 'ं')] ?: spell(w)
    }

    internal companion object {
        private val HINDI = Regex("[\u0900-\u0963\u0970-\u097F\u200C\u200D]+")
        private val STARTS = Regex("""(?:^|[.?!]\s+|\n)\p{Ll}""")
        private val VOWELS = mapOf('अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e")
        private val SIGNS = mapOf('ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e")
        private val LETTERS = "कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळ".toList().zip("k kh g gh n ch chh j jh n t th d dh n t th d dh n p f b bh m y r l v sh sh s h l".split(' ')).toMap()
        private val DOTTED = mapOf('क' to "q", 'ख' to "kh", 'ग' to "g", 'ज' to "z", 'ड' to "d", 'ढ' to "dh", 'फ' to "f")

        private class Sound(val letters: String, val open: Boolean) { val vowel get() = letters.last() in "aeiou" }

        /** Letter by letter; "chatty" in scripts/make-predictions.py. */
        fun spell(word: String): String {
            val sounds = ArrayList<Sound>()
            var i = 0
            while (i < word.length) {
                val c = word[i]
                val letter = LETTERS[c]
                when {
                    letter != null -> {
                        val dotted = word.getOrNull(i + 1) == '\u093C'
                        if (dotted) i++
                        val next = word.getOrNull(i + 1)
                        val sign = SIGNS[next]
                        sounds += Sound((if (dotted) DOTTED[c] ?: letter else letter) + sign.orEmpty(), sign == null && next != '्')
                        if (sign != null || next == '्') i++
                    }
                    c in VOWELS -> sounds += Sound(if (c != 'आ' || i == 0 && word.length < 3) VOWELS.getValue(c) else "a", false)
                    c == 'ं' || c == 'ँ' -> sounds += Sound("n", false)
                    c == 'ः' -> sounds += Sound("h", false)
                }
                i++
            }
            val out = StringBuilder()
            sounds.forEachIndexed { n, s ->
                val before = sounds.getOrNull(n - 1)
                val after = sounds.getOrNull(n + 1)
                // the last "a" is silent, and so is one between a vowel and a syllable with a vowel
                var silent = after == null && sounds.size > 1
                if (before != null && after != null && s.open && (before.vowel || before.open) && after.vowel && after.letters[0] !in "aeioun") {
                    silent = !(before.open && n > 1 && !out.endsWith("a"))
                }
                out.append(s.letters)
                if (s.open && !silent) out.append('a')
            }
            return out.toString()
        }
    }
}
