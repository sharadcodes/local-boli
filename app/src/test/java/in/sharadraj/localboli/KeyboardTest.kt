package `in`.sharadraj.localboli

import `in`.sharadraj.localboli.service.Act
import `in`.sharadraj.localboli.service.Key
import `in`.sharadraj.localboli.service.Layout
import `in`.sharadraj.localboli.text.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class KeyboardTest {
    private val languages = listOf("en", "hi", "es", "pt", "fr", "de", "ru")
    private fun list(language: String) = File("src/main/assets/words/$language.txt").readLines()

    @Test fun everyLayoutIsWhole() {
        for (l in Layout.of(languages)) {
            val rows = l.keys(numberRow = true, bottom = listOf(Key("", Act.Space)))
            assertEquals(l.language, 5, rows.size)
            val width = rows[1].size
            for (r in rows.subList(1, 4)) assertTrue("${l.language}: too wide", r.sumOf { it.width.toDouble() } <= width)
            assertTrue("${l.language}: shift too small", rows[3].first().width >= 1)
            val letters = rows.subList(1, 4).flatten().filter { it.act == Act.Text }.map { it.text }
            assertEquals("${l.language}: a letter twice", letters.size, letters.distinct().size)
        }
    }

    /** Whatever the word lists hold can be typed. */
    @Test fun everyCommonLetterCanBeTyped() {
        for (l in Layout.of(languages)) {
            val keys = l.keys(false, emptyList()).flatten().filter { it.act == Act.Text }
            val can = keys.flatMap { listOf(it.text, it.shifted.orEmpty()) + it.others }.joinToString("").toSet()
            val missing = list(l.language).take(5000).joinToString("").lowercase(Locale.ROOT).toSet() - can - setOf('\'', '’', '-')
            // the older, single signs for letters that are typed with a dot
            assertEquals(l.language, emptySet<Char>(), missing.filter { it !in '\u0958'..'\u095f' && it.category != CharCategory.FORMAT }.toSet())
        }
    }

    @Test fun thereAreAlwaysLatinLetters() {
        assertEquals(listOf("hi", "en"), Layout.of(listOf("hi-IN")).map { it.language })
        assertEquals(listOf("de"), Layout.of(listOf("de")).map { it.language })
        assertEquals(listOf("en"), Layout.of(listOf("ja")).map { it.language })
    }

    @Test fun suggests() {
        val en = Words(list("en"), Locale.ENGLISH)
        assertTrue("because" in en.suggest("bec"))
        assertEquals("the", en.suggest("teh").first())
        assertEquals("The", en.suggest("Teh").first())
        assertTrue("don't" in en.suggest("dont"))
        assertTrue("HELLO" in en.suggest("HELL"))
        assertEquals("Sharad", en.suggest("sha", listOf("Sharad")).first())
        assertTrue(en.suggest("").isEmpty())
        assertTrue("café" in Words(list("fr"), Locale.FRENCH).suggest("cafe"))
        assertTrue("Haus" in Words(list("de"), Locale.GERMAN).suggest("hau"))
        assertTrue("नहीं" in Words(list("hi"), Locale.forLanguageTag("hi")).suggest("नह"))
    }

    @Test fun findsSlips() {
        for ((a, b) in listOf("teh" to "the", "helo" to "hello", "helllo" to "hello", "hallo" to "hello")) assertTrue("$a $b", Words.oneSlip(a, b))
        for ((a, b) in listOf("same" to "same", "ab" to "abcd", "form" to "farm2", "abcd" to "badc")) assertFalse("$a $b", Words.oneSlip(a, b))
    }

    @Test fun findsTheLastWord() {
        assertEquals("don't", Words.last("I don't"))
        assertEquals("हूँ", Words.last("मैं हूँ"))
        assertEquals("", Words.last("end. "))
    }
}
