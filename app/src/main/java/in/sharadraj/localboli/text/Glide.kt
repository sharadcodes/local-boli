package `in`.sharadraj.localboli.text

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

/**
 * Finds the word that a finger has drawn by sliding from letter to letter. Everything is measured in keys: one key is 1
 * wide and 1 high. [words]: the commonest first. [keys]: the letters each key writes, and where its middle is.
 */
class Glide(words: List<String>, keys: List<Key>, private val plain: (String) -> String) {
    class Key(val letters: String, val x: Float, val y: Float)
    class Point(val x: Float, val y: Float)
    private class Word(val text: String, val path: IntArray, val rank: Int)

    private val keys = keys.map { Key(it.letters, it.x, it.y * UPRIGHT) }
    private val keyOf = HashMap<Char, Int>().also { map ->
        // a letter with a key of its own belongs there, even if another key offers it too
        keys.forEachIndexed { i, k -> k.letters.firstOrNull()?.let { map.putIfAbsent(it, i) } }
        keys.forEachIndexed { i, k -> for (c in k.letters) map.putIfAbsent(c, i) }
    }

    private val byFirst: Map<Int, List<Word>> = words.mapIndexedNotNull { i, w -> path(w)?.let { Word(w, it, i) } }.groupBy { it.path[0] }

    /** The keys a finger passes for [word], or null if it cannot be drawn. */
    private fun path(word: String): IntArray? {
        val found = ArrayList<Int>()
        for (c in word.lowercase()) {
            if (c == '\'' || c == '’' || c == '-') continue
            val k = keyOf[c] ?: plain(c.toString()).singleOrNull()?.let { keyOf[it] } ?: return null
            if (found.lastOrNull() != k) found += k
        }
        return if (found.size < 2) null else found.toIntArray()
    }

    /** The likeliest words for what was drawn, the best first. [own]: the user's words. */
    fun find(line: List<Point>, own: List<String> = emptyList(), count: Int = 4): List<String> {
        if (line.size < 2) return emptyList()
        val drawn = line.map { Point(it.x, it.y * UPRIGHT) }
        val length = length(drawn)
        val steps = even(drawn, length)
        val (first, last) = drawn.first() to drawn.last()
        val starts = keys.indices.filter { near(keys[it], first) }
        val mine = own.mapNotNull { w -> path(w)?.takeIf { it[0] in starts }?.let { Word(w, it, OWN_RANK) } }
        val found = ArrayList<Pair<String, Float>>()
        for (w in starts.flatMap { byFirst[it].orEmpty() } + mine) {
            if (!near(keys[w.path.last()], last)) continue
            val ideal = w.path.map { Point(keys[it].x, keys[it].y) }
            val long = length(ideal)
            if (abs(long - length) > 1.2f + 0.3f * maxOf(long, length)) continue
            val even = even(ideal, long)
            // people aim best where they start and stop
            val ends = square(ideal.first(), first) + square(ideal.last(), last)
            found += w.text to (distance(steps, even) * CARE + shape(steps, even) * SHAPE + ends * ENDS + ln(w.rank + 3f) * HABIT)
        }
        return found.sortedBy { it.second }.map { it.first }.distinct().take(count)
    }

    private fun near(k: Key, p: Point) = hypot(k.x - p.x, k.y - p.y) < REACH

    private fun square(a: Point, b: Point) = (a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y)

    private fun length(l: List<Point>): Float {
        var sum = 0f
        for (i in 1 until l.size) sum += hypot(l[i].x - l[i - 1].x, l[i].y - l[i - 1].y)
        return sum
    }

    /** The same line as [STEPS] points at equal distances: x, y, x, y… */
    private fun even(l: List<Point>, length: Float): FloatArray {
        val out = FloatArray(STEPS * 2)
        var i = 1
        var passed = 0f
        for (s in 0 until STEPS) {
            val goal = length * s / (STEPS - 1)
            var part = hypot(l[i].x - l[i - 1].x, l[i].y - l[i - 1].y)
            while (i < l.size - 1 && passed + part < goal) {
                passed += part
                i++
                part = hypot(l[i].x - l[i - 1].x, l[i].y - l[i - 1].y)
            }
            val t = if (part == 0f) 0f else ((goal - passed) / part).coerceIn(0f, 1f)
            out[2 * s] = l[i - 1].x + (l[i].x - l[i - 1].x) * t
            out[2 * s + 1] = l[i - 1].y + (l[i].y - l[i - 1].y) * t
        }
        return out
    }

    /** How far apart two lines are on average, where one may run a little ahead of the other. */
    private fun distance(a: FloatArray, b: FloatArray): Float {
        var before = FloatArray(STEPS) { Float.MAX_VALUE }
        var row = FloatArray(STEPS)
        for (i in 0 until STEPS) {
            row.fill(Float.MAX_VALUE)
            for (j in maxOf(0, i - SLACK)..min(STEPS - 1, i + SLACK)) {
                val d = hypot(a[2 * i] - b[2 * j], a[2 * i + 1] - b[2 * j + 1])
                val best = if (i == 0 && j == 0) 0f else min(before[j], min(if (j > 0) before[j - 1] else Float.MAX_VALUE, if (j > 0) row[j - 1] else Float.MAX_VALUE))
                if (best < Float.MAX_VALUE) row[j] = best + d
            }
            before = row.also { row = before }
        }
        return before[STEPS - 1] / STEPS
    }

    /** How different two lines are, wherever they lie: a hand may be off by the same amount all along. */
    private fun shape(a: FloatArray, b: FloatArray): Float {
        var x = 0f
        var y = 0f
        for (i in 0 until STEPS) { x += a[2 * i] - b[2 * i]; y += a[2 * i + 1] - b[2 * i + 1] }
        x /= STEPS
        y /= STEPS
        var sum = 0f
        for (i in 0 until STEPS) sum += hypot(a[2 * i] - b[2 * i] - x, a[2 * i + 1] - b[2 * i + 1] - y)
        return sum / STEPS
    }

    private companion object {
        const val STEPS = 40
        const val SLACK = 6
        /** How far from a key the finger may start and end. */
        const val REACH = 1.8f
        /** Fingers keep to a row better than to a column. */
        const val UPRIGHT = 1.5f

        // How much counts what: where the line is, what it looks like, where it starts and stops, how common the word is.
        // Chosen with some of the swipes that people gave to swipe.futo.org, and checked with others.
        const val CARE = 9f
        const val SHAPE = 3f
        const val ENDS = 1f
        const val HABIT = 0.8f
        const val OWN_RANK = 300
    }
}
