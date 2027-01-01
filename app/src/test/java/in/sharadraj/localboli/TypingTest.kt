package `in`.sharadraj.localboli

import `in`.sharadraj.localboli.data.Clips
import `in`.sharadraj.localboli.service.Layout
import `in`.sharadraj.localboli.text.Hinglish
import `in`.sharadraj.localboli.text.Next
import `in`.sharadraj.localboli.text.Typist
import `in`.sharadraj.localboli.text.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class TypingTest {
    private fun lines(file: String) = File("src/main/assets/$file").readLines()
    private val hinglish by lazy { lines("words/en.txt").take(8000).map { it.lowercase() }.toSet().let { en -> Hinglish(lines("words/hi-latn.txt"), lines("words/hi.txt")) { it in en } } }

    private fun typist(language: String, indian: Boolean = false) = Typist(
        Words(lines("words/$language.txt"), Locale.forLanguageTag(language)), Next(File("src/main/assets/next/$language.bin").readBytes()),
        if (language == "hi") emptySet() else lines("known/$language.txt").toSet(), Layout.of(listOf(language))[0].places(), if (indian) hinglish else null, language != "de",
    )

    @Test fun mendsClearSlips() {
        val en = typist("en")
        for ((typed, meant) in listOf("teh" to "the", "recieve" to "receive", "dont" to "don't", "im" to "I'm", "i" to "I", "Becuase" to "Because", "tomorow" to "tomorrow"))
            assertEquals(meant, en.mend(typed, "", emptyList()))
        assertEquals("não", typist("pt").mend("nao", "", emptyList()))
        assertEquals("très", typist("fr").mend("tres", "", emptyList()))
    }

    @Test fun leavesTheRestAlone() {
        val en = typist("en", indian = true)
        for (w in listOf("its", "were", "ill", "lol", "gonna", "ok", "USA", "iPhone", "bhai", "nahi", "xqzt", "u")) assertNull(w, en.mend(w, "", emptyList()))
        assertNull(en.mend("teh", "", listOf("Teh")))
        // a name in the middle of a sentence
        assertNull(en.mend("Helo", "I met ", emptyList()))
        assertNull(typist("fr").mend("l'histoire", "", emptyList()))
    }

    @Test fun knowsWhatComesNext() {
        for (l in listOf("en", "hi", "es", "pt", "fr", "de", "ru")) {
            val t = typist(l)
            val first = lines("words/$l.txt")[20]
            assertTrue(l, t.next("$first ").isNotEmpty())
            assertTrue(l, t.next("$first. ").isEmpty())
            assertTrue(l, t.next(first).isEmpty())
        }
        assertEquals("you", typist("en").next("thank ").first())
    }

    @Test fun writesHindi() {
        val hi = typist("hi")
        fun write(s: String) = s.split(' ').fold("") { done, w -> done + hinglish.convert(w, hi.likely(done)).first() + " " }.trim()
        assertEquals("कैसे हो भाई", write("kaise ho bhai"))
        assertEquals("मुझे बहुत अच्छा लगा", write("mujhe bahut acha laga"))
        assertEquals("मैं कल ऑफिस नहीं आऊंगा", write("main kal office nahi aaunga"))
        assertTrue(hinglish.convert("42").isEmpty())
    }

    @Test fun goesBackByWords() {
        assertEquals(8, Words.back("one two three", 1))
        assertEquals(4, Words.back("one two three  ", 2))
        assertEquals(3, Words.back("one!", 1))
        assertEquals(0, Words.back("one", 9))
        assertEquals(4, Words.back("मैं नहीं", 1))
    }

    @Test fun keepsClipsForAnHour() {
        val file = File.createTempFile("clips", null).apply { delete() }
        var now = 1_000_000_000L
        val clips = Clips(file) { now }
        clips.add("one"); now++; clips.add("two"); now++; clips.add("one")
        assertEquals(listOf("one", "two"), clips.all.map { it.text })
        clips.pin(clips.all.last())
        assertEquals(listOf("two", "one"), Clips(file) { now }.all.map { it.text })
        now += 3_700_000
        assertEquals(listOf("two"), clips.all.map { it.text })
        clips.add("old", now - 4_000_000)
        assertEquals(1, clips.all.size)
        clips.deleteAll()
        assertTrue(!file.exists())
    }
}
