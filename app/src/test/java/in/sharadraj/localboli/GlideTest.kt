package `in`.sharadraj.localboli

import `in`.sharadraj.localboli.service.Layout
import `in`.sharadraj.localboli.text.Glide
import `in`.sharadraj.localboli.text.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random

class GlideTest {
    private fun setUp(language: String): Triple<List<String>, List<Glide.Key>, Glide> {
        val list = File("src/main/assets/words/$language.txt").readLines()
        val l = Layout.of(listOf(language)).first()
        val keys = l.places()
        return Triple(list, keys, Glide(list, keys, Words(emptyList(), l.locale)::plain))
    }

    /** A hurried finger: it misses the middle of each key, cuts corners and trembles. */
    private fun draw(word: String, keys: List<Glide.Key>, random: Random, miss: Float): List<Glide.Point> {
        val stops = word.lowercase().mapNotNull { c -> (keys.find { it.letters[0] == c } ?: keys.find { c in it.letters })?.let { Glide.Point(it.x + random.nextGaussian().toFloat() * miss, it.y + random.nextGaussian().toFloat() * miss) } }
        val line = stops.zipWithNext().flatMap { (a, b) -> (0 until 8).map { Glide.Point(a.x + (b.x - a.x) * it / 8, a.y + (b.y - a.y) * it / 8) } } + stops.last()
        return line.indices.map { i ->
            val near = line.subList(maxOf(0, i - 2), minOf(line.size, i + 3)).takeIf { i != 0 && i != line.size - 1 } ?: listOf(line[i])
            Glide.Point(near.map { it.x }.average().toFloat() + random.nextGaussian().toFloat() * 0.03f, near.map { it.y }.average().toFloat() + random.nextGaussian().toFloat() * 0.03f)
        }
    }

    private fun share(language: String, miss: Float): Pair<Float, Float> {
        val (list, keys, glide) = setUp(language)
        val random = Random(7)
        val sample = list.take(3000).filter { w -> w.length >= 2 && w.lowercase().toSet().size >= 2 && '\'' !in w }.shuffled(random).take(400)
        val found = sample.map { w -> glide.find(draw(w, keys, random, miss)).indexOf(w) }
        return found.count { it == 0 } / 400f to found.count { it >= 0 } / 400f
    }

    @Test fun findsWhatWasDrawn() {
        for (l in listOf("en", "hi", "es", "pt", "fr", "de", "ru")) {
            val exact = share(l, 0.12f)
            val hurried = share(l, 0.28f)
            println("GLIDE $l exact=$exact hurried=$hurried")
            assertTrue("$l $exact", exact.first > 0.8f && exact.second > 0.93f)
            assertTrue("$l $hurried", hurried.first > 0.65f && hurried.second > 0.85f)
        }
    }

    @Test fun knowsTheUsersWordsAndIgnoresNonsense() {
        val (_, keys, glide) = setUp("en")
        val random = Random(1)
        assertEquals("Sharad", glide.find(draw("sharad", keys, random, 0.05f), listOf("Sharad")).first())
        assertEquals("hello", glide.find(draw("hello", keys, random, 0.05f)).first())
        assertTrue("don't" in glide.find(draw("dont", keys, random, 0.05f)))
        assertEquals(emptyList<String>(), glide.find(emptyList()))
        val start = System.nanoTime()
        repeat(20) { glide.find(draw("something", keys, random, 0.2f)) }
        println("GLIDE ms=${(System.nanoTime() - start) / 20e6}")
    }
}
