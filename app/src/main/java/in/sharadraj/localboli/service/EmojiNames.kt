package `in`.sharadraj.localboli.service

import android.content.Context
import java.util.Locale

/** Finds emoji by what they are called, in [language] and in English. Slow to make. */
class EmojiNames(context: Context, language: String) {
    private class Named(val emoji: String, val names: List<String>)

    private val order = Emoji.groups.flatMap { it.second }.withIndex().associate { (i, e) -> e.replace("\uFE0F", "") to (i to e) }
    /** Flags are called like their countries. */
    private val flags = Emoji.groups.last().second.filter { it.codePointAt(0) in 0x1F1E6..0x1F1FF }.map { f ->
        val country = Locale("", f.codePoints().toArray().map { 'A' + (it - 0x1F1E6) }.joinToString(""))
        Named(f, listOf(language, "en").distinct().map { country.getDisplayCountry(Locale.forLanguageTag(it)).lowercase() })
    }
    private val all = listOf(language, "en").distinct().flatMap { l ->
        context.assets.open("emoji/$l.txt").bufferedReader().useLines { lines ->
            lines.mapNotNull { line -> order[line.substringBefore(' ').replace("\uFE0F", "")]?.let { Named(it.second, line.substringAfter(' ').split('|')) } }.toList()
        }
    } + flags

    fun find(wanted: String, count: Int = 40): List<String> {
        val words = wanted.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return all.mapNotNull { n ->
            // a whole name counts more than the beginning of one, and most of all what the emoji is called first
            val scores = words.map { w ->
                n.names.withIndex().minOfOrNull { (i, name) -> if (name == w) (if (i == 0) 0 else if (w in n.names[0].split(' ')) 1 else 2) else if (name.startsWith(w)) 3 else if (name.split(' ', '-').any { it.startsWith(w) }) 4 else 9 } ?: 9
            }
            if (scores.any { it == 9 }) null else n.emoji to scores.sum()
        }.sortedWith(compareBy({ it.second }, { order.getValue(it.first.replace("\uFE0F", "")).first })).map { it.first }.distinct().take(count)
    }
}
