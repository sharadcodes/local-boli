package `in`.sharadraj.localboli.service

import `in`.sharadraj.localboli.engine.baseCode
import `in`.sharadraj.localboli.text.Glide
import java.util.Locale

/** What a key does, if it is not writing its own text. */
enum class Act { Text, Shift, Delete, Symbols, MoreSymbols, Letters, Language, Emoji, Space, Enter }

/** [others]: what holding the key offers, the likeliest first. [shifted]: null where shift simply makes a capital. */
class Key(val text: String, val act: Act = Act.Text, val width: Float = 1f, val others: List<String> = emptyList(), val shifted: String? = null) {
    /** Every single letter that this key can write, its own first. */
    fun letters(): String = (listOf(text, shifted.orEmpty()) + others).filter { it.length == 1 && !it[0].isDigit() }.joinToString("").lowercase()
}

/** The letters of one language, as on its usual keyboards. Rows are split at spaces. */
class Layout(val language: String, private val rows: List<String>, private val shifted: List<String>? = null, private val accents: Map<String, String> = emptyMap(), val stop: String = ".") {
    /** Scripts without capitals have a second set of letters behind shift instead. */
    val capitals get() = shifted == null
    val locale: Locale = Locale.forLanguageTag(language)
    /** Writes Hindi, though its letters are Latin. */
    val isHinglish get() = language == HINGLISH

    /** [bottom]: the row of the space bar. [money]: the sign of the country's money if signs are behind the letters, or null. */
    fun keys(numberRow: Boolean, bottom: List<Key>, money: String? = null): List<List<Key>> {
        val letters = rows.mapIndexed { r, row ->
            val above = shifted?.get(r)?.split(' ')
            row.split(' ').mapIndexed { i, c ->
                val digit = if (r == 0 && !numberRow && i < 10) listOf(DIGITS[i]) else emptyList()
                val sign = if (money == null) emptyList() else listOfNotNull(SIGNS.getOrNull(r)?.getOrNull(i)?.let { if (it == "$") money else it })
                val needed = accents[c].orEmpty().split(' ')
                val extra = (needed + if (capitals) LATIN[c].orEmpty().split(' ') else emptyList()).filter { it.isNotEmpty() && it != c }
                // letters that a language cannot do without come before signs
                val more = if (capitals && c !in accents) sign + extra else extra + sign
                Key(c, others = (digit + listOfNotNull(above?.get(i)) + more).distinct(), shifted = above?.get(i))
            }
        }
        val side = (letters[0].size - letters[2].size) / 2f
        return listOfNotNull(
            if (numberRow) DIGITS.map { Key(it, others = FRACTIONS[it].orEmpty()) } else null,
            letters[0], letters[1],
            listOf(Key("", Act.Shift, side)) + letters[2] + Key("", Act.Delete, side),
            bottom,
        )
    }

    /** How many letters wide the keyboard is. */
    val columns = rows.maxOf { it.split(' ').size }

    /** Where the letters are, for [Glide]; as [KeysView] places them, without the row of numbers. */
    fun places(): List<Glide.Key> = keys(false, emptyList()).take(3).flatMapIndexed { y, row ->
        var x = (columns - row.sumOf { it.width.toDouble() }.toFloat()) / 2
        row.mapNotNull { k ->
            val middle = x + k.width / 2
            x += k.width
            if (k.act == Act.Text) Glide.Key(k.letters(), middle, y + 0.5f) else null
        }
    }

    companion object {
        const val HINGLISH = "hi-latn"
        /** What is behind the letters of the second and the third row. */
        private val SIGNS = listOf(emptyList(), "@ # $ _ & - + ( ) / =".split(' '), "* \" ' : ; ! ? ~ |".split(' '))
        private val DIGITS = "1 2 3 4 5 6 7 8 9 0".split(' ')
        private val FRACTIONS = mapOf("1" to listOf("½", "¼", "¹"), "2" to listOf("²", "⅔"), "3" to listOf("³", "¾"))
        private val LATIN = mapOf(
            "a" to "à á â ä ã å ā æ", "c" to "ç ć č", "d" to "ď đ", "e" to "é è ê ë ē ę", "g" to "ğ", "i" to "í ì î ï ī ı", "l" to "ł", "n" to "ñ ń ň", "o" to "ó ò ô ö õ ø ō œ",
            "r" to "ř", "s" to "ß ś š ş", "t" to "ť þ", "u" to "ú ù û ü ū", "y" to "ý ÿ", "z" to "ž ź ż",
        )
        private val QWERTY = listOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m")

        private val all = listOf(
            Layout("en", QWERTY),
            Layout(HINGLISH, QWERTY),
            Layout("es", listOf(QWERTY[0], "a s d f g h j k l ñ", QWERTY[2]), accents = mapOf("u" to "ú ü")),
            Layout("pt", QWERTY, accents = mapOf("a" to "ã á â à", "e" to "é ê", "o" to "õ ó ô")),
            Layout("fr", listOf("a z e r t y u i o p", "q s d f g h j k l m", "w x c v b n '"), accents = mapOf("a" to "à â æ", "e" to "é è ê ë", "i" to "î ï", "o" to "ô œ", "u" to "ù û ü")),
            Layout("de", listOf("q w e r t z u i o p ü", "a s d f g h j k l ö ä", "y x c v b n m")),
            Layout("ru", listOf("й ц у к е н г ш щ з х", "ф ы в а п р о л д ж э", "я ч с м и т ь б ю"), accents = mapOf("е" to "ё", "ь" to "ъ")),
            // InScript, India's standard: vowels left, consonants right
            Layout(
                "hi", listOf("ौ ै ा ी ू ब ह ग द ज ड", "ो े ् ि ु प र क त च ट", "ं म न व ल स य"),
                listOf("औ ऐ आ ई ऊ भ ङ घ ध झ ढ", "ओ ए अ इ उ फ ऋ ख थ छ ठ", "ँ ण ञ श ळ ष ः"),
                mapOf("ा" to "ॉ ऑ", "ं" to "ॐ", "े" to "ॅ", "ु" to "ृ", "्" to "़", "ड" to "ड़ ढ़", "ज" to "ज्ञ ज़", "क" to "क्ष क़", "त" to "त्र", "स" to "श श्र", "प" to "फ़", "र" to "ृ र्"),
                stop = "।",
            ),
        )

        /** The layouts for [languages], in their order. There is always one with Latin letters, for addresses and passwords. */
        fun of(languages: List<String>, hinglish: Boolean = false): List<Layout> {
            val own = languages.mapNotNull { l -> all.find { it.language == baseCode(l) } }.distinct()
            return (if (own.any { it.language != "hi" && it.language != "ru" }) own else own + all[0]) + if (hinglish) listOf(all[1]) else emptyList()
        }

        /** Two pages of signs, and what belongs around them. */
        fun signs(more: Boolean, bottom: List<Key>): List<List<Key>> = listOf(
            if (more) keys("~ ` | • √ π ÷ × § ∆") else DIGITS.map { Key(it, others = FRACTIONS[it].orEmpty()) },
            if (more) keys("€ £ ¥ $ ¢ ^ ° = { }") else keys("@ # ₹ _ & - + ( ) /", mapOf("₹" to "$ € £ ¥ ¢", "-" to "– — ·", "+" to "±", "(" to "< { [", ")" to "> } ]", "#" to "№")),
            listOf(Key(if (more) "?123" else "=\\<", if (more) Act.Symbols else Act.MoreSymbols, 1.5f)) +
                (if (more) keys("\\ © ® ™ [ ] %") else keys("* \" ' : ; ! ?", mapOf("*" to "† ★", "\"" to "“ ” „ « »", "'" to "‘ ’ ‚", "!" to "¡", "?" to "¿ ‽"))) + Key("", Act.Delete, 1.5f),
            bottom,
        )

        /** For numbers, phone numbers, dates and PINs. */
        fun numbers(): List<List<Key>> = listOf(
            keys("1 2 3") + Key("-", others = listOf("(", ")", "/")),
            keys("4 5 6") + Key("+", others = listOf("*", "#")),
            keys("7 8 9") + Key("", Act.Delete),
            listOf(Key(".", others = listOf(",", ":", "/")), Key("0", others = listOf("+")), Key("", Act.Space), Key("", Act.Enter)),
        )

        private fun keys(row: String, others: Map<String, String> = emptyMap()) = row.split(' ').map { Key(it, others = others[it]?.split(' ').orEmpty()) }
    }
}
