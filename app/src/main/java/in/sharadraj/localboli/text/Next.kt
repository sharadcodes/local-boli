package `in`.sharadraj.localboli.text

import java.nio.ByteBuffer

/**
 * Which words follow which, counted in what people say; see scripts/make-predictions.py for the [data]. Words are
 * their lines in the word list.
 */
class Next(data: ByteArray) {
    private val table = ByteBuffer.wrap(data).asCharBuffer()
    private var at = 0
    private val one = read(1)
    private val two = read(2)

    /** Where the entry for some words before begins, sorted by those words. */
    private class Part(val keys: IntArray, val places: IntArray)

    private fun read(words: Int): Part {
        val n = table[at++].code
        val keys = IntArray(n)
        val places = IntArray(n)
        for (i in 0 until n) {
            repeat(words) { keys[i] = keys[i] * WORDS + table[at++].code }
            places[i] = at
            at += table[at].code + 1
        }
        return Part(keys, places)
    }

    private fun Part.find(key: Int): List<Int> {
        val p = keys.binarySearch(key).let { if (it < 0) return emptyList() else places[it] }
        return List(table[p].code) { table[p + 1 + it].code }
    }

    /** What may follow, the likeliest first. [far]: the word before [near], if there is one in this sentence. */
    fun after(near: Int, far: Int? = null): List<Int> =
        ((if (far == null) emptyList() else two.find(near * WORDS + far)) + one.find(near)).distinct()

    private companion object { const val WORDS = 32_768 }
}
